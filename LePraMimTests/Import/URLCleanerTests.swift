import XCTest
@testable import LePraMim

/// Testes da regra R1 (limpeza de URL) e da leitura do link colado.
final class URLCleanerTests: XCTestCase {
    /// R1: remove `utm_*`, `r`, `ref`, `fbclid`, `gclid`, `mc_cid`, `mc_eid` e mantém o resto.
    func testRemovesTrackingParametersAndKeepsOthers() throws {
        let url = try XCTUnwrap(URL(string:
            "https://exemplo.com/p/artigo?utm_source=x&utm_medium=y&r=abc&ref=home&fbclid=1&gclid=2&mc_cid=3&mc_eid=4&page=2"))
        XCTAssertEqual(URLCleaner.clean(url).absoluteString, "https://exemplo.com/p/artigo?page=2")
    }

    /// R1: sem parâmetro restante, a URL fica sem `?`.
    func testRemovesQuestionMarkWhenNothingIsLeft() throws {
        let address = "https://alexandresiqueira.substack.com/p/testes-com-geracao-de-video-por-api"
        let url = try XCTUnwrap(URL(string: address + "?r=5x&utm_campaign=post"))
        XCTAssertEqual(
            URLCleaner.clean(url).absoluteString,
            "https://alexandresiqueira.substack.com/p/testes-com-geracao-de-video-por-api"
        )
    }

    /// Link colado sem esquema ganha `https://`; texto que não é endereço é recusado.
    func testParsesPastedLinks() {
        XCTAssertEqual(URLCleaner.parse("  exemplo.com/artigo \n")?.absoluteString, "https://exemplo.com/artigo")
        XCTAssertNil(URLCleaner.parse("não é um link"))
        XCTAssertNil(URLCleaner.parse("ftp://exemplo.com/arquivo"))
        XCTAssertNil(URLCleaner.parse("localhost"))
    }

    /// Domínio exibido sem `www.`.
    func testDomainDropsWWW() throws {
        XCTAssertEqual(URLCleaner.domain(of: try XCTUnwrap(URL(string: "https://www.exemplo.com.br/x"))), "exemplo.com.br")
    }
}
