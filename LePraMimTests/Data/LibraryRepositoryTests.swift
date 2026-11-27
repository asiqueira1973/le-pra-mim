import SwiftData
import XCTest
@testable import LePraMim

/// Testes do `LibraryRepository` (critérios do épico 8.1 e regra R2).
@MainActor
final class LibraryRepositoryTests: XCTestCase {
    /// `save` recalcula `contagemCaracteres` e carimba `atualizadoEm` (seção 7.5).
    func testSaveRecalculatesCountAndStampsDate() throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: "abc", agora: .distantPast)
        try env.library.save(item)
        item.texto = DataTestEnvironment.sampleText
        try env.library.save(item)
        XCTAssertEqual(item.contagemCaracteres, DataTestEnvironment.sampleText.count)
        XCTAssertEqual(item.atualizadoEm, env.clock.now)
        XCTAssertEqual(try env.library.activeItems().count, 1)
    }

    /// R2: texto só com espaços não é salvo.
    func testSaveRejectsEmptyText() throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Vazio", origem: .link, texto: " \n\t ")
        XCTAssertThrowsError(try env.library.save(item)) { XCTAssertEqual($0 as? LibraryError, .textoVazio) }
        XCTAssertEqual(try env.library.activeItems().count, 0)
    }

    /// R2: acima de 200.000 caracteres é recusado (E5); exatamente 200.000 passa.
    func testSaveRejectsTextAboveLimit() throws {
        let env = try DataTestEnvironment()
        let limit = ItemBiblioteca(titulo: "No limite", origem: .documento, texto: String(repeating: "a", count: 200_000))
        XCTAssertNoThrow(try env.library.save(limit))
        let big = ItemBiblioteca(titulo: "Grande", origem: .documento, texto: String(repeating: "a", count: 200_001))
        XCTAssertThrowsError(try env.library.save(big)) { XCTAssertEqual($0 as? LibraryError, .textoGrandeDemais) }
    }

    /// Critério 8.1: apagar item com geração remove os arquivos do disco e,
    /// em cascata, a geração e os trechos.
    func testDeleteItemWithGenerationRemovesFilesAndChunks() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        let store = env.generations
        let generationID = try await store.createGeneration(
            itemID: item.id, request: iphoneRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 2)
        )
        let chunks = try env.context.fetch(FetchDescriptor<Trecho>()).sorted { $0.ordem < $1.ordem }
        var urls: [URL] = []
        for chunk in chunks {
            let path = AudioStorage.relativePath(generationID: generationID, order: chunk.ordem, format: .m4a)
            urls.append(try env.writeFakeAudio(path))
            try await store.markChunkReady(
                trechoID: chunk.id, arquivoAudio: path, formato: .m4a, duracaoSegundos: 3, cost: .free
            )
        }
        XCTAssertTrue(urls.allSatisfy { FileManager.default.fileExists(atPath: $0.path) })

        let fresh = ModelContext(env.container)
        let repository = LibraryRepository(context: fresh, audio: env.audio, clock: env.clock)
        let stored = try XCTUnwrap(try repository.activeItems().first)
        try repository.delete(stored)

        XCTAssertTrue(urls.allSatisfy { !FileManager.default.fileExists(atPath: $0.path) })
        let check = ModelContext(env.container)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<ItemBiblioteca>()), 0)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<GeracaoAudio>()), 0)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<Trecho>()), 0)
    }

    /// Critério 8.1: apagar o item mantém a `SessaoEscuta`, com `item = nil`.
    func testDeleteItemKeepsListeningSessionWithNilItem() throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "O Alienista", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        let session = SessaoEscuta(item: item, dia: env.clock.now)
        session.segundosOuvidos = 42
        env.context.insert(session)
        try env.context.save()

        try env.library.delete(item)

        let sessions = try ModelContext(env.container).fetch(FetchDescriptor<SessaoEscuta>())
        XCTAssertEqual(sessions.count, 1)
        XCTAssertNil(sessions.first?.item)
        XCTAssertEqual(sessions.first?.segundosOuvidos, 42)
    }
}
