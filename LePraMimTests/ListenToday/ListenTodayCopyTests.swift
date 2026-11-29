import XCTest
@testable import LePraMim

/// Testes do resumo do cartão "Ouvir hoje" (OH2).
final class ListenTodayCopyTests: XCTestCase {
    /// Linha mínima com a duração dada.
    private func row(seconds: Double, real: Bool) -> LibraryRow {
        LibraryRow(id: UUID(), title: "T", source: nil, urlOrigem: nil, cover: nil, documentType: nil,
                   durationText: "", listenProgress: 0, state: .naoOuvido, generationStatus: real ? .concluida : nil,
                   readyChunks: 0, totalChunks: 0, provedor: nil, isNew: false,
                   durationSeconds: seconds, hasRealDuration: real)
    }

    /// Soma as durações; "cerca de" quando falta áudio; singular com 1 item.
    func testSummary() {
        XCTAssertEqual(ListenTodayCopy.summary([row(seconds: 600, real: true), row(seconds: 1_920, real: true)]),
                       "2 itens · 42 min")
        XCTAssertEqual(ListenTodayCopy.summary([row(seconds: 150, real: false)]), "1 item · cerca de 3 min")
    }
}
