@preconcurrency import AVFoundation
import Foundation

/// Player do item (`Player/PlayerController`, épico 8.8): `AVQueuePlayer`
/// sobre os arquivos dos trechos prontos, em ordem, com a linha do tempo
/// global (R21), a transcrição (R20) e o acompanhamento da escuta (R13).
/// Toca enquanto a geração ainda acontece: começa no trecho 0 e, se o
/// seguinte não estiver pronto, espera e continua sozinho.
@MainActor
@Observable
final class PlayerController {
    /// Velocidades permitidas (critério 8.8).
    nonisolated static let rates: [Double] = [0.75, 1, 1.25, 1.5, 1.75, 2]
    /// Intervalo do relógio do player.
    private static let tick = 0.5

    private(set) var snapshot: PlayerSnapshot?
    private(set) var timeline = PlaybackTimeline(chunks: [], isComplete: false, totalCharacters: 0)
    private(set) var transcript = TranscriptTimeline(timeline: PlaybackTimeline(chunks: [], isComplete: false, totalCharacters: 0))
    /// Instante global tocando agora.
    private(set) var currentTime = 0.0
    private(set) var isPlaying = false
    /// Esperando o próximo trecho ficar pronto (G2).
    private(set) var isWaitingForChunk = false
    private(set) var rate = 1.0
    /// Fila "Ouvir hoje" tocando agora (R25); nulo quando toca um item avulso.
    private(set) var queueIDs: [UUID]?
    /// Posição do item atual na fila (nula se ele saiu da fila).
    private var queueIndex: Int?
    /// Posição do próximo item a tocar.
    private var nextIndex = 0
    /// Um item da fila começou (selo "Novo" e último tocado, nos serviços).
    var onQueueItemStarted: ((UUID) -> Void)?

    private let store: GenerationStore
    private let library: LibraryRepository
    private let player = AVQueuePlayer()
    private let nowPlaying = NowPlayingBridge()
    private var tracker = PlaybackTracker(state: .naoOuvido)
    private var listeningClock = ListeningClock()
    /// Deslocamento pedido num trecho que ainda não estava pronto: aplicado
    /// quando ele entrar na fila.
    private var pendingOffset: (index: Int, offset: Double)?
    /// Índice do trecho que está tocando e índices já colocados na fila do AVQueuePlayer.
    private var currentIndex = 0
    private var queuedIndices: [Int] = []
    private var timeObserver: Any?
    private var observers: [NSObjectProtocol] = []

    /// Cria o player com o store (leitura dos trechos) e o repositório (grava
    /// posição, estado e tempo ouvido).
    init(store: GenerationStore, library: LibraryRepository) {
        self.store = store
        self.library = library
        player.automaticallyWaitsToMinimizeStalling = false
        installObservers()
        nowPlaying.install(.init(
            play: { [weak self] in self?.play() },
            pause: { [weak self] in self?.pause() },
            skip: { [weak self] in self?.skip(by: $0) },
            seek: { [weak self] in self?.seek(to: $0) },
            next: { [weak self] in Task { await self?.nextInQueue() } },
            previous: { [weak self] in Task { await self?.previousInQueue() } }
        ))
    }

    /// Item carregado.
    var itemID: UUID? { snapshot?.itemID }

    /// O `AVQueuePlayer` está de fato tocando (testes conferem que a tela
    /// não diz "pausado" com som saindo).
    var isAudioRunning: Bool { player.rate > 0 }

    /// O item foi ouvido até o fim e está parado: o mini player some.
    var isFinished: Bool {
        timeline.isComplete && timeline.endTime > 0 && !isPlaying && currentTime >= timeline.endTime - 0.25
    }

    /// Há áudio na fila do `AVQueuePlayer`.
    var hasQueuedAudio: Bool { !player.items().isEmpty }

