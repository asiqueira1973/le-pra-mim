import Foundation
import SwiftData

/// Dependências do app montadas uma vez na abertura (container do SwiftData,
/// repositórios, caixa de entrada, fila de geração). As telas recebem isto
/// pelo ambiente e nunca criam `ModelContext` próprio (seção 7.5).
@MainActor
@Observable
final class AppServices {
    let container: ModelContainer
    let library: LibraryRepository
    let generations: GenerationStore
    let queue: GenerationQueue
    let player: PlayerController
    let badges: NewBadgeStore
    private let inbox: InboxProcessor
    private let isDemo: Bool
    private let background = BackgroundRunner()
    private let notifier = GenerationNotifier()
    private var didLaunch = false

    let preferences = Preferences()
    /// Fila "Ouvir hoje" (R25).
    let listenToday = ListenTodayStore()
    /// Muda a cada alteração da biblioteca, para as listas recarregarem.
    private(set) var libraryVersion = 0

    /// Último resultado da caixa de entrada, para a Biblioteca avisar falhas (8.9).
    private(set) var lastInboxResult = InboxResult()
    /// Geração em andamento (para o player e a Biblioteca, 8.8/8.9).
    private(set) var activeGeneration: GenerationInfo?

    /// Abre o store no App Group, ou em memória com `-demoData` (seção 22.2,
    /// só em DEBUG). Se o store em disco não abrir, cai em memória para o app
    /// não fechar — a falha aparece no console de desenvolvimento.
    init(inMemory: Bool = AppServices.isDemoMode || AppServices.isDemoScreen) {
        let container: ModelContainer
        do {
            container = try LocalStore.makeContainer(inMemory: inMemory)
        } catch {
            assertionFailure("Store do SwiftData não abriu: \(error)")
            // swiftlint:disable:next force_try
            container = try! LocalStore.makeContainer(inMemory: true)
        }
        self.container = container
        self.isDemo = inMemory
        let library = LibraryRepository(context: ModelContext(container))
        self.library = library
        let generations = GenerationStore(modelContainer: container)
        self.generations = generations
        self.player = PlayerController(store: generations, library: library)
        self.badges = NewBadgeStore()
        self.inbox = InboxProcessor(repository: library, badges: badges)
        let providers = SpeechProviders()
        let preferences = Preferences()
        let events = AppGenerationEvents()
        self.queue = GenerationQueue(
            store: generations,
            makeProvider: { provedor, config in try providers.make(provedor, config: config) },
            config: { preferences.config(for: $0) },
            events: events
        )
        events.services = self
        player.onQueueItemStarted = { [weak self] in self?.queueItemStarted($0) }
        background.onExpiration = { [weak self] in
            guard let self else { return }
            Task { await self.queue.suspendForBackgroundExpiry() }
        }
    }

    /// Chamado quando o app fica ativo. Na primeira vez: faxina de áudio e de
    /// trocas de voz órfãs, depois retomada das gerações (R11). Nas seguintes,
    /// retoma só se a fila estiver parada. Sempre processa a caixa de entrada
    /// da Share Extension (R4). No modo em memória (`-demoData`) não toca a
    /// caixa de entrada real.
    func appDidBecomeActive() async {
        #if DEBUG
        if Self.isDemoMode, !didLaunch {
            didLaunch = true
            await DemoSeeder.seed(self)
            return
        }
        #endif
        guard !isDemo else { return }
        if !didLaunch {
            didLaunch = true
            _ = try? await generations.removeOrphanGenerations()
            // Itens apagados ou arquivados por fora saem da fila (R25).
            listenToday.prune(keeping: Set(((try? library.activeItems()) ?? []).map(\.id)))
            _ = try? AudioJanitor(context: ModelContext(container), audio: AudioStorage()).sweep()
            try? await queue.resumeOnLaunch()
            await restoreLastPlayed()
        } else {
            try? await queue.resumeIfIdle()
        }
        recordInboxResult(await inbox.process())
    }

    /// Aparência escolhida (T12), aplicada na raiz.
    private(set) var appearance = Preferences().appearance

    /// A aparência mudou nos Ajustes.
    func appearanceChanged() {
        appearance = preferences.appearance
    }

