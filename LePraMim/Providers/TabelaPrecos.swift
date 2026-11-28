import Foundation

/// Preço de referência de um modelo por minuto de áudio, numa vigência.
struct PrecoModelo: Sendable, Equatable {
    /// Trecho que identifica o modelo no ID (ex.: `flash-lite-tts`).
    let padraoModelo: String
    /// US$ por minuto de áudio a 1×.
    let usdPorMinuto: Double
    /// Início da vigência (meia-noite UTC).
    let vigenteDesde: Date
}

/// Tabela de preços de referência dos provedores pagos (R9, `Providers/TabelaPrecos`).
/// Atualizada a cada release (RK8, P3). Como atualizar: ver DOCUMENTACAO-TECNICA.md.
/// Fontes, consultadas em 27/11/2026: preços da Gemini API
/// (https://ai.google.dev/gemini-api/docs/pricing, que redireciona para
/// aistudio.google.com/docs/pricing; 25 tokens de áudio por segundo) e a
/// estimativa por minuto do gpt-4o-mini-tts nos documentos da OpenAI.
enum TabelaPrecos {
    /// Caracteres por token de texto usados para estimar a entrada (≈ 4 em pt-BR).
    static let caracteresPorToken = 4.0
    /// Tokens de áudio por minuto no Gemini (25 por segundo).
    static let tokensAudioGeminiPorMinuto = 1_500.0

    /// Custo por minuto do Gemini a partir dos preços por 1M de tokens de
    /// áudio e de texto (900 caracteres por minuto, R6).
    static func geminiPorMinuto(audioPorMilhao: Double, textoPorMilhao: Double) -> Double {
        let audio = tokensAudioGeminiPorMinuto * audioPorMilhao / 1_000_000
        let texto = (Estimates.caracteresPorMinuto / caracteresPorToken) * textoPorMilhao / 1_000_000
        return audio + texto
    }

    /// Quando a tabela foi conferida nas páginas oficiais (nota CU2).
    static let consultadaEm = date(2026, 11, 27)

    private static let inicio = date(2026, 1, 1)
    private static let janeiro2027 = date(2027, 1, 1)

    /// Preços do Gemini por modelo e vigência. O padrão mais específico vem
    /// primeiro (`flash-lite-tts` antes de `flash-tts`).
    static let gemini: [PrecoModelo] = [
        PrecoModelo(padraoModelo: "3.8-flash-lite-tts", usdPorMinuto: geminiPorMinuto(audioPorMilhao: 6, textoPorMilhao: 0.5),
                    vigenteDesde: inicio),
        PrecoModelo(padraoModelo: "3.8-flash-lite-tts", usdPorMinuto: geminiPorMinuto(audioPorMilhao: 12, textoPorMilhao: 1),
                    vigenteDesde: janeiro2027),
        PrecoModelo(padraoModelo: "3.8-flash-tts", usdPorMinuto: geminiPorMinuto(audioPorMilhao: 9, textoPorMilhao: 0.5),
                    vigenteDesde: inicio),
        PrecoModelo(padraoModelo: "3.8-flash-tts", usdPorMinuto: geminiPorMinuto(audioPorMilhao: 18, textoPorMilhao: 1),
                    vigenteDesde: janeiro2027),
        PrecoModelo(padraoModelo: "3.1-flash-tts", usdPorMinuto: geminiPorMinuto(audioPorMilhao: 20, textoPorMilhao: 1),
                    vigenteDesde: inicio),
        PrecoModelo(padraoModelo: "2.5-flash-preview-tts", usdPorMinuto: geminiPorMinuto(audioPorMilhao: 10, textoPorMilhao: 0.5),
                    vigenteDesde: inicio)
    ]

    /// Preços da OpenAI (estimativa publicada de US$ 0,015/min do gpt-4o-mini-tts).
    static let openai: [PrecoModelo] = [
        PrecoModelo(padraoModelo: "gpt-4o-mini-tts", usdPorMinuto: 0.015, vigenteDesde: inicio)
    ]

    /// Multiplicador de créditos da ElevenLabs por caractere (R9): 0,5 em
    /// modelos Flash/Turbo, 1,0 nos demais.
    static func multiplicadorCreditos(modelo: String?) -> Double {
        let id = (modelo ?? "").lowercased()
        return id.contains("flash") || id.contains("turbo") ? 0.5 : 1.0
    }

    /// Preço vigente por minuto para o provedor e o modelo na data informada.
    /// Modelo fora da tabela usa o maior preço vigente do provedor
    /// (estimativa conservadora: melhor errar para mais).
    /// - Returns: o preço e a data de referência, ou nulo para provedor sem
    ///   preço em US$ (voz do iPhone, ElevenLabs).
    static func preco(provedor: Provedor, modelo: String?, em data: Date) -> PrecoModelo? {
        let tabela: [PrecoModelo]
        switch provedor {
        case .gemini: tabela = gemini
        case .openai: tabela = openai
        case .vozIphone, .elevenlabs: return nil
        }
        let vigentes = vigentesPorPadrao(tabela, em: data)
        let id = (modelo ?? "").lowercased()
        if let exato = vigentes.first(where: { id.contains($0.padraoModelo) }) { return exato }
        return vigentes.max { $0.usdPorMinuto < $1.usdPorMinuto }
    }

    /// Para cada padrão de modelo, o preço com a vigência mais recente que já começou.
    private static func vigentesPorPadrao(_ tabela: [PrecoModelo], em data: Date) -> [PrecoModelo] {
        var ordem: [String] = []
        var escolhido: [String: PrecoModelo] = [:]
        for preco in tabela where preco.vigenteDesde <= data {
            if escolhido[preco.padraoModelo] == nil { ordem.append(preco.padraoModelo) }
            if (escolhido[preco.padraoModelo]?.vigenteDesde ?? .distantPast) <= preco.vigenteDesde {
                escolhido[preco.padraoModelo] = preco
            }
        }
        return ordem.compactMap { escolhido[$0] }
    }

    /// Data em UTC, meia-noite.
    private static func date(_ year: Int, _ month: Int, _ day: Int) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC") ?? .gmt
        return calendar.date(from: DateComponents(year: year, month: month, day: day)) ?? .distantPast
    }
}