    /// Nenhum trecho pronto ainda: "Preparando o áudio…".
    /// Também durante a troca de voz (R14): espera a voz nova.
    var isPreparing: Bool {
        isReplacing || (snapshot?.generation != nil && !(timeline.chunks.first?.isReady ?? false))
    }

    /// Troca de voz em andamento (R14).
    var isReplacing: Bool { snapshot?.replacing ?? false }

    /// Índice da frase tocando agora (R20).
    var currentSentence: Int? { transcript.index(at: currentTime) }

    /// Abre o item: lê os trechos, volta à posição salva (critério 8.8) e,
    /// se `autoplay`, começa a tocar assim que o trecho estiver pronto.
    func load(itemID: UUID, autoplay: Bool = true) async {
        setQueue(nil)
        await loadItem(itemID, autoplay: autoplay, fromStartIfFinished: false)
    }

    /// Carrega um item. Na fila, item já ouvido toca do início (R25).
    private func loadItem(_ itemID: UUID, autoplay: Bool, fromStartIfFinished: Bool) async {
        if snapshot?.itemID != itemID {
            pause()
            player.removeAllItems()
            queuedIndices = []
            snapshot = nil
        }
        guard let fresh = try? await store.playerSnapshot(itemID: itemID) else { return }
        apply(fresh)
        tracker = PlaybackTracker(state: fresh.state)
        let fromStart = fromStartIfFinished && fresh.state == .concluido
        currentTime = fromStart ? 0 : min(fresh.position, timeline.endTime)
        rebuildQueue(at: currentTime)
        if autoplay { play() }
    }

    /// A geração avançou (aviso da fila): relê os trechos e, se estava
    /// esperando o próximo, continua sozinho (critério 8.8).
    func refresh() async {
        guard let itemID, let fresh = try? await store.playerSnapshot(itemID: itemID) else { return }
        let wasWaiting = isWaitingForChunk || (isPreparing && player.items().isEmpty)
        let wasReplacing = isReplacing
        let timelineIDsBefore = timeline.chunks.map(\.id)
        let queuedIDs = queuedIndices.compactMap { timeline.chunks.indices.contains($0) ? timeline.chunks[$0].id : nil }
        apply(fresh)
        // Começou uma troca de voz (R14): a voz antiga para e o player espera a nova.
        if fresh.replacing, !wasReplacing { pause() }
        // Trechos da fila sumiram (geração cancelada, C3, ou trocada, R14):
        // o áudio foi apagado — para e recomeça do que existe agora.
        let oldIDs = Set(timelineIDsBefore)
        let freshIDs = Set(fresh.chunks.map(\.id))
        if !queuedIDs.allSatisfy(freshIDs.contains) || (wasReplacing && !fresh.replacing && oldIDs != freshIDs) {
            pause()
            // Voz nova pronta: começa do início com ela (R14).
            let swapped = wasReplacing && !fresh.replacing
            currentTime = swapped ? 0 : min(currentTime, timeline.endTime)
            rebuildQueue(at: currentTime)
            if swapped { play() }
            return
        }
        appendReadyChunks()
        if wasWaiting, !player.items().isEmpty {
            isWaitingForChunk = false
            play()
        }
    }

    /// Toca (ou continua). Sem trecho pronto, fica esperando.
    func play() {
        // Durante a troca de voz não volta para a voz antiga (R14).
        guard snapshot != nil, !isReplacing else { return }
        // Ouvido até o fim: "Tocar" recomeça do início.
        if isFinished {
            currentTime = 0
            rebuildQueue(at: 0)
        }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        if player.items().isEmpty {
            isWaitingForChunk = !timeline.isComplete
            isPlaying = !timeline.isComplete
            return
        }
        player.playImmediately(atRate: Float(rate))
        isPlaying = true
        listeningClock.reset()
        updateNowPlaying()
    }

    /// Pausa e salva a posição (critério 8.8).
    func pause() {
        player.pause()
        listeningClock.reset()
        let wasPlaying = isPlaying
        isPlaying = false
        isWaitingForChunk = false
        if wasPlaying { savePosition(state: nil) }
        updateNowPlaying()
    }

