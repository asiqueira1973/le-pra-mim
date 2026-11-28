import SwiftData
import XCTest
@testable import LePraMim

/// Provedor falso para a fila: grava 0,1 s de silêncio por trecho e deixa o
/// teste decidir, por ordem e tentativa, se responde, falha ou trava.
final class FakeSpeechProvider: SpeechProvider, @unchecked Sendable {
    /// O que fazer com um trecho.
    enum Behavior {
        case audio
        case fail(ProviderError)
        /// Fica esperando até ser cancelado (simula requisição lenta).
        case hang
        /// Demora sem atender ao cancelamento e entrega o áudio (requisição
        /// que já foi paga e chega depois do pedido de parar).
        case slowAudio
    }

    let id: Provedor
    var chunkLimit: Int { id.chunkLimit }
    private let lock = NSLock()
    private let behavior: @Sendable (_ order: Int, _ attempt: Int) -> Behavior
    private var inFlight = 0
    private(set) var maxInFlight = 0
    private var calls: [Int: Int] = [:]
    private var contexts: [Int: SynthesisContext] = [:]

    /// Cria com o provedor que finge ser e o comportamento por trecho.
    init(_ provedor: Provedor = .gemini, behavior: @escaping @Sendable (Int, Int) -> Behavior = { _, _ in .audio }) {
        self.id = provedor
        self.behavior = behavior
    }

    /// Quantas vezes cada ordem foi pedida.
    var callsByOrder: [Int: Int] { lock.withLock { calls } }
    /// Contexto recebido por ordem (R19).
    func context(for order: Int) -> SynthesisContext? { lock.withLock { contexts[order] } }

    func validateKey(_ key: String) async throws {}
    func listModels() async throws -> [VoiceModel] { [] }
    func listVoices(model: String?) async throws -> [Voice] { [] }
    func estimateCost(characters: Int, model: String?) -> CostEstimate { .gratis }

    /// Responde conforme o comportamento; a ordem vem do nome do arquivo.
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio {
        let order = Int(context.outputURLWithoutExtension.lastPathComponent) ?? -1
        let attempt = lock.withLock { () -> Int in
            calls[order, default: 0] += 1
            contexts[order] = context
            inFlight += 1
            maxInFlight = max(maxInFlight, inFlight)
            return calls[order] ?? 1
        }
        defer { lock.withLock { inFlight -= 1 } }
        try await Task.sleep(for: .milliseconds(20))
        switch behavior(order, attempt) {
        case .audio:
            let url = context.outputURLWithoutExtension.appendingPathExtension("m4a")
            let duration = try SilenceWriter.write(seconds: 0.1, to: url)
            return SynthesizedAudio(fileURL: url, format: .m4a, durationSeconds: duration)
        case .fail(let error):
            throw error
        case .hang:
            try await Task.sleep(for: .seconds(600))
            throw CancellationError()
        case .slowAudio:
            // Espera que ignora o cancelamento (a resposta já estava a caminho).
            await withCheckedContinuation { continuation in
                DispatchQueue.global().asyncAfter(deadline: .now() + 0.3) { continuation.resume() }
            }
            let url = context.outputURLWithoutExtension.appendingPathExtension("m4a")
            let duration = try SilenceWriter.write(seconds: 0.1, to: url)
            return SynthesizedAudio(fileURL: url, format: .m4a, durationSeconds: duration)
        }
    }
}

/// Testes do motor de geração (critérios do épico 8.7).
@MainActor
final class GenerationQueueTests: XCTestCase {
    /// Cria um item com `chunks` trechos de texto e a geração pendente.
    private func makeGeneration(_ env: DataTestEnvironment, chunks: Int, provedor: Provedor = .gemini,
                                title: String = "Dom Casmurro") async throws -> UUID {
        let paragraphs = (0..<chunks).map { "Parágrafo \($0) de teste com algumas palavras." }
        let item = ItemBiblioteca(titulo: title, origem: .documento, texto: paragraphs.joined(separator: "\n\n"))
        try env.library.save(item)
        let drafts = Chunker.chunk(item.texto, limit: 50)
        XCTAssertEqual(drafts.count, chunks)
        let request = GenerationRequest(provedor: provedor, modelo: provedor == .vozIphone ? nil : "modelo-teste",
                                        vozId: "Kore", vozNome: "Kore", custoEstimadoMin: nil, custoEstimadoMax: nil,
                                        creditosEstimados: nil)
        return try await env.generations.createGeneration(itemID: item.id, request: request, chunks: drafts)
    }

