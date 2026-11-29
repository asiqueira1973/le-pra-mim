import Foundation

/// Uma página da apresentação (T1, épico 8.15).
struct OnboardingPage: Equatable, Identifiable {
    let id: Int
    /// Ícone do sistema; nulo na página 1, que usa a onda animada.
    let symbol: String?
    let title: String
    let text: String
}

/// Páginas e navegação da apresentação do primeiro uso (copy O1–O6, seção 15).
enum OnboardingContent {
    static let skip = "Pular"
    static let next = "Continuar"
    static let start = "Começar"
    static let replay = "Ver apresentação"

    /// As 5 páginas, na ordem aprovada em 28/11/2026.
    static let pages: [OnboardingPage] = [
        OnboardingPage(id: 0, symbol: nil, title: "Lê pra Mim",
                       text: "Transforme artigos e documentos em áudio, para ouvir quando não dá para ler."),
        OnboardingPage(id: 1, symbol: "doc.text.magnifyingglass", title: "Traga qualquer texto",
                       text: "Cole um link, escolha um PDF, Word ou arquivo de texto, ou compartilhe direto do Safari, Substack, "
                           + "Medium, X e LinkedIn. Dá até para importar uma lista de links de uma vez."),
        OnboardingPage(id: 2, symbol: "waveform", title: "Traga sua própria voz de IA",
                       text: "Comece de graça com a voz do iPhone. Para vozes mais naturais, conecte sua chave da "
                           + "OpenAI, do Google Gemini ou da ElevenLabs e pague direto ao provedor só o que usar. "
                           + "Não gostou? Gere de novo com outra voz."),
        OnboardingPage(id: 3, symbol: "list.bullet", title: "Ouvir hoje",
                       text: "Monte a lista do dia e ouça tudo em sequência, no trânsito ou no transporte público, "
                           + "sem mexer no celular."),
        OnboardingPage(id: 4, symbol: "text.line.first.and.arrowtriangle.forward", title: "Ouça do seu jeito",
                       text: "Acompanhe o texto destacado enquanto ouve, mude a velocidade, exporte o áudio e "
                           + "compartilhe o link do artigo.")
    ]

    /// Segunda frase da página 1 (O1).
    static let privacyLine = "Seus textos ficam no seu iPhone."

    /// É a última página.
    static func isLast(_ index: Int) -> Bool { index >= pages.count - 1 }

    /// Título do botão principal: "Continuar" até a última, "Começar" nela.
    static func buttonTitle(at index: Int) -> String { isLast(index) ? start : next }

    /// Próxima página, ou nulo na última (o botão encerra a apresentação).
    static func nextIndex(after index: Int) -> Int? { isLast(index) ? nil : index + 1 }
}