    /// Alterna tocar/pausar.
    func togglePlayPause() {
        if isPlaying { pause() } else { play() }
    }

    /// ±15 s atravessando trechos (R21).
    func skip(by delta: Double) {
        seek(to: timeline.skip(from: currentTime, by: delta))
    }

    /// Vai para o instante global (barra de progresso, toque numa frase, tela de bloqueio).
    func seek(to time: Double) {
        let target = min(max(0, time), timeline.endTime)
        currentTime = target
        let resume = isPlaying
        rebuildQueue(at: target)
        if resume { play() }
        savePosition(state: nil)
        updateNowPlaying()
    }

    /// Tocar numa frase leva ao início dela (R20).
    func seek(toSentence index: Int) {
        guard transcript.sentences.indices.contains(index) else { return }
        seek(to: transcript.sentences[index].start)
    }

    /// Troca a velocidade sem alterar o tom (`.timeDomain`, critério 8.8).
    func setRate(_ newRate: Double) {
        rate = newRate
        player.defaultRate = Float(newRate)
        if isPlaying { player.rate = Float(newRate) }
        updateNowPlaying()
    }

    /// Fecha o player (troca de item): salva e limpa a tela de bloqueio.
    func stop() {
        setQueue(nil)
        pause()
        player.removeAllItems()
        queuedIndices = []
        snapshot = nil
        nowPlaying.clear()
    }

    // MARK: - Fila "Ouvir hoje" (R25)

    /// "Ouvir hoje · 2 de 5" (OH7), só quando o item tocando é da fila.
    var queueLabel: String? {
        guard let queueIDs, let queueIndex, queueIDs.indices.contains(queueIndex) else { return nil }
        return "Ouvir hoje · \(queueIndex + 1) de \(queueIDs.count)"
    }

    /// "Tocar tudo" ou tocar num item da T24: toca a fila a partir de `index`.
    /// Sem nenhum item com áudio dali em diante, não mexe no que já toca.
    func playQueue(_ ids: [UUID], startAt index: Int = 0) async {
        guard let target = await playableIndex(in: ids, from: index, step: 1) else { return }
        setQueue(ids)
        await startQueueItem(at: target)
    }

    /// Próximo item da fila (fim do item, fones, tela de bloqueio). No fim
    /// da fila, para e sai do modo fila.
    func nextInQueue() async {
        guard let ids = queueIDs else { return }
        if let target = await playableIndex(in: ids, from: nextIndex, step: 1) {
            await startQueueItem(at: target)
        } else {
            endQueue()
        }
    }

    /// Item anterior; passados 3 s do item, ou sem anterior com áudio, volta
    /// ao início do item atual.
    func previousInQueue() async {
        guard let ids = queueIDs else { return }
        let start = (queueIndex ?? nextIndex) - 1
        if currentTime <= 3, let target = await playableIndex(in: ids, from: start, step: -1) {
            await startQueueItem(at: target)
        } else {
            seek(to: 0)
        }
    }

    /// A fila mudou na T24 (reordenar, remover, limpar) enquanto toca. O item
    /// atual continua; se ele saiu da fila, o próximo é o primeiro item que
    /// vinha depois dele e continua na fila.
    func queueChanged(_ ids: [UUID]) {
        guard let current = queueIDs else { return }
        if ids.isEmpty {
            setQueue(nil)
            return
        }
        if let itemID, let index = ids.firstIndex(of: itemID) {
            queueIndex = index
            nextIndex = index + 1
        } else {
            queueIndex = nil
            let following = current[min(nextIndex, current.count)...].first(where: ids.contains)
            nextIndex = following.flatMap { ids.firstIndex(of: $0) } ?? ids.count
        }
        queueIDs = ids
    }

