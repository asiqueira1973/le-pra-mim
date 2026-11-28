import Foundation

/// Avisos da fila para o resto do app (player, segundo plano, notificação).
protocol GenerationEvents: Sendable {
    /// A geração começou ou avançou um trecho.
    func progress(_ info: GenerationInfo) async
    /// A geração parou: concluída, pausada, falhou ou cancelada.
    /// `byError` distingue a pausa por erro (N1) da pausa pedida pela pessoa.
    func stopped(_ info: GenerationInfo?, byError: Bool) async
}

/// Monta o provedor de voz de uma geração (no app, `SpeechProviders.make`).
typealias SpeechProviderFactory = @Sendable (Provedor, ProviderConfig) throws -> any SpeechProvider

/// Fila de geração (regra R7, `Generation/GenerationQueue`): uma geração ativa
/// por vez no app; dentro dela, até 2 trechos em paralelo. Os trechos ficam
/// prontos em qualquer ordem; o player só avança em ordem (8.8).
actor GenerationQueue {
    /// Trechos em paralelo dentro de uma geração (R7, A7).
    static let parallelChunks = 2

    private let store: GenerationStore
    private let makeProvider: SpeechProviderFactory
    private let config: @Sendable (Provedor) -> ProviderConfig
    private let retry: RetryPolicy
    private let events: (any GenerationEvents)?

    /// Gerações esperando a vez, em ordem de pedido.
    private var waiting: [UUID] = []
    /// Geração em andamento e a tarefa que a executa.
    private(set) var activeID: UUID?
    private var runner: Task<Void, Never>?
    /// Pausa pedida pela pessoa para a geração ativa.
    private var pauseRequested = false

    /// Cria a fila com o store, a fábrica de provedores, as escolhas de cada
    /// provedor, a política de tentativas e os avisos.
    init(store: GenerationStore, makeProvider: @escaping SpeechProviderFactory,
         config: @escaping @Sendable (Provedor) -> ProviderConfig = { _ in ProviderConfig() },
         retry: RetryPolicy = RetryPolicy(), events: (any GenerationEvents)? = nil) {
        self.store = store
        self.makeProvider = makeProvider
        self.config = config
        self.retry = retry
        self.events = events
    }

    /// Põe a geração na fila e começa se não houver outra ativa (R7).
    func enqueue(_ generationID: UUID) {
        guard activeID != generationID, !waiting.contains(generationID) else { return }
        waiting.append(generationID)
        startNextIfIdle()
    }

    /// Abertura do app (R11): devolve trechos interrompidos a `pendente` e
    /// enfileira as gerações que estavam rodando ou esperando.
    func resumeOnLaunch() async throws {
        for id in try await store.resumePending() { enqueue(id) }
    }

    /// Ao voltar ao app: se a fila está parada (ex.: o segundo plano expirou),
    /// retoma como na abertura (R11). Com geração ativa, não mexe em nada.
    func resumeIfIdle() async throws {
        guard runner == nil else { return }
        try await resumeOnLaunch()
    }

    /// O sistema encerrou o segundo plano (R12): interrompe sem mudar o
    /// status — a geração continua `gerando` e retoma pela R11.
    func suspendForBackgroundExpiry() async {
        waiting.removeAll()
        guard let runner else { return }
        runner.cancel()
        await runner.value
    }

    /// "Pausar geração" pela pessoa (12.1). Na ativa, não começa trecho novo;
    /// as requisições em andamento terminam e são salvas (princípio 4).
    func pause(_ generationID: UUID) async throws {
        if activeID == generationID {
            pauseRequested = true
        } else {
            waiting.removeAll { $0 == generationID }
            try await store.pause(generationID)
        }
    }

    /// "Retomar"/"Tentar de novo" (12.1). Se a pausa ainda não terminou (os
    /// trechos em andamento estão acabando), só desfaz o pedido de pausa.
    func resume(_ generationID: UUID) async throws {
        if activeID == generationID, pauseRequested {
            pauseRequested = false
            return
        }
        try await store.resume(generationID)
        enqueue(generationID)
    }

    /// "Cancelar" (C3): interrompe a ativa e apaga trechos e arquivos.
    func cancel(_ generationID: UUID) async throws {
        waiting.removeAll { $0 == generationID }
        if activeID == generationID, let runner {
            runner.cancel()
            await runner.value
        }
        try await store.cancel(generationID)
    }

    /// "Pular trecho" (E9) e retoma a geração.
    func skipChunk(_ trechoID: UUID, generationID: UUID) async throws {
        try await store.skipChunk(trechoID)
        try await resume(generationID)
    }

    /// Espera a fila esvaziar (testes e encerramento do segundo plano).
    func waitUntilIdle() async {
        while let runner {
            await runner.value
        }
    }

    /// Começa a próxima geração da fila, se nenhuma estiver ativa.
    private func startNextIfIdle() {
        guard runner == nil, !waiting.isEmpty else { return }
        let next = waiting.removeFirst()
        activeID = next
        pauseRequested = false
        runner = Task { [weak self] in
            await self?.run(next)
            await self?.finishRun()
        }
    }

    /// Limpa a ativa e passa para a próxima.
    private func finishRun() {
        runner = nil
        activeID = nil
        startNextIfIdle()
    }

    /// Executa uma geração até concluir, pausar, falhar ou ser cancelada.
    private func run(_ generationID: UUID) async {
        do {
            guard let start = try await store.info(generationID), start.status != .concluida else { return }
            try await store.setGenerating(generationID)
            let provider = try makeProvider(start.provedor, config(start.provedor))
            await events?.progress(start)
            let stop = await runChunks(generationID, info: start, provider: provider)
            switch stop {
            case .finished:
                await events?.stopped(try await store.info(generationID), byError: false)
            case .userPaused:
                try await store.pause(generationID)
                await events?.stopped(try await store.info(generationID), byError: false)
            case .error(let failedChunk, let error):
                let outcome = GenerationMessages.outcome(for: error, provedor: start.provedor)
                if outcome.pause {
                    try await store.pause(generationID, failedChunk: failedChunk, code: outcome.code, message: outcome.message)
                } else {
                    try await store.fail(generationID, code: outcome.code, message: outcome.message)
                }
                await events?.stopped(try await store.info(generationID), byError: true)
            case .cancelled:
                await events?.stopped(nil, byError: false)
            }
        } catch let error as ProviderError {
            // Provedor pago sem chave: mesma reação do 401 (E7).
            let provedor = (try? await store.info(generationID))?.provedor ?? .vozIphone
            let outcome = GenerationMessages.outcome(for: error, provedor: provedor)
            try? await store.fail(generationID, code: outcome.code, message: outcome.message)
            await events?.stopped(try? await store.info(generationID), byError: true)
        } catch {
            await events?.stopped(try? await store.info(generationID), byError: false)
        }
    }

    /// Como terminou a rodada de trechos.
    private enum Stop {
        case finished
        case userPaused
        case cancelled
        case error(failedChunk: UUID, ProviderError)
    }

    /// Resultado de um trecho.
    private enum ChunkResult: Sendable {
        case ready
        case failed(UUID, ProviderError)
        case cancelled(UUID)
    }

    /// Gera os trechos pendentes com até 2 em paralelo. Erro que não repete
    /// (ou tentativas esgotadas) para de lançar trechos novos; 401/403 cancela
    /// os que estão em andamento (a geração inteira falha, R8).
    private func runChunks(_ generationID: UUID, info: GenerationInfo, provider: any SpeechProvider) async -> Stop {
        guard let jobs = try? await store.pendingJobs(generationID) else { return .finished }
        var iterator = jobs.makeIterator()
        var firstError: (UUID, ProviderError)?
        let store = self.store
        let retry = self.retry
        return await withTaskGroup(of: ChunkResult.self) { group -> Stop in
            /// Lança o próximo trecho, se houver.
            func launchNext() -> Bool {
                guard let job = iterator.next() else { return false }
                group.addTask { await Self.process(job, info: info, provider: provider, store: store, retry: retry) }
                return true
            }
            for _ in 0..<Self.parallelChunks where !launchNext() { break }
            for await result in group {
                let keepGoing = await handle(result, generationID: generationID, firstError: &firstError)
                if !keepGoing { group.cancelAll() }
                if !Task.isCancelled, firstError == nil, !pauseRequested { _ = launchNext() }
            }
            return stopReason(firstError: firstError)
        }
    }

    /// Trata o resultado de um trecho: avisa o progresso, guarda o primeiro
    /// erro e devolve o trecho cancelado a `pendente`.
    /// - Returns: `false` quando os trechos em andamento devem ser cancelados
    ///   (401/403: a geração inteira falha, R8).
    private func handle(_ result: ChunkResult, generationID: UUID, firstError: inout (UUID, ProviderError)?) async -> Bool {
        switch result {
        case .ready:
            if let snapshot = try? await store.info(generationID) { await events?.progress(snapshot) }
            return true
        case .failed(let chunk, let error):
            if firstError == nil {
                firstError = (chunk, error)
            } else {
                // Só o primeiro erro vira `falhou`; os outros voltam a `pendente` (12.2).
                try? await store.returnChunkToPending(chunk)
            }
            if case .chaveRecusada = error { return false }
            if case .semSaldo = error { return false }
            return true
        case .cancelled(let chunk):
            try? await store.returnChunkToPending(chunk)
            return true
        }
    }

    /// Por que a rodada parou: cancelada, erro, pausa pela pessoa ou fim.
    private func stopReason(firstError: (UUID, ProviderError)?) -> Stop {
        if Task.isCancelled { return .cancelled }
        if let (chunk, error) = firstError { return .error(failedChunk: chunk, error) }
        if pauseRequested { return .userPaused }
        return .finished
    }

    /// Gera um trecho: marca `gerando`, sintetiza com a `RetryPolicy` (R8,
    /// contando tentativas), grava em `Audio/<geração>/<ordem>.<formato>` e
    /// marca pronto com o gasto do trecho (R10). Áudio que chega depois de um
    /// cancelamento é salvo do mesmo jeito.
    private static func process(_ job: ChunkJob, info: GenerationInfo, provider: any SpeechProvider,
                                store: GenerationStore, retry: RetryPolicy) async -> ChunkResult {
        do {
            try await store.markChunkGenerating(job.id)
            let base = store.audio.url(for: "\(info.id.uuidString)/\(job.order)")
            let context = SynthesisContext(
                voiceID: info.vozId, model: info.modelo, language: info.language,
                previousText: job.previousText, nextText: job.nextText, outputURLWithoutExtension: base
            )
            let audio = try await retry.run(
                onRetry: { _ in try? await store.incrementAttempts(job.id) },
                { try await provider.synthesize(job.text, context: context) }
            )
            // Sem checar cancelamento aqui: o áudio chegou e já foi cobrado —
            // fica salvo mesmo que a rodada tenha sido interrompida (princípio 4).
            let relative = AudioStorage.relativePath(generationID: info.id, order: job.order, format: audio.format)
            let cost = Estimates.gastoDoTrecho(caracteres: job.text.count, provedor: info.provedor, modelo: info.modelo)
            try await store.markChunkReady(trechoID: job.id, arquivoAudio: relative, formato: audio.format,
                                           duracaoSegundos: audio.durationSeconds, cost: cost)
            return .ready
        } catch is CancellationError {
            return .cancelled(job.id)
        } catch let error as ProviderError {
            return .failed(job.id, error)
        } catch {
            if Task.isCancelled { return .cancelled(job.id) }
            return .failed(job.id, .instavel)
        }
    }
}
