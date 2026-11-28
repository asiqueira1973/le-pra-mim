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
        let fetched = try await env.generations.playerSnapshot(itemID: item.id)
        let snapshot = try XCTUnwrap(fetched)
        XCTAssertEqual(snapshot.createdAt, created)
        let document = PlayerView.document(from: snapshot)
        XCTAssertEqual(document.origem, .compartilhamento)
        XCTAssertEqual(document.idioma, "en")
    }
}

/// Os outros dois achados da documentação (testes acrescentados depois da
/// correção e conferidos contra o código antigo — ver plans/11-publicacao.md).
@MainActor
final class DocFindingsFollowUpTests: XCTestCase {
    /// Falha do Compartilhar (E2/E5) vira aviso único na Biblioteca.
    func testShareFailureIsReportedOnce() {
        let services = AppServices(inMemory: true)
        XCTAssertNil(services.inboxFailureMessage)
        services.recordInboxResult(InboxResult(created: [], failed: [.textoGrandeDemais], deferred: 0))
        XCTAssertEqual(services.inboxFailureMessage,
                       "Este texto passa de 200 mil caracteres. Divida o documento e importe as partes.")
        services.acknowledgeInboxFailures()
        XCTAssertNil(services.inboxFailureMessage)
    }

    /// R8: o timeout da voz do iPhone é instabilidade, que a política repete.
    func testIphoneTimeoutIsRetryable() async throws {
        var provider = IphoneSpeechProvider()
        provider.timeout = .milliseconds(1)
        let target = FileManager.default.temporaryDirectory.appending(path: "timeout-\(UUID().uuidString)")
        do {
            _ = try await provider.synthesize(String(repeating: DemoContent.domCasmurro.texto, count: 2), context: SynthesisContext(
                voiceID: VoiceSelection.iphoneDefault().vozId, model: nil, language: nil,
                previousText: nil, nextText: nil, outputURLWithoutExtension: target
            ))
            XCTFail("Deveria estourar o tempo")
        } catch {
            XCTAssertEqual(error as? ProviderError, .instavel)
            XCTAssertTrue(RetryPolicy.isRetryable(error))
        }
    }
}