    /// Primeiro índice com áudio tocável a partir de `start`, andando `step`.
    /// Item sem geração, ou com geração pausada/falha sem nenhum trecho
    /// pronto, é pulado.
    private func playableIndex(in ids: [UUID], from start: Int, step: Int) async -> Int? {
        var index = start
        while ids.indices.contains(index) {
            if let fresh = try? await store.playerSnapshot(itemID: ids[index]), Self.isPlayable(fresh) {
                return index
            }
            index += step
        }
        return nil
    }

    /// Tem áudio ou ainda vai ter (gerando, na fila, troca de voz).
    private static func isPlayable(_ snapshot: PlayerSnapshot) -> Bool {
        guard let generation = snapshot.generation else { return false }
        if snapshot.replacing || snapshot.chunks.contains(where: \.isReady) { return true }
        return [.gerando, .pendente, .concluida].contains(generation.status)
    }

    /// Toca o item da fila na posição `index`.
    private func startQueueItem(at index: Int) async {
        guard let ids = queueIDs, ids.indices.contains(index) else { return }
        queueIndex = index
        nextIndex = index + 1
        await loadItem(ids[index], autoplay: true, fromStartIfFinished: true)
        onQueueItemStarted?(ids[index])
    }

    /// Fim da fila: para de verdade e sai do modo fila.
    private func endQueue() {
        pause()
        isWaitingForChunk = false
        setQueue(nil)
        updateNowPlaying()
    }

    /// Liga ou desliga o modo fila (e próximo/anterior na tela de bloqueio).
    private func setQueue(_ ids: [UUID]?) {
        queueIDs = ids
        queueIndex = nil
        nextIndex = 0
        nowPlaying.setQueueCommands(enabled: ids != nil)
    }

    // MARK: - Interno

    /// Aplica um retrato novo: linha do tempo e transcrição.
    private func apply(_ fresh: PlayerSnapshot) {
        snapshot = fresh
        let complete = fresh.generation?.status == .concluida
        let newTimeline = PlaybackTimeline(chunks: fresh.chunks, isComplete: complete, totalCharacters: fresh.totalCharacters)
        if newTimeline != timeline {
            timeline = newTimeline
            transcript = TranscriptTimeline(timeline: newTimeline)
        }
    }

    /// Refaz a fila do `AVQueuePlayer` a partir do instante global: trecho
    /// atual (no deslocamento) e os seguintes já prontos, em ordem.
    private func rebuildQueue(at time: Double) {
        player.removeAllItems()
        queuedIndices = []
        guard !timeline.chunks.isEmpty else { return }
        let (index, offset) = timeline.locate(time)
        currentIndex = index
        guard timeline.chunks[index].isReady else {
            pendingOffset = (index, offset)
            return
        }
        pendingOffset = nil
        enqueueChunks(from: index)
        seekCurrentItem(to: offset)
    }

