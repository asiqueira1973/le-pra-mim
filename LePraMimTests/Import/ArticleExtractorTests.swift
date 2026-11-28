import XCTest
@testable import LePraMim

/// Testes da extração de artigo (WKWebView + Readability.js), sem rede:
/// o HTML vem de `Fixtures/artigo.html`, escrito para o teste.
@MainActor
final class ArticleExtractorTests: XCTestCase {
    /// O artigo sai com título, autor e texto sem menu, rodapé nem botões de
    /// assinatura; a URL é limpa (R1) e o domínio fica sem rastreamento.
    func testExtractsArticleWithoutNavigationOrFooter() async throws {
        let html = try String(contentsOf: try ImportFixtures.url("artigo", "html"), encoding: .utf8)
        let url = try XCTUnwrap(URL(string: "https://revista.example/o-alienista?utm_source=newsletter&r=1"))
        let document = try await ArticleExtractor().extract(html: html, url: url)

        XCTAssertEqual(document.titulo, "O Alienista")
        XCTAssertEqual(document.origem, .compartilhamento)
        XCTAssertEqual(document.urlOrigem, "https://revista.example/o-alienista")
        XCTAssertEqual(document.dominio, "revista.example")
        XCTAssertEqual(document.idioma, "pt")
        XCTAssertTrue(document.texto.contains("Simão Bacamarte"))
        XCTAssertTrue(document.texto.contains("A ciência é o meu emprego único.\n\n"))
        for noise in ["Assine agora", "Inscrever-se", "newsletter", "Arquivo", "direitos reservados"] {
            XCTAssertFalse(document.texto.contains(noise), "Texto não deveria conter \(noise)")
        }
        XCTAssertFalse(document.isShortText)
    }

    /// E3: página com pouco texto marca o aviso de texto curto (< 300 caracteres).
    func testShortPageIsFlagged() async throws {
        let html = "<html><head><title>Assinantes</title></head><body><p>Faça login para continuar lendo.</p></body></html>"
        let document = try await ArticleExtractor().extract(html: html, url: try XCTUnwrap(URL(string: "https://revista.example/x")))
        XCTAssertTrue(document.isShortText)
    }

    /// Critério 8.2 (sem rede → E1): erros de rede do sistema viram E1; os
    /// demais, E2.
    func testNetworkErrorsMapToCopy() {
        XCTAssertEqual(ImportError.from(URLError(.notConnectedToInternet)), .semConexao)
        XCTAssertEqual(ImportError.from(URLError(.networkConnectionLost)), .semConexao)
        XCTAssertEqual(ImportError.from(URLError(.cannotFindHost)), .paginaNaoCarregou)
        XCTAssertEqual(ImportError.from(URLError(.timedOut)), .paginaNaoCarregou)
    }
}