    /// Fila com o provedor falso e esperas registradas (sem esperar de verdade).
    private func makeQueue(_ env: DataTestEnvironment, store: GenerationStore? = nil,
                           provider: FakeSpeechProvider, sleeper: RecordingSleeper = RecordingSleeper()) -> GenerationQueue {
        GenerationQueue(store: store ?? env.generations, makeProvider: { _, _ in provider },
                        retry: RetryPolicy(sleeper: sleeper))
    }

    /// Geração lida de um contexto novo.
    private func generation(_ env: DataTestEnvironment, _ id: UUID) throws -> GeracaoAudio? {
        try ModelContext(env.container).fetch(FetchDescriptor<GeracaoAudio>()).first { $0.id == id }
    }

    /// Critério 8.7 / R7: 20 trechos, no máximo 2 em paralelo; todos prontos,
    /// com arquivo no disco e um `RegistroGasto` por trecho (R10). R19: cada
    /// trecho recebe o texto do vizinho.
    func testRunsTwentyChunksWithAtMostTwoInParallel() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 20)
        let provider = FakeSpeechProvider()
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(id)
        await queue.waitUntilIdle()

        let gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .concluida)
        XCTAssertEqual(gen.trechosProntos, 20)
        XCTAssertEqual(provider.maxInFlight, 2)
        XCTAssertTrue(gen.trechos.allSatisfy { chunk in
            chunk.arquivoAudio.map { FileManager.default.fileExists(atPath: env.audio.url(for: $0).path) } ?? false
        })
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<RegistroGasto>()), 20)
        XCTAssertEqual(provider.context(for: 5)?.previousText, "Parágrafo 4 de teste com algumas palavras.")
        XCTAssertEqual(provider.context(for: 5)?.nextText, "Parágrafo 6 de teste com algumas palavras.")
        XCTAssertNil(provider.context(for: 0)?.previousText)
    }

    /// Critério 8.7 / R7: uma geração ativa por vez; a segunda espera `pendente`.
    func testOneActiveGenerationAtATime() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeGeneration(env, chunks: 4, title: "Primeiro")
        let second = try await makeGeneration(env, chunks: 4, title: "Segundo")
        let provider = FakeSpeechProvider()
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(first)
        await queue.enqueue(second)
        let active = await queue.activeID
        XCTAssertEqual(active, first)
        XCTAssertEqual(try generation(env, second)?.status, .pendente)

        await queue.waitUntilIdle()
        XCTAssertEqual(try generation(env, first)?.status, .concluida)
        XCTAssertEqual(try generation(env, second)?.status, .concluida)
        XCTAssertEqual(provider.maxInFlight, 2, "nunca mais de 2 trechos, mesmo com 2 gerações")
    }

    /// Critério 8.7 / R11: matar o app no meio de 20 trechos e reabrir retoma
    /// do primeiro trecho não pronto, sem gerar de novo os prontos.
    func testKillAndRelaunchResumesWithoutRegeneratingReadyChunks() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 20)
        let first = FakeSpeechProvider { order, _ in order < 7 ? .audio : .hang }
        let queue = makeQueue(env, provider: first)
        await queue.enqueue(id)
        while (try generation(env, id)?.trechosProntos ?? 0) < 7 { try await Task.sleep(for: .milliseconds(20)) }
        await queue.suspendForBackgroundExpiry()

        // Simula o processo morto: trechos que estavam em requisição ficam `gerando`.
        let crash = ModelContext(env.container)
        for chunk in try crash.fetch(FetchDescriptor<Trecho>()) where chunk.status == .pendente && chunk.ordem < 9 {
            chunk.status = .gerando
        }
        try crash.save()
        XCTAssertEqual(try generation(env, id)?.status, .gerando)

        // Reabertura: novo store e nova fila sobre o mesmo banco.
        let relaunched = GenerationStore(modelContainer: env.container, audio: env.audio, clock: env.clock)
        let second = FakeSpeechProvider()
        let newQueue = makeQueue(env, store: relaunched, provider: second)
        try await newQueue.resumeOnLaunch()
        await newQueue.waitUntilIdle()

        XCTAssertEqual(try generation(env, id)?.status, .concluida)
        XCTAssertEqual(try generation(env, id)?.trechosProntos, 20)
        XCTAssertTrue(second.callsByOrder.keys.allSatisfy { $0 >= 7 }, "regerou trecho pronto: \(second.callsByOrder)")
        XCTAssertEqual(second.callsByOrder.count, 13)
    }

    /// Critério 8.6/8.7 / R8: 401 falha a geração inteira com E7, sem novas
    /// tentativas nem trechos novos.
    func testRejectedKeyFailsWholeGeneration() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 6)
        let provider = FakeSpeechProvider { _, _ in .fail(.chaveRecusada(.gemini)) }
        let sleeper = RecordingSleeper()
        let queue = makeQueue(env, provider: provider, sleeper: sleeper)

        await queue.enqueue(id)
        await queue.waitUntilIdle()

        let gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .falhou)
        XCTAssertEqual(gen.erroCodigo, "chave_recusada")
        XCTAssertEqual(gen.erroMensagem, "A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini.")
        XCTAssertTrue(sleeper.delays.isEmpty)
        XCTAssertLessThanOrEqual(provider.callsByOrder.values.reduce(0, +), 2)
    }

    /// R8: tentativas esgotadas pausam (não falham) com E8; nada pronto se
    /// perde; "Tentar de novo" retoma e conclui.
    func testExhaustedRetriesPauseWithE8AndResume() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 4)
        let provider = FakeSpeechProvider { order, attempt in order == 2 && attempt <= 4 ? .fail(.instavel) : .audio }
        let sleeper = RecordingSleeper()
        let queue = makeQueue(env, provider: provider, sleeper: sleeper)

        await queue.enqueue(id)
        await queue.waitUntilIdle()

        var gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .pausada)
        XCTAssertEqual(gen.erroMensagem, "A Google Gemini não respondeu depois de 3 tentativas. "
                       + "A geração foi pausada e nada do que já ficou pronto foi perdido.")
        XCTAssertEqual(sleeper.delays, [2, 6, 18])
        let failed = try XCTUnwrap(gen.trechos.first { $0.ordem == 2 })
        XCTAssertEqual(failed.status, .falhou)
        XCTAssertEqual(failed.tentativas, 3)
        let readyBefore = gen.trechosProntos

        try await queue.resume(id)
        await queue.waitUntilIdle()
        gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .concluida)
        XCTAssertGreaterThanOrEqual(gen.trechosProntos, readyBefore)
    }

    /// R8 / E9: texto recusado (400) pausa com E9; "Pular trecho" grava 0,5 s
    /// de silêncio, marca o trecho como pulado e conclui sem gasto dele.
    func testRejectedTextPausesAndSkipChunkContinues() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 3)
        let provider = FakeSpeechProvider { order, _ in order == 1 ? .fail(.textoRecusado) : .audio }
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(id)
        await queue.waitUntilIdle()
        var gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .pausada)
        XCTAssertEqual(gen.erroMensagem, "A Google Gemini recusou um trecho deste texto.")
        let rejected = try XCTUnwrap(gen.trechos.first { $0.ordem == 1 })

        try await queue.skipChunk(rejected.id, generationID: id)
        await queue.waitUntilIdle()

        gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .concluida)
        let skipped = try XCTUnwrap(gen.trechos.first { $0.ordem == 1 })
        XCTAssertEqual(skipped.erroCodigo, "pulado")
        XCTAssertEqual(skipped.duracaoSegundos ?? 0, 0.5, accuracy: 0.1)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<RegistroGasto>()), 2)
    }

    /// Critério 8.7: pausar e retomar pela pessoa; o que estava em andamento é salvo.
    func testUserPauseAndResume() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 10)
        let provider = FakeSpeechProvider()
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(id)
        while (try generation(env, id)?.trechosProntos ?? 0) < 2 { try await Task.sleep(for: .milliseconds(10)) }
        try await queue.pause(id)
        await queue.waitUntilIdle()

        var gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .pausada)
        XCTAssertNil(gen.erroCodigo)
        XCTAssertLessThan(gen.trechosProntos, 10)
        XCTAssertFalse(gen.trechos.contains { $0.status == .gerando })

        try await queue.resume(id)
        await queue.waitUntilIdle()
        gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .concluida)
        XCTAssertTrue(provider.callsByOrder.values.allSatisfy { $0 == 1 }, "nenhum trecho gerado duas vezes")
    }

    /// Critério 8.7 / C3: cancelar apaga trechos e arquivos já gerados.
    func testCancelDeletesChunksAndFiles() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 8)
        let provider = FakeSpeechProvider { order, _ in order < 3 ? .audio : .hang }
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(id)
        while (try generation(env, id)?.trechosProntos ?? 0) < 3 { try await Task.sleep(for: .milliseconds(10)) }
        try await queue.cancel(id)

        XCTAssertNil(try generation(env, id))
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<Trecho>()), 0)
        XCTAssertTrue(env.audio.allRelativePaths().isEmpty)
        let item = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<ItemBiblioteca>()).first)
        XCTAssertNil(item.geracao)
    }

    /// R14: a geração antiga continua do item até o trecho 0 da nova ficar
    /// pronto; então a antiga e seus arquivos somem e a posição volta a 0.
    func testReplacementKeepsOldUntilFirstChunkOfNew() async throws {
        let env = try DataTestEnvironment()
        let suite = "teste-\(UUID().uuidString)"
        let store = GenerationStore(modelContainer: env.container, audio: env.audio, clock: env.clock,
                                    registry: ReplacementRegistry(suiteName: suite))
        let old = try await makeGeneration(env, chunks: 2)
        let queue = makeQueue(env, store: store, provider: FakeSpeechProvider())
        await queue.enqueue(old)
        await queue.waitUntilIdle()
        let item = try XCTUnwrap(try generation(env, old)?.item)
        let itemID = item.id
        let oldFiles = env.audio.allRelativePaths()
        XCTAssertEqual(oldFiles.count, 2)
        let context = ModelContext(env.container)
        try XCTUnwrap(try context.fetch(FetchDescriptor<ItemBiblioteca>()).first).posicaoSegundos = 12
        try context.save()

        let request = GenerationRequest(provedor: .elevenlabs, modelo: "eleven_multilingual_v2", vozId: "v1", vozNome: "Bento",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: 10)
        let new = try await store.createReplacementGeneration(
            itemID: itemID, request: request, chunks: Chunker.chunk(item.texto, limit: 50)
        )
        // Antes de gerar: o item ainda toca a antiga.
        XCTAssertEqual(try ModelContext(env.container).fetch(FetchDescriptor<ItemBiblioteca>()).first?.geracao?.id, old)

        await queue.enqueue(new)
        await queue.waitUntilIdle()

        let refreshed = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<ItemBiblioteca>()).first)
        XCTAssertEqual(refreshed.geracao?.id, new)
        XCTAssertEqual(refreshed.posicaoSegundos, 0)
        XCTAssertNil(try generation(env, old))
        XCTAssertTrue(Set(oldFiles).isDisjoint(with: env.audio.allRelativePaths()))
        XCTAssertNil(ReplacementRegistry(suiteName: suite).itemID(forGeneration: new))
    }

    /// R11: na abertura, geração `pendente` (pedida e nunca começada) também
    /// volta para a fila; `pausada` não.
    func testLaunchResumesPendingButNotPaused() async throws {
        let env = try DataTestEnvironment()
        let pending = try await makeGeneration(env, chunks: 2, title: "Pendente")
        let paused = try await makeGeneration(env, chunks: 2, title: "Pausado")
        try await env.generations.pause(paused)
        let queue = makeQueue(env, provider: FakeSpeechProvider())

        try await queue.resumeOnLaunch()
        await queue.waitUntilIdle()

        XCTAssertEqual(try generation(env, pending)?.status, .concluida)
        XCTAssertEqual(try generation(env, paused)?.status, .pausada)
    }

    /// Mensagens da geração batem com a seção 15.
    func testMessages() {
        XCTAssertEqual(GenerationMessages.progresso(4, de: 12), "Gerando áudio — parte 4 de 12")
        XCTAssertEqual(GenerationMessages.notificacaoPausada("Dom Casmurro"), "Geração pausada: Dom Casmurro")
        XCTAssertEqual(GenerationMessages.outcome(for: .semConexao, provedor: .gemini).message,
                       "Sem conexão. Verifique a internet e tente de novo.")
    }

    /// Achado do verificador: "Retomar" logo depois de "Pausar", enquanto os
    /// trechos em andamento terminam, não pode se perder.
    func testResumeRightAfterPauseKeepsGoing() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 8)
        let queue = makeQueue(env, provider: FakeSpeechProvider())

        await queue.enqueue(id)
        while (try generation(env, id)?.trechosProntos ?? 0) < 1 { try await Task.sleep(for: .milliseconds(5)) }
        try await queue.pause(id)
        try await queue.resume(id)
        await queue.waitUntilIdle()

        XCTAssertEqual(try generation(env, id)?.status, .concluida)
    }

    /// Achado do verificador (princípio 4): áudio que chega depois do pedido
    /// de parar (segundo plano expirou) já foi pago — fica pronto e não é
    /// gerado de novo na retomada.
    func testAudioArrivingAfterCancellationIsKept() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 4)
        let provider = FakeSpeechProvider { order, _ in order < 2 ? .slowAudio : .audio }
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(id)
        try await Task.sleep(for: .milliseconds(100))
        await queue.suspendForBackgroundExpiry()

        let gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.trechos.filter { $0.status == .pronto }.map(\.ordem).sorted(), [0, 1])
        XCTAssertEqual(gen.status, .gerando, "segundo plano expirado não muda o status (R12)")

        try await queue.resumeOnLaunch()
        await queue.waitUntilIdle()
        XCTAssertEqual(try generation(env, id)?.status, .concluida)
        XCTAssertEqual(provider.callsByOrder[0], 1)
        XCTAssertEqual(provider.callsByOrder[1], 1)
    }

    /// Achado do verificador (tabela 12.2): dois trechos que falham na mesma
    /// rodada — nenhum fica `gerando` dentro de geração pausada.
    func testTwoFailuresLeaveNoChunkGenerating() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 4)
        let provider = FakeSpeechProvider { order, _ in order < 2 ? .fail(.textoRecusado) : .audio }
        let queue = makeQueue(env, provider: provider)

        await queue.enqueue(id)
        await queue.waitUntilIdle()

        let gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .pausada)
        XCTAssertFalse(gen.trechos.contains { $0.status == .gerando })
    }

    /// Achado do verificador (tabela 12.1): pausar uma geração que falhou (E7)
    /// não existe — o status e o código E7 ficam.
    func testPauseDoesNotTurnFailedIntoPaused() async throws {
        let env = try DataTestEnvironment()
        let id = try await makeGeneration(env, chunks: 2)
        try await env.generations.fail(id, code: "chave_recusada", message: "E7")
        let queue = makeQueue(env, provider: FakeSpeechProvider())

        try await queue.pause(id)

        let gen = try XCTUnwrap(try generation(env, id))
        XCTAssertEqual(gen.status, .falhou)
        XCTAssertEqual(gen.erroCodigo, "chave_recusada")
    }
}
