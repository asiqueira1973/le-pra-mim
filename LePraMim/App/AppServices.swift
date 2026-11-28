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
        guard !isDemo else { return }
        if !didLaunch {
            didLaunch = true
            _ = try? await generations.removeOrphanGenerations()
            _ = try? AudioJanitor(context: ModelContext(container), audio: AudioStorage()).sweep()
            try? await queue.resumeOnLaunch()
        } else {
            try? await queue.resumeIfIdle()
        }
        let result = await inbox.process()
        if result != InboxResult() { lastInboxResult = result }
    }

    /// Enfileira uma geração recém-criada ("Criar áudio") e, se for longa,
    /// pede a permissão de notificação uma única vez (A8).
    func enqueue(_ generationID: UUID) async {
        if let info = try? await generations.info(generationID) {
            await notifier.requestIfNeeded(totalChunks: info.total)
        }
        await queue.enqueue(generationID)
    }

    /// Progresso da fila: atualiza o estado, o segundo plano (R12) e o player
    /// do item (que continua sozinho quando o próximo trecho fica pronto).
    fileprivate func handleProgress(_ info: GenerationInfo) async {
        activeGeneration = info
        background.begin(info)
        if player.itemID == info.itemID { await player.refresh() }
    }

    /// A geração parou: encerra o segundo plano e, se pausou por erro, avisa (N1).
    fileprivate func handleStopped(_ info: GenerationInfo?, byError: Bool) async {
        activeGeneration = nil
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