    /// Leva o trecho atual ao deslocamento. Usa o `seek` do player, que vale
    /// mesmo com o arquivo ainda carregando (o do item pode ser ignorado).
    private func seekCurrentItem(to offset: Double) {
        guard offset > 0 else { return }
        player.seek(to: CMTime(seconds: offset, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero)
    }

    /// Acrescenta à fila os trechos prontos e consecutivos a partir de `start`.
    private func enqueueChunks(from start: Int) {
        var index = start
        while index < timeline.chunks.count, let url = timeline.chunks[index].fileURL, timeline.chunks[index].isReady {
            let item = AVPlayerItem(url: url)
            item.audioTimePitchAlgorithm = .timeDomain
            player.insert(item, after: nil)
            queuedIndices.append(index)
            index += 1
        }
    }

    /// Depois de um trecho novo ficar pronto, acrescenta os que continuam a
    /// fila; se havia um deslocamento pedido nesse trecho, aplica.
    private func appendReadyChunks() {
        let wasEmpty = queuedIndices.isEmpty
        let next = (queuedIndices.last.map { $0 + 1 }) ?? currentIndex
        enqueueChunks(from: next)
        if wasEmpty, let pending = pendingOffset, queuedIndices.first == pending.index {
            seekCurrentItem(to: pending.offset)
            pendingOffset = nil
        }
    }

    /// Relógio: atualiza o instante global, aplica a R13 e salva a cada 5 s.
    private func handleTick() {
        guard isPlaying, let current = player.currentItem, let position = queuedIndices.first else { return }
        currentIndex = position
        currentTime = timeline.start(ofChunkAt: position) + current.currentTime().seconds
        // Tempo de relógio tocando (não de mídia: a 2× conta o real).
        let played = listeningClock.delta(at: Date())
        let update = tracker.advance(by: played, position: currentTime, duration: timeline.displayDuration,
                                     isComplete: timeline.isComplete)
        record(update)
        updateNowPlaying()
    }

    /// Um trecho terminou (ou falhou ao tocar): avança; sem o próximo pronto,
    /// espera (G2) ou, se a geração acabou, conclui (R13). Ignora avisos de
    /// itens que não são o atual deste player.
    private func handleItemEnd(_ item: AVPlayerItem?) {
        guard !queuedIndices.isEmpty, let item, item === player.currentItem || player.items().first == nil else { return }
        let finished = queuedIndices.removeFirst()
        currentIndex = finished + 1
        currentTime = timeline.start(ofChunkAt: min(currentIndex, timeline.chunks.count))
        guard queuedIndices.isEmpty else { return }
        if currentIndex >= timeline.chunks.count, timeline.isComplete {
            isPlaying = false
            if let state = tracker.reachedEnd() { savePosition(state: state) } else { savePosition(state: nil) }
            // Na fila "Ouvir hoje", passa sozinho para o próximo item (R25).
            if queueIDs != nil { Task { await self.nextInQueue() } }
        } else {
            isWaitingForChunk = true
        }
    }

    /// Grava o que o acompanhamento pediu (estado, posição, tempo ouvido).
    private func record(_ update: TrackerUpdate) {
        guard let itemID, let item = try? library.item(id: itemID) else { return }
        if update.listened > 0 { try? library.addListening(item, seconds: update.listened) }
        if update.savePosition || update.state != nil {
            try? library.updatePlayback(item, position: currentTime, state: update.state)
        }
    }

    /// Salva a posição (e o estado, se mudou).
    private func savePosition(state: EstadoLeitura?) {
        guard let itemID, let item = try? library.item(id: itemID) else { return }
        try? library.updatePlayback(item, position: currentTime, state: state)
    }

    /// Atualiza a tela de bloqueio.
    private func updateNowPlaying() {
        guard let snapshot else { return }
        nowPlaying.update(snapshot, duration: timeline.displayDuration, elapsed: currentTime, rate: isPlaying ? rate : 0)
    }

    /// Relógio, fim de trecho e interrupções (ligação: pausa e não retoma
    /// sozinho, critério 8.8).
    private func installObservers() {
        timeObserver = player.addPeriodicTimeObserver(forInterval: CMTime(seconds: Self.tick, preferredTimescale: 600),
                                                      queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.handleTick() }
        }
        let center = NotificationCenter.default
        for name in [AVPlayerItem.didPlayToEndTimeNotification, AVPlayerItem.failedToPlayToEndTimeNotification] {
            observers.append(center.addObserver(forName: name, object: nil, queue: .main) { [weak self] note in
                let item = note.object as? AVPlayerItem
                MainActor.assumeIsolated { self?.handleItemEnd(item) }
            })
        }
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil,
                                            queue: .main) { [weak self] note in
            let began = (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt) == AVAudioSession.InterruptionType.began.rawValue
            MainActor.assumeIsolated {
                // Começo da interrupção: pausa. Fim: não retoma sozinho.
                if began { self?.pause() }
            }
        })
    }
}
