import SwiftData
import XCTest
@testable import LePraMim

/// Testes do `GenerationStore` (seção 7.5, R10, R11).
@MainActor
final class GenerationStoreTests: XCTestCase {
    /// Cria um item salvo e devolve o ambiente e o item.
    private func makeItem() throws -> (DataTestEnvironment, ItemBiblioteca) {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        return (env, item)
    }

    /// Trechos da geração em ordem, lidos de um contexto novo.
    private func chunks(_ env: DataTestEnvironment) throws -> [Trecho] {
        try ModelContext(env.container).fetch(FetchDescriptor<Trecho>(sortBy: [SortDescriptor(\.ordem)]))
    }

    /// Geração única, lida de um contexto novo.
    private func generation(_ env: DataTestEnvironment) throws -> GeracaoAudio {
        try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<GeracaoAudio>()).first)
    }

    /// `createGeneration` cria trechos pendentes com `ordem` 0..n-1 sem repetição.
    func testCreateGenerationNumbersChunksUniquely() async throws {
        let (env, item) = try makeItem()
        _ = try await env.generations.createGeneration(
            itemID: item.id, request: geminiRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 3)
        )
        let all = try chunks(env)
        XCTAssertEqual(all.map(\.ordem), [0, 1, 2])
        XCTAssertTrue(all.allSatisfy { $0.status == .pendente })
        let gen = try generation(env)
        XCTAssertEqual(gen.status, .pendente)
        XCTAssertEqual(gen.totalTrechos, 3)
        XCTAssertEqual(gen.item?.id, item.id)
    }

    /// Critério 8.1 / R10: `markChunkReady` atualiza os 3 campos desnormalizados,
    /// cria um `RegistroGasto` por trecho de provedor pago e conclui no último.
    func testMarkChunkReadyUpdatesDenormalizedFieldsAndCreatesSpendRecord() async throws {
        let (env, item) = try makeItem()
        let store = env.generations
        let generationID = try await store.createGeneration(
            itemID: item.id, request: geminiRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 2)
        )
        let all = try chunks(env)
        let first = all[0]
        try await store.markChunkReady(
            trechoID: first.id, arquivoAudio: "\(generationID)/0.m4a", formato: .m4a,
            duracaoSegundos: 4.5, cost: ChunkCost(usd: 0.01, creditos: nil)
        )
        var gen = try generation(env)
        XCTAssertEqual(gen.trechosProntos, 1)
        XCTAssertEqual(gen.caracteresEnviados, first.texto.count)
        XCTAssertEqual(gen.duracaoTotalSegundos, 4.5, accuracy: 0.0001)
        XCTAssertEqual(gen.status, .pendente)

        // Repetir o mesmo trecho não conta duas vezes.
        try await store.markChunkReady(
            trechoID: first.id, arquivoAudio: "\(generationID)/0.m4a", formato: .m4a,
            duracaoSegundos: 4.5, cost: ChunkCost(usd: 0.01, creditos: nil)
        )
        try await store.markChunkReady(
            trechoID: all[1].id, arquivoAudio: "\(generationID)/1.m4a", formato: .m4a,
            duracaoSegundos: 5, cost: ChunkCost(usd: 0.02, creditos: nil)
        )
        gen = try generation(env)
        XCTAssertEqual(gen.trechosProntos, 2)
        XCTAssertEqual(gen.caracteresEnviados, DataTestEnvironment.sampleText.count)
        XCTAssertEqual(gen.duracaoTotalSegundos, 9.5, accuracy: 0.0001)
        XCTAssertEqual(gen.status, .concluida)
        XCTAssertEqual(gen.concluidaEm, env.clock.now)

        let records = try ModelContext(env.container).fetch(FetchDescriptor<RegistroGasto>())
        XCTAssertEqual(records.count, 2)
        XCTAssertTrue(records.allSatisfy { $0.provedor == .gemini && $0.modelo == "modelo-tts-de-teste" })
        XCTAssertEqual(records.map(\.caracteres).reduce(0, +), DataTestEnvironment.sampleText.count)
        XCTAssertEqual(records.compactMap(\.custoEstimadoUsd).reduce(0, +), 0.03, accuracy: 0.0001)
    }

    /// R10: a voz do iPhone não gera `RegistroGasto`.
    func testMarkChunkReadyWithIphoneVoiceCreatesNoSpendRecord() async throws {
        let (env, item) = try makeItem()
        let store = env.generations
        _ = try await store.createGeneration(
            itemID: item.id, request: iphoneRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 1)
        )
        let chunk = try XCTUnwrap(try chunks(env).first)
        try await store.markChunkReady(
            trechoID: chunk.id, arquivoAudio: "x/0.m4a", formato: .m4a, duracaoSegundos: 2, cost: .free
        )
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<RegistroGasto>()), 0)
        XCTAssertEqual(try generation(env).status, .concluida)
    }

    /// R11: trechos `gerando` voltam a `pendente`; só gerações `gerando` são
    /// devolvidas para retomar sozinhas — `pausada` fica parada.
    func testResumePendingResetsChunksAndReturnsOnlyRunningGenerations() async throws {
        let env = try DataTestEnvironment()
        let running = ItemBiblioteca(titulo: "Em geração", origem: .documento, texto: DataTestEnvironment.sampleText)
        let paused = ItemBiblioteca(titulo: "Pausado", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(running)
        try env.library.save(paused)
        let store = env.generations
        let runningID = try await store.createGeneration(
            itemID: running.id, request: geminiRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 2)
        )
        let pausedID = try await store.createGeneration(
            itemID: paused.id, request: geminiRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 2)
        )

        // Simula o app encerrado no meio: uma geração gerando, outra pausada.
        let setup = ModelContext(env.container)
        for gen in try setup.fetch(FetchDescriptor<GeracaoAudio>()) {
            gen.status = gen.id == runningID ? .gerando : .pausada
            gen.trechos.first?.status = .gerando
        }
        try setup.save()

        let toResume = try await store.resumePending()

        XCTAssertEqual(toResume, [runningID])
        XCTAssertFalse(toResume.contains(pausedID))
        XCTAssertTrue(try chunks(env).allSatisfy { $0.status == .pendente })
    }

    /// "Remover áudio" apaga arquivos e geração, mas mantém o texto do item.
    func testRemoveAudioKeepsItemText() async throws {
        let (env, item) = try makeItem()
        let store = env.generations
        let generationID = try await store.createGeneration(
            itemID: item.id, request: iphoneRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 1)
        )
        let chunk = try XCTUnwrap(try chunks(env).first)
        let path = AudioStorage.relativePath(generationID: generationID, order: 0, format: .m4a)
        let url = try env.writeFakeAudio(path)
        try await store.markChunkReady(trechoID: chunk.id, arquivoAudio: path, formato: .m4a, duracaoSegundos: 2, cost: .free)

        try await store.removeAudio(itemID: item.id)

        XCTAssertFalse(FileManager.default.fileExists(atPath: url.path))
        let check = ModelContext(env.container)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<GeracaoAudio>()), 0)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<Trecho>()), 0)
        XCTAssertEqual(try check.fetch(FetchDescriptor<ItemBiblioteca>()).first?.texto, DataTestEnvironment.sampleText)
    }

    /// Um item tem no máximo uma geração (seção 7.3): criar outra é recusado
    /// em vez de deixar a antiga órfã.
    func testCreateGenerationRejectsItemThatAlreadyHasOne() async throws {
        let (env, item) = try makeItem()
        let store = env.generations
        _ = try await store.createGeneration(
            itemID: item.id, request: iphoneRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 1)
        )
        do {
            _ = try await store.createGeneration(
                itemID: item.id, request: geminiRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 1)
            )
            XCTFail("Deveria recusar a segunda geração")
        } catch {
            XCTAssertEqual(error as? GenerationStoreError, .itemJaTemGeracao)
        }
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<GeracaoAudio>()), 1)
    }
}
