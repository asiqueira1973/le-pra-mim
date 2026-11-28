import SwiftData
import XCTest
@testable import LePraMim

/// Problemas achados ao escrever a DOCUMENTACAO-TECNICA.md (épico 8.11).
@MainActor
final class DocFindingsTests: XCTestCase {
    /// R9: a T5 mostra o saldo da ElevenLabs ("≈ N créditos · saldo M") a
    /// partir do catálogo salvo nos Ajustes.
    func testReviewShowsElevenLabsBalance() throws {
        let folder = try ImportFixtures.temporaryFolder()
        let catalog = ProviderCatalog(folder: folder)
        let snapshot = CatalogSnapshot(models: [], voices: [], credits: ElevenLabsCredits(used: 58_800, limit: 100_000),
                                       savedAt: Date())
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        try encoder.encode(snapshot).write(to: folder.appending(path: "elevenlabs.json"))
        let model = ReviewModel(document: DemoContent.domCasmurro, catalog: catalog)
        model.voice = VoiceSelection(provedor: .elevenlabs, modelo: "eleven_multilingual_v2", vozId: "v", vozNome: "Bento")
        XCTAssertTrue(model.costText.hasSuffix(" · saldo 41.200"), model.costText)
    }

    /// T8: "Importado em" é a data de entrada do item, e o player monta os
    /// detalhes com a origem e o idioma reais.
    func testPlayerSnapshotCarriesImportDetails() async throws {
        let env = try DataTestEnvironment()
        let created = Date(timeIntervalSince1970: 1_700_000_000)
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .compartilhamento, texto: DataTestEnvironment.sampleText,
                                  urlOrigem: "https://exemplo.com.br/x", dominio: "exemplo.com.br", idioma: "en", agora: created)
        try env.library.save(item)
        let snapshot = try await XCTUnwrap(try env.generations.playerSnapshot(itemID: item.id))
        XCTAssertEqual(snapshot.createdAt, created)
        let document = PlayerView.document(from: snapshot)
        XCTAssertEqual(document.origem, .compartilhamento)
        XCTAssertEqual(document.idioma, "en")
    }
}
