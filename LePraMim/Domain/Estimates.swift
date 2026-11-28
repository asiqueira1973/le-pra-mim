import Foundation

/// Custo estimado de uma geração (R9), já pronto para exibir.
struct CostEstimate: Sendable, Equatable {
    /// Faixa em US$ (OpenAI, Gemini); nula para voz do iPhone e ElevenLabs.
    let usdMin: Double?
    let usdMax: Double?
    /// Créditos estimados (só ElevenLabs).
    let creditos: Int?
    /// Preço por minuto usado e a data de referência (detalhe T9).
    let precoPorMinuto: Double?
    let referencia: Date?

    /// Voz do iPhone: grátis (CU1).
    static let gratis = CostEstimate(usdMin: nil, usdMax: nil, creditos: nil, precoPorMinuto: nil, referencia: nil)

    /// Diz se a estimativa é "Grátis".
    var isFree: Bool { usdMin == nil && creditos == nil }

    /// Ponto médio em US$, base do `RegistroGasto` (R10).
    var usdMedio: Double? {
        guard let usdMin, let usdMax else { return nil }
        return (usdMin + usdMax) / 2
    }
}

/// Estimativas de duração (R6) e custo (R9) — `Domain/Estimates`.
enum Estimates {
    /// Velocidade de referência: 900 caracteres por minuto a 1× (A6, R6).
    static let caracteresPorMinuto = 900.0
    /// Faixa exibida em volta do valor calculado (R9).
    static let fatorMinimo = 0.8
    static let fatorMaximo = 1.3

    /// Duração estimada em minutos inteiros: `caracteres / 900`, arredondada
    /// para cima; abaixo de 1 min mostra 1 (R6).
    static func minutos(caracteres: Int) -> Int {
        max(1, Int((Double(caracteres) / caracteresPorMinuto).rounded(.up)))
    }

    /// Duração estimada em segundos (base da barra do player até a geração
    /// concluir, critério 8.8). Sem arredondamento.
    static func segundos(caracteres: Int) -> Double {
        Double(caracteres) / caracteresPorMinuto * 60
    }

    /// Texto da duração: "3 min" (R6).
    static func duracaoTexto(caracteres: Int) -> String {
        "\(minutos(caracteres: caracteres)) min"
    }

    /// Custo estimado (R9).
    /// - Voz do iPhone: grátis.
    /// - OpenAI e Gemini: minutos (R6) × preço por minuto da `TabelaPrecos`,
    ///   em faixa ×0,8 a ×1,3.
    /// - ElevenLabs: créditos = caracteres × multiplicador do modelo.
    static func custo(caracteres: Int, provedor: Provedor, modelo: String?, em data: Date = Date()) -> CostEstimate {
        switch provedor {
        case .vozIphone:
            return .gratis
        case .elevenlabs:
            let creditos = Int((Double(caracteres) * TabelaPrecos.multiplicadorCreditos(modelo: modelo)).rounded())
            return CostEstimate(usdMin: nil, usdMax: nil, creditos: creditos, precoPorMinuto: nil, referencia: nil)
        case .openai, .gemini:
            guard let preco = TabelaPrecos.preco(provedor: provedor, modelo: modelo, em: data) else { return .gratis }
            let base = Double(minutos(caracteres: caracteres)) * preco.usdPorMinuto
            return CostEstimate(
                usdMin: base * fatorMinimo, usdMax: base * fatorMaximo, creditos: nil,
                precoPorMinuto: preco.usdPorMinuto,
                // Data da nota CU2: quando a tabela foi conferida, ou o início
                // da vigência, se for mais recente.
                referencia: max(preco.vigenteDesde, TabelaPrecos.consultadaEm)
            )
        }
    }

    /// Gasto de um trecho para o `RegistroGasto`: mesma fórmula da R9 no ponto
    /// médio, sobre os caracteres do trecho (R10). Aqui sem arredondar os
    /// minutos, para a soma dos trechos não inflar o total.
    static func gastoDoTrecho(caracteres: Int, provedor: Provedor, modelo: String?, em data: Date = Date()) -> ChunkCost {
        switch provedor {
        case .vozIphone:
            return .free
        case .elevenlabs:
            let creditos = Int((Double(caracteres) * TabelaPrecos.multiplicadorCreditos(modelo: modelo)).rounded())
            return ChunkCost(usd: nil, creditos: creditos)
        case .openai, .gemini:
            guard let preco = TabelaPrecos.preco(provedor: provedor, modelo: modelo, em: data) else { return .free }
            let minutos = Double(caracteres) / caracteresPorMinuto
            return ChunkCost(usd: minutos * preco.usdPorMinuto * (fatorMinimo + fatorMaximo) / 2, creditos: nil)
        }
    }

    /// Texto do custo para a linha "Custo estimado" (T5) e o aviso A-CUSTO:
    /// "Grátis" (CU1), "~US$ 0,03–0,05" ou "≈ 2.700 créditos", com o saldo da
    /// ElevenLabs quando conhecido ("≈ 2.700 créditos · saldo 41.200").
    static func custoTexto(_ estimate: CostEstimate, saldoCreditos: Int? = nil) -> String {
        if let creditos = estimate.creditos {
            let base = "≈ \(inteiro(creditos)) créditos"
            return saldoCreditos.map { base + " · saldo \(inteiro($0))" } ?? base
        }
        return faixaTexto(estimate) ?? "Grátis"
    }

    /// Só a faixa em dólar ("~US$ 0,03–0,05"), ou nula se não houver.
    /// O mínimo arredonda para o centavo mais próximo (nunca abaixo de 0,01) e
    /// o máximo para cima; faixa de um valor só mostra um número.
    static func faixaTexto(_ estimate: CostEstimate) -> String? {
        guard let usdMin = estimate.usdMin, let usdMax = estimate.usdMax else { return nil }
        let low = max(0.01, (usdMin * 100).rounded() / 100)
        let high = max(low, (usdMax * 100).rounded(.up) / 100)
        return low == high ? "~US$ \(centavos(low))" : "~US$ \(centavos(low))–\(centavos(high))"
    }

    /// Mês e ano da tabela de preços para a nota CU2 ("novembro/2026").
    static func mesAno(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "pt_BR")
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.dateFormat = "LLLL/yyyy"
        return formatter.string(from: date)
    }

    /// Valor em dólar com 2 casas e vírgula (R9).
    static func centavos(_ value: Double) -> String {
        value.formatted(.number.precision(.fractionLength(2)).locale(Locale(identifier: "pt_BR")))
    }

    /// Inteiro com ponto de milhar ("41.200").
    static func inteiro(_ value: Int) -> String {
        value.formatted(.number.locale(Locale(identifier: "pt_BR")))
    }
}