    /// Mensagem de compartilhamento que não pôde ser salvo (E2/E5), para a
    /// Biblioteca avisar uma vez.
    var inboxFailureMessage: String? {
        lastInboxResult.failed.first?.message
    }

    /// Guarda o resultado da caixa de entrada para a Biblioteca recarregar e
    /// avisar falhas (R4).
    func recordInboxResult(_ result: InboxResult) {
        guard result != InboxResult() else { return }
        lastInboxResult = result
        libraryChanged()
    }

    /// A Biblioteca mostrou o aviso de falha do Compartilhar.
    func acknowledgeInboxFailures() {
        lastInboxResult.failed = []
    }

    /// Avisa as listas que a biblioteca mudou.
    func libraryChanged() {
        libraryVersion += 1
    }

    /// Leituras da Biblioteca.
    var queries: LibraryQueries {
        LibraryQueries(container: container, badges: badges, clock: SystemClock())
    }

    /// Abre o item no player e lembra dele para a próxima abertura do app.
    /// Tira o selo "Novo" (A11).
    func openInPlayer(_ itemID: UUID, autoplay: Bool = true) async {
        badges.clear(itemID)
        preferences.lastPlayedItemID = itemID
        await player.load(itemID: itemID, autoplay: autoplay)
        player.setRate(player.isPlaying ? player.rate : preferences.defaultRate)
        libraryChanged()
    }

    /// Reabre o último item no mini player, parado na posição salva (critério 8.8).
    func restoreLastPlayed() async {
        guard player.snapshot == nil, let itemID = preferences.lastPlayedItemID,
              (try? library.item(id: itemID)) != nil else { return }
        await player.load(itemID: itemID, autoplay: false)
        player.setRate(preferences.defaultRate)
    }

    /// Para as gerações do item na fila — a atual e uma troca de voz em
    /// andamento (R14) — e o player, antes de apagar ou remover áudio.
    private func cancelGeneration(of itemID: UUID) async {
        for generationID in (try? await generations.unfinishedGenerations(of: itemID)) ?? [] {
            try? await queue.cancel(generationID)
        }
        if player.itemID == itemID { player.stop() }
    }

    /// Apagar (C2): para a geração e o player do item e apaga texto e áudio.
    func delete(_ itemID: UUID) async {
        await cancelGeneration(of: itemID)
        if let item = try? library.item(id: itemID) { try? library.delete(item) }
        badges.clear(itemID)
        removeFromListenToday(itemID)
        if preferences.lastPlayedItemID == itemID { preferences.lastPlayedItemID = nil }
        libraryChanged()
    }

    /// Remover áudio: para a geração e o player do item; o texto fica.
    func removeAudio(_ itemID: UUID) async {
        await cancelGeneration(of: itemID)
        try? await generations.removeAudio(itemID: itemID)
        libraryChanged()
    }

    /// Arquivar / desarquivar (T2, T19).
    func setArchived(_ itemID: UUID, _ archived: Bool) {
        guard let item = try? library.item(id: itemID) else { return }
        if archived { try? library.archive(item) } else { try? library.unarchive(item) }
        if archived, player.itemID == itemID { player.stop() }
        if archived { removeFromListenToday(itemID) }
        libraryChanged()
    }

    // MARK: - Ouvir hoje (R25)

    /// "Adicionar ao Ouvir hoje": entra na fila; sem áudio, gera com a voz
    /// padrão (voz do iPhone direto; voz paga devolve a Revisar para confirmar).
    /// - Returns: a revisão a mostrar, se a voz padrão for paga.
    func addToListenToday(_ itemID: UUID) async -> ReviewModel? {
        let adder = ListenTodayAdder(store: listenToday, library: library, generations: generations)
        let outcome = try? await adder.add(itemID)
        player.queueChanged(listenToday.ids)
        libraryChanged()
        switch outcome {
        case .generating(let generationID):
            await enqueue(generationID)
            return nil
        case .confirm(let review):
            return review
        case .hasAudio, nil:
            return nil
        }
    }

    /// "Remover do Ouvir hoje" (e ao apagar ou arquivar).
    func removeFromListenToday(_ itemID: UUID) {
        guard listenToday.contains(itemID) else { return }
        listenToday.remove(itemID)
        player.queueChanged(listenToday.ids)
        libraryChanged()
    }

