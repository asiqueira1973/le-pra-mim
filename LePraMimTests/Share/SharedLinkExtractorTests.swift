import XCTest
@testable import LePraMim

/// Testes da R23 (link no Compartilhar). Os textos são escritos para o teste,
/// imitando o formato que cada app manda.
final class SharedLinkExtractorTests: XCTestCase {
    /// X: título, link curto do artigo.
    func testXArticleText() {
        let text = "O que aprendi construindo apps com IA https://x.com/usuario/status/1234567890123"
        XCTAssertEqual(SharedLinkExtractor.firstWebURL(in: text)?.absoluteString, "https://x.com/usuario/status/1234567890123")
    }

    /// LinkedIn: texto de convite e link do artigo.
    func testLinkedInText() {
        let text = "Confira este artigo no LinkedIn: https://www.linkedin.com/pulse/titulo-do-artigo-autor-abc123/."
        XCTAssertEqual(SharedLinkExtractor.firstWebURL(in: text)?.absoluteString,
                       "https://www.linkedin.com/pulse/titulo-do-artigo-autor-abc123/")
    }

    /// Medium e Substack: o link sozinho ou com parâmetros de rastreamento.
    func testMediumAndSubstackLinks() {
        XCTAssertEqual(SharedLinkExtractor.firstWebURL(in: "https://medium.com/@autor/um-artigo-1a2b3c4d")?.host(),
                       "medium.com")
        let substack = "Leia: https://autor.substack.com/p/um-post?r=abc&utm_medium=ios"
        let url = SharedLinkExtractor.firstWebURL(in: substack)
        XCTAssertEqual(url?.host(), "autor.substack.com")
        XCTAssertEqual(url.map(URLCleaner.clean)?.absoluteString, "https://autor.substack.com/p/um-post")
    }

    /// Vários links: vale o primeiro; e-mail e outros esquemas são ignorados.
    func testFirstWebLinkWins() {
        let text = "Escreva para contato@exemplo.com ou veja ftp://arquivos.exemplo.com e depois "
            + "https://um.exemplo.com/a e https://dois.exemplo.com/b"
        XCTAssertEqual(SharedLinkExtractor.firstWebURL(in: text)?.absoluteString, "https://um.exemplo.com/a")
    }

    /// Texto sem link: nulo (a extensão mostra SH2).
    func testTextWithoutLink() {
        XCTAssertNil(SharedLinkExtractor.firstWebURL(in: "Uma nota qualquer sem endereço."))
    }

    /// Pontuação grudada no fim sai.
    func testTrailingPunctuation() {
        XCTAssertEqual(SharedLinkExtractor.firstWebURL(in: "(veja https://exemplo.com/artigo)")?.absoluteString,
                       "https://exemplo.com/artigo")
    }

    /// Cada app entrega o link de um jeito: URL, texto ou dados — todos valem;
    /// arquivo local não.
    func testSharedItemShapes() {
        let link = "https://exemplo.com/artigo"
        XCTAssertEqual(SharedLinkExtractor.webURL(fromSharedItem: URL(string: link) as Any)?.absoluteString, link)
        XCTAssertEqual(SharedLinkExtractor.webURL(fromSharedItem: "Veja \(link)")?.absoluteString, link)
        XCTAssertEqual(SharedLinkExtractor.webURL(fromSharedItem: NSString(string: link))?.absoluteString, link)
        XCTAssertEqual(SharedLinkExtractor.webURL(fromSharedItem: Data(link.utf8))?.absoluteString, link)
        XCTAssertNil(SharedLinkExtractor.webURL(fromSharedItem: URL(fileURLWithPath: "/tmp/a.txt")))
        XCTAssertNil(SharedLinkExtractor.webURL(fromSharedItem: 42))
    }

    /// Achado do verificador: parêntese que faz parte do endereço fica.
    func testBalancedParenthesisIsKept() {
        XCTAssertEqual(SharedLinkExtractor.firstWebURL(in: "veja https://pt.wikipedia.org/wiki/Foo_(bar) hoje")?.absoluteString,
                       "https://pt.wikipedia.org/wiki/Foo_(bar)")
    }

    /// Achado do verificador: link entregue como `URL` segue a mesma regra do
    /// texto (pontuação final sai; precisa de host).
    func testURLObjectFollowsSameRule() {
        XCTAssertEqual(SharedLinkExtractor.webURL(fromSharedItem: URL(string: "https://exemplo.com/artigo.") as Any)?.absoluteString,
                       "https://exemplo.com/artigo")
        XCTAssertNil(SharedLinkExtractor.webURL(fromSharedItem: URL(string: "https:///sem-host") as Any))
    }
}
