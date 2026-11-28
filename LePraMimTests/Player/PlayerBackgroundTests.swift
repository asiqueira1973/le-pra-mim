import SwiftUI
import XCTest
@testable import LePraMim

/// Testes do fundo do player (T10).
@MainActor
final class PlayerBackgroundTests: XCTestCase {
    /// Bug de 28/11/2026 (visto no aparelho com um artigo do Substack): capa
    /// larga esticada para preencher alargava a tela inteira e cortava título,
    /// transcrição e barras dos dois lados. O fundo nunca pode pedir mais
    /// largura do que a tela oferece.
    func testWideCoverDoesNotWidenLayout() throws {
        let cover = UIGraphicsImageRenderer(size: CGSize(width: 1_200, height: 300)).pngData { context in
            UIColor.systemBlue.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 1_200, height: 300))
        }
        let host = UIHostingController(rootView: PlayerBackground(cover: cover))
        let size = host.sizeThatFits(in: CGSize(width: 390, height: 844))
        XCTAssertLessThanOrEqual(size.width, 390, "largura pedida: \(size.width)")
    }
}