    /// Reordenar na T24, pela lista que a tela mostra.
    func moveListenToday(visible: [UUID], fromOffsets source: IndexSet, toOffset destination: Int) {
        listenToday.move(visible: visible, fromOffsets: source, toOffset: destination)
        player.queueChanged(listenToday.ids)
        libraryChanged()
    }

    /// "Limpar lista" (OH6): os itens ficam na Biblioteca com o áudio.
    func clearListenToday() {
        listenToday.clear()
        player.queueChanged([])
        libraryChanged()
    }

    /// "Tocar tudo" (sem item) ou tocar num item da T24.
    /// - Returns: se a fila começou a tocar (algum item tinha áudio).
    @discardableResult
    func playListenToday(from itemID: UUID? = nil) async -> Bool {
        let ids = listenToday.ids
        let index = itemID.flatMap { ids.firstIndex(of: $0) } ?? 0
        guard ids.indices.contains(index) else { return false }
        let wasPlaying = player.isPlaying
        await player.playQueue(ids, startAt: index)
        guard player.queueIDs != nil else { return false }
        player.setRate(wasPlaying ? player.rate : preferences.defaultRate)
        return true
    }

    /// Cada item que a fila começa a tocar perde o selo "Novo" e vira o
    /// último tocado (reabre no mini player).
    private func queueItemStarted(_ itemID: UUID) {
        badges.clear(itemID)
        preferences.lastPlayedItemID = itemID
        libraryChanged()
    }

    /// "Remover todos os áudios" (C4): para a fila e o player e apaga as gerações.
    func removeAllAudio() async {
        if let active = await queue.activeID { try? await queue.cancel(active) }
        player.stop()
        _ = try? await generations.removeAllAudio()
        libraryChanged()
    }

    /// Enfileira uma geração recém-criada ("Criar áudio") e, se for longa,
    /// pede a permissão de notificação uma única vez (A8).
    func enqueue(_ generationID: UUID) async {
        if let info = try? await generations.info(generationID) {
            await notifier.requestIfNeeded(totalChunks: info.total)
        }
        await queue.enqueue(generationID)
        // Troca de voz do item aberto (R14): o player para a voz antiga já.
        if player.itemID != nil { await player.refresh() }
    }

    /// Progresso da fila: atualiza o estado, o segundo plano (R12) e o player
    /// do item (que continua sozinho quando o próximo trecho fica pronto).
    fileprivate func handleProgress(_ info: GenerationInfo) async {
        activeGeneration = info
        libraryChanged()
        background.begin(info)
        if player.itemID == info.itemID { await player.refresh() }
    }

    /// A geração parou: encerra o segundo plano e, se pausou por erro, avisa (N1).
    fileprivate func handleStopped(_ info: GenerationInfo?, byError: Bool) async {
        activeGeneration = nil
        libraryChanged()
        background.end(success: info?.status == .concluida)
        if player.itemID != nil { await player.refresh() }
        // N1 é "Geração pausada": só para pausa por erro, não para falha (E7).
        if byError, let info, info.status == .pausada {
            await notifier.notifyPaused(title: info.title)
        }
    }

    /// `-demoScreen` (atalho de desenvolvimento) também usa store em memória.
    static var isDemoScreen: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-demoScreen")
        #else
        false
        #endif
    }

    /// `-demoData` só existe em build de desenvolvimento (seção 22.2).
    static var isDemoMode: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-demoData")
        #else
        false
        #endif
    }
}

/// Repassa os avisos da fila para os `AppServices` na thread principal.
private final class AppGenerationEvents: GenerationEvents, @unchecked Sendable {
    /// Ligado logo após a criação dos serviços.
    @MainActor weak var services: AppServices?

    /// Progresso da geração.
    func progress(_ info: GenerationInfo) async {
        let services = await MainActor.run { self.services }
        await services?.handleProgress(info)
    }

    /// Fim da geração.
    func stopped(_ info: GenerationInfo?, byError: Bool) async {
        let services = await MainActor.run { self.services }
        await services?.handleStopped(info, byError: byError)
    }
}
