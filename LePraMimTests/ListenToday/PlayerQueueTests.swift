import SwiftData
import XCTest
@testable import LePraMim

/// Testes do modo fila "Ouvir hoje" do player (R25, épico 8.14), com
/// arquivos de silêncio reais (0,5 s por trecho).
@MainActor
final class PlayerQueueTests: XCTestCase {
    /// Cria um item com um trecho; `ready` deixa o trecho pronto (geração concluída).
    private func makeItem(_ env: DataTestEnvironment, _ title: String, ready: Bool) async throws -> UUID {
        let item = ItemBiblioteca(titulo: title, origem: .documento, texto: "Uma frase curta.")
        try env.library.save(item)
        guard ready else { return item.id }
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let generationID = try await env.generations.createGeneration(
            itemID: item.id, request: request, chunks: Chunker.chunk(item.texto, limit: 200)
        )
        try await env.generations.setGenerating(generationID)
        let chunk = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<Trecho>())
            .first { $0.geracao?.id == generationID })
        try await env.generations.skipChunk(chunk.id)
        return item.id
    }

    /// Espera uma condição por até `seconds`.
    private func wait(_ seconds: Double = 5, until condition: () -> Bool) async throws {
        let deadline = Date().addingTimeInterval(seconds)
        while !condition(), Date() < deadline { try await Task.sleep(for: .milliseconds(50)) }
    }

    /// No fim de um item, o próximo começa sozinho; itens sem áudio são
    /// pulados; no fim da fila, para.
    func testAdvancesSkipsItemsWithoutAudioAndStopsAtEnd() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeItem(env, "Primeiro", ready: true)
        let noAudio = try await makeItem(env, "Sem áudio", ready: false)
        let last = try await makeItem(env, "Último", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)

        await player.playQueue([first, noAudio, last])
        XCTAssertEqual(player.itemID, first)
        XCTAssertEqual(player.queueLabel, "Ouvir hoje · 1 de 3")
        XCTAssertTrue(player.isPlaying)

        try await wait { player.itemID == last }
        XCTAssertEqual(player.itemID, last)
        XCTAssertEqual(player.queueLabel, "Ouvir hoje · 3 de 3")

        try await wait { !player.isPlaying }
        XCTAssertFalse(player.isPlaying)
        XCTAssertEqual(player.itemID, last)
        player.stop()
        XCTAssertNil(player.queueLabel)
    }

    /// Próximo e anterior (fones, tela de bloqueio); item já ouvido toca do início.
    func testNextPreviousAndFinishedFromStart() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeItem(env, "Primeiro", ready: true)
        let second = try await makeItem(env, "Segundo", ready: true)
        let item = try XCTUnwrap(try env.library.item(id: second))
        try env.library.updatePlayback(item, position: 0.4, state: .concluido)
        let player = PlayerController(store: env.generations, library: env.library)

        await player.playQueue([first, second])
        await player.nextInQueue()
        XCTAssertEqual(player.itemID, second)
        XCTAssertEqual(player.currentTime, 0, accuracy: 0.01, "item ouvido recomeça do início")
        await player.previousInQueue()
        XCTAssertEqual(player.itemID, first)
        player.stop()
    }

    /// Abrir um item avulso sai do modo fila.
    func testLoadingSingleItemLeavesQueue() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeItem(env, "Primeiro", ready: true)
        let second = try await makeItem(env, "Segundo", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)
        await player.playQueue([first, second])
        await player.load(itemID: second)
        XCTAssertNil(player.queueLabel)
        player.stop()
    }

    /// Reordenar ou remover na T24 enquanto toca mantém o item atual.
    func testQueueChangedKeepsCurrentItem() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeItem(env, "Primeiro", ready: true)
        let second = try await makeItem(env, "Segundo", ready: true)
        let third = try await makeItem(env, "Terceiro", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)
        await player.playQueue([first, second, third])
        player.queueChanged([third, first])
        XCTAssertEqual(player.queueLabel, "Ouvir hoje · 2 de 2")
        await player.nextInQueue()
        XCTAssertEqual(player.itemID, first, "não há próximo depois do último")
        XCTAssertFalse(player.isPlaying)
        player.stop()
    }

    // MARK: - Achados do verificador (28/11/2026)

    /// Achado 1a e 5: "próximo" no último item para o áudio de verdade e
    /// sai do modo fila (rótulo e próximo/anterior somem).
    func testNextAtLastItemReallyStopsAndLeavesQueue() async throws {
        let env = try DataTestEnvironment()
        let only = try await makeItem(env, "Único", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)
        await player.playQueue([only])
        XCTAssertTrue(player.isAudioRunning)
        await player.nextInQueue()
        XCTAssertFalse(player.isAudioRunning, "o áudio não pode continuar com a tela em pausa")
        XCTAssertFalse(player.isPlaying)
        XCTAssertNil(player.queueLabel)
        player.stop()
    }

    /// Achado 1b: "anterior" sem item anterior com áudio volta ao início do atual.
    func testPreviousWithoutPlayableItemRestartsCurrent() async throws {
        let env = try DataTestEnvironment()
        let noAudio = try await makeItem(env, "Sem áudio", ready: false)
        let current = try await makeItem(env, "Atual", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)
        await player.playQueue([noAudio, current], startAt: 1)
        await player.previousInQueue()
        XCTAssertEqual(player.itemID, current)
        XCTAssertTrue(player.isPlaying)
        XCTAssertTrue(player.isAudioRunning)
        player.stop()
    }

    /// Achado 1d: "Tocar tudo" sem nenhum item com áudio não mexe no que já toca.
    func testPlayQueueWithoutPlayableItemKeepsCurrentPlayback() async throws {
        let env = try DataTestEnvironment()
        let single = try await makeItem(env, "Avulso", ready: true)
        let noAudio = try await makeItem(env, "Sem áudio", ready: false)
        let player = PlayerController(store: env.generations, library: env.library)
        await player.load(itemID: single)
        await player.playQueue([noAudio])
        XCTAssertEqual(player.itemID, single)
        XCTAssertTrue(player.isPlaying)
        XCTAssertNil(player.queueLabel, "o item tocando não é da fila")
        player.stop()
    }

    /// Achado 3: o item atual sai da fila e depois o seguinte também; o
    /// próximo continua sendo o certo, e o rótulo some (o item não é da fila).
    func testRemovingCurrentThenNextKeepsRightNext() async throws {
        let env = try DataTestEnvironment()
        let items = try await [makeItem(env, "A", ready: true), makeItem(env, "B", ready: true),
                               makeItem(env, "C", ready: true), makeItem(env, "D", ready: true)]
        let player = PlayerController(store: env.generations, library: env.library)
        await player.playQueue(items)
        player.queueChanged([items[1], items[2], items[3]])
        XCTAssertNil(player.queueLabel)
        player.queueChanged([items[2], items[3]])
        await player.nextInQueue()
        XCTAssertEqual(player.itemID, items[2])
        XCTAssertEqual(player.queueLabel, "Ouvir hoje · 1 de 2")
        player.stop()
    }

    /// Achado 7: item com geração pausada sem nenhum trecho pronto é pulado.
    func testPausedGenerationWithoutAudioIsSkipped() async throws {
        let env = try DataTestEnvironment()
        let paused = try await makeItem(env, "Pausado", ready: false)
        let request = GenerationRequest(provedor: .gemini, modelo: "m", vozId: "Kore", vozNome: "Kore",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let generationID = try await env.generations.createGeneration(
            itemID: paused, request: request, chunks: Chunker.chunk("Uma frase curta.", limit: 200)
        )
        try await env.generations.pause(generationID, code: "sem_saldo", message: "x")
        let next = try await makeItem(env, "Próximo", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)
        await player.playQueue([paused, next])
        XCTAssertEqual(player.itemID, next)
        player.stop()
    }

    /// Achado 4: cada item que entra pela fila avisa (selo "Novo", último tocado).
    func testEachQueueItemIsReported() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeItem(env, "Primeiro", ready: true)
        let second = try await makeItem(env, "Segundo", ready: true)
        let player = PlayerController(store: env.generations, library: env.library)
        var started: [UUID] = []
        player.onQueueItemStarted = { started.append($0) }
        await player.playQueue([first, second])
        await player.nextInQueue()
        XCTAssertEqual(started, [first, second])
        player.stop()
    }

    /// Próximo item ainda gerando: o player espera (G2) e continua sozinho
    /// quando o trecho 0 dele fica pronto.
    func testWaitsForNextItemStillGenerating() async throws {
        let env = try DataTestEnvironment()
        let first = try await makeItem(env, "Primeiro", ready: true)
        let second = try await makeItem(env, "Segundo", ready: false)
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let generationID = try await env.generations.createGeneration(
            itemID: second, request: request, chunks: Chunker.chunk("Uma frase curta.", limit: 200)
        )
        try await env.generations.setGenerating(generationID)
        let player = PlayerController(store: env.generations, library: env.library)

        await player.playQueue([first, second])
        try await wait { player.itemID == second }
        XCTAssertEqual(player.itemID, second)
        XCTAssertFalse(player.isAudioRunning)
        XCTAssertTrue(player.isPreparing)

        let chunk = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<Trecho>())
            .first { $0.geracao?.id == generationID })
        try await env.generations.skipChunk(chunk.id)
        await player.refresh()
        XCTAssertTrue(player.isPlaying)
        XCTAssertTrue(player.isAudioRunning)
        player.stop()
    }
}
