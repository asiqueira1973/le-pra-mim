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

    /// Copy completa das 5 páginas, literal (O1–O5, seção 15).
    func testFullCopy() {
        XCTAssertEqual(OnboardingContent.pages.map(\.text), [
            "Transforme artigos e documentos em áudio, para ouvir quando não dá para ler.",
            "Cole um link, escolha um PDF, Word ou arquivo de texto, ou compartilhe direto do Safari, Substack, Medium, X e "
                + "LinkedIn. Dá até para importar uma lista de links de uma vez.",
            "Comece de graça com a voz do iPhone. Para vozes mais naturais, conecte sua chave da OpenAI, do Google "
                + "Gemini ou da ElevenLabs e pague direto ao provedor só o que usar. Não gostou? Gere de novo com outra voz.",
            "Monte a lista do dia e ouça tudo em sequência, no trânsito ou no transporte público, sem mexer no celular.",
            "Acompanhe o texto destacado enquanto ouve, mude a velocidade, exporte o áudio e compartilhe o link do artigo."
        ])
        XCTAssertEqual(OnboardingContent.privacyLine, "Seus textos ficam no seu iPhone.")
    }
}
