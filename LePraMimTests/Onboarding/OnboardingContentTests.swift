import XCTest
@testable import LePraMim

/// Testes da apresentação do primeiro uso (épico 8.15, copy O1–O6).
final class OnboardingContentTests: XCTestCase {
    /// 5 páginas na ordem aprovada.
    func testFivePagesInOrder() {
        XCTAssertEqual(OnboardingContent.pages.map(\.title), [
            "Lê pra Mim", "Traga qualquer texto", "Traga sua própria voz de IA", "Ouvir hoje", "Ouça do seu jeito"
        ])
        XCTAssertNil(OnboardingContent.pages[0].symbol, "a página 1 usa a onda animada")
        XCTAssertTrue(OnboardingContent.pages[2].text.hasPrefix("Comece de graça com a voz do iPhone."))
    }

    /// "Continuar" até a 4ª página; "Começar" na última, que encerra.
    func testButtonAndNavigation() {
        XCTAssertEqual(OnboardingContent.buttonTitle(at: 0), "Continuar")
        XCTAssertEqual(OnboardingContent.buttonTitle(at: 3), "Continuar")
        XCTAssertEqual(OnboardingContent.buttonTitle(at: 4), "Começar")
        XCTAssertEqual(OnboardingContent.nextIndex(after: 0), 1)
        XCTAssertNil(OnboardingContent.nextIndex(after: 4))
    }
}
