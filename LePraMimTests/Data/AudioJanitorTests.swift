import SwiftData
import XCTest
@testable import LePraMim

/// Testes do `AudioJanitor.sweep()` (seção 7.5).
@MainActor
final class AudioJanitorTests: XCTestCase {
    /// Só o arquivo sem trecho correspondente é removido.
    func testSweepRemovesOnlyOrphans() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        let store = env.generations
        let generationID = try await store.createGeneration(
            itemID: item.id, request: iphoneRequest, chunks: drafts(DataTestEnvironment.sampleText, count: 1)
        )
        let chunk = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<Trecho>()).first)
        let keptPath = AudioStorage.relativePath(generationID: generationID, order: 0, format: .m4a)
        let kept = try env.writeFakeAudio(keptPath)
        try await store.markChunkReady(trechoID: chunk.id, arquivoAudio: keptPath, formato: .m4a, duracaoSegundos: 1, cost: .free)
        let orphan = try env.writeFakeAudio("\(UUID().uuidString)/0.m4a")

        let removed = try AudioJanitor(context: ModelContext(env.container), audio: env.audio).sweep()

        XCTAssertEqual(removed, 1)
        XCTAssertTrue(FileManager.default.fileExists(atPath: kept.path))
        XCTAssertFalse(FileManager.default.fileExists(atPath: orphan.path))
    }
}
