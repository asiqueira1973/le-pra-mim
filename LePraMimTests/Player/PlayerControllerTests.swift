import SwiftData
import XCTest
@testable import LePraMim

/// Testes do `PlayerController` com arquivos de silêncio reais (critérios 8.8).
@MainActor
final class PlayerControllerTests: XCTestCase {
    /// Cria um item com 3 trechos pendentes e devolve ambiente, item e trechos em ordem.
    private func setUpGeneration() async throws -> (DataTestEnvironment, UUID, [UUID]) {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento,
                                  texto: "Primeira frase.\n\nSegunda frase.\n\nTerceira frase.")
        try env.library.save(item)
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let generationID = try await env.generations.createGeneration(
            itemID: item.id, request: request, chunks: Chunker.chunk(item.texto, limit: 16)
        )
        try await env.generations.setGenerating(generationID)
        let chunks = try ModelContext(env.container).fetch(FetchDescriptor<Trecho>(sortBy: [SortDescriptor(\.ordem)]))
        XCTAssertEqual(chunks.count, 3)
        return (env, item.id, chunks.map(\.id))
    }

    /// Deixa o trecho pronto com 0,5 s de silêncio.
    private func makeReady(_ env: DataTestEnvironment, _ chunkID: UUID) async throws {
        try await env.generations.skipChunk(chunkID)
    }

    /// Critério 8.8: começa a tocar quando o trecho 0 fica pronto; antes,
    /// "Preparando".
    func testStartsWhenFirstChunkIsReady() async throws {
        let (env, itemID, chunks) = try await setUpGeneration()
        let player = PlayerController(store: env.generations, library: env.library)

        await player.load(itemID: itemID)
        XCTAssertTrue(player.isPreparing)
        XCTAssertTrue(player.isWaitingForChunk)

        try await makeReady(env, chunks[0])
        await player.refresh()
        XCTAssertFalse(player.isPreparing)
        XCTAssertTrue(player.isPlaying)
        XCTAssertFalse(player.isWaitingForChunk)
        player.stop()
    }

    /// Critério 8.8: sem o trecho seguinte pronto, mostra "Gerando o próximo
    /// trecho…" e continua sozinho quando ele fica pronto.
    func testWaitsForNextChunkAndContinues() async throws {
        let (env, itemID, chunks) = try await setUpGeneration()
        try await makeReady(env, chunks[0])
        let player = PlayerController(store: env.generations, library: env.library)
        await player.load(itemID: itemID)
        XCTAssertTrue(player.isPlaying)

        // O trecho 0 (0,5 s) termina antes de o 1 ficar pronto.
        let deadline = Date().addingTimeInterval(5)
        while !player.isWaitingForChunk, Date() < deadline { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertTrue(player.isWaitingForChunk)

        try await makeReady(env, chunks[1])
        await player.refresh()
        XCTAssertFalse(player.isWaitingForChunk)
        XCTAssertTrue(player.isPlaying)
        player.stop()
    }

    /// Critério 8.8: a posição é salva ao pausar e o item reabre nela.
    func testPositionSavedOnPauseAndRestored() async throws {
        let (env, itemID, chunks) = try await setUpGeneration()
        for chunk in chunks { try await makeReady(env, chunk) }
        let player = PlayerController(store: env.generations, library: env.library)
        await player.load(itemID: itemID, autoplay: false)
        player.play()
        player.seek(to: 0.8)
        player.pause()

        let stored = try XCTUnwrap(try env.library.item(id: itemID))
        XCTAssertEqual(stored.posicaoSegundos, 0.8, accuracy: 0.05)

        let reopened = PlayerController(store: env.generations, library: env.library)
        await reopened.load(itemID: itemID, autoplay: false)
        XCTAssertEqual(reopened.currentTime, 0.8, accuracy: 0.05)
        player.stop()
        reopened.stop()
    }

    /// Critério 8.8: velocidades permitidas.
    func testRates() {
        XCTAssertEqual(PlayerController.rates, [0.75, 1, 1.25, 1.5, 1.75, 2])
        XCTAssertEqual(PlayerView.rateLabel(1.25), "1,25×")
        XCTAssertEqual(PlayerView.rateLabel(1), "1×")
        XCTAssertEqual(PlayerView.time(3_723), "1:02:03")
    }

    /// Achado do verificador (C3): cancelar a geração com o áudio tocando para
    /// o player e esvazia a fila (o áudio foi apagado).
    func testCancellingGenerationWhilePlayingStops() async throws {
        let (env, itemID, chunks) = try await setUpGeneration()
        try await makeReady(env, chunks[0])
        let player = PlayerController(store: env.generations, library: env.library)
        await player.load(itemID: itemID)
        XCTAssertTrue(player.isPlaying)
        let generationID = try XCTUnwrap(player.snapshot?.generation?.id)

        try await env.generations.cancel(generationID)
        await player.refresh()

        XCTAssertFalse(player.isPlaying)
        XCTAssertFalse(player.isWaitingForChunk)
        XCTAssertTrue(player.timeline.chunks.isEmpty)
        XCTAssertFalse(player.hasQueuedAudio)
        player.stop()
    }

    /// R14 (revisada em 28/11/2026 após teste no aparelho): ao gerar de novo
    /// com outra voz, a voz antiga para; o player mostra "Preparando o
    /// áudio…" e começa do início com a voz nova quando o trecho 0 dela fica pronto.
    func testRegeneratingWaitsForNewVoice() async throws {
        let (env, itemID, chunks) = try await setUpGeneration()
        try await makeReady(env, chunks[0])
        let player = PlayerController(store: env.generations, library: env.library)
        await player.load(itemID: itemID)
        XCTAssertTrue(player.isPlaying)

        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "outra", vozNome: "Outra",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let newID = try await env.generations.createReplacementGeneration(
            itemID: itemID, request: request, chunks: Chunker.chunk("Primeira frase.\n\nSegunda frase.", limit: 16)
        )
        await player.refresh()
        XCTAssertFalse(player.isPlaying, "a voz antiga não continua tocando")
        XCTAssertTrue(player.isPreparing)
        player.play()
        XCTAssertFalse(player.isPlaying, "tocar não volta para a voz antiga")

        try await env.generations.setGenerating(newID)
        let newChunks = try ModelContext(env.container).fetch(FetchDescriptor<Trecho>())
            .filter { $0.geracao?.id == newID }.sorted { $0.ordem < $1.ordem }
        try await makeReady(env, newChunks[0].id)
        await player.refresh()

        XCTAssertEqual(player.snapshot?.generation?.id, newID)
        XCTAssertFalse(player.isPreparing)
        XCTAssertTrue(player.isPlaying, "começa sozinho com a voz nova")
        XCTAssertEqual(player.currentTime, 0, accuracy: 0.01)
        player.stop()
    }

    /// Bug de 28/11/2026 (visto no aparelho): depois de ouvir até o fim,
    /// "Tocar" não fazia nada. Agora recomeça do início. E o item que
    /// terminou sai do mini player (`isFinished`).
    func testPlayAfterEndRestartsFromBeginning() async throws {
        let (env, itemID, chunks) = try await setUpGeneration()
        for chunk in chunks { try await makeReady(env, chunk) }
        let player = PlayerController(store: env.generations, library: env.library)
        await player.load(itemID: itemID)
        XCTAssertFalse(player.isFinished)

        let deadline = Date().addingTimeInterval(6)
        while player.isPlaying, Date() < deadline { try await Task.sleep(for: .milliseconds(50)) }
        XCTAssertFalse(player.isPlaying)
        XCTAssertTrue(player.isFinished, "terminou: o mini player some")

        player.play()
        XCTAssertTrue(player.isPlaying)
        XCTAssertTrue(player.isAudioRunning)
        XCTAssertEqual(player.currentTime, 0, accuracy: 0.05)
        XCTAssertFalse(player.isFinished)
        player.stop()
    }
}
