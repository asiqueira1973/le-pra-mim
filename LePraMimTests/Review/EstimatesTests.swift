import XCTest
@testable import LePraMim

/// Testes de R6 (duração), R9 (custo) e R10 (gasto por trecho).
final class EstimatesTests: XCTestCase {
    private let novembro2026 = Date(timeIntervalSince1970: 1_795_000_000) // 2026-11-18
    private let fevereiro2027 = Date(timeIntervalSince1970: 1_801_000_000) // 2027-01-26

    /// R6: caracteres / 900 arredondado para cima; abaixo de 1 min mostra 1.
    func testDurationRule() {
        XCTAssertEqual(Estimates.minutos(caracteres: 0), 1)
        XCTAssertEqual(Estimates.minutos(caracteres: 899), 1)
        XCTAssertEqual(Estimates.minutos(caracteres: 900), 1)
        XCTAssertEqual(Estimates.minutos(caracteres: 901), 2)
        XCTAssertEqual(Estimates.minutos(caracteres: 2_700), 3)
        XCTAssertEqual(Estimates.duracaoTexto(caracteres: 25_000), "28 min")
    }

    /// R9: voz do iPhone é "Grátis".
    func testIphoneVoiceIsFree() {
        let cost = Estimates.custo(caracteres: 50_000, provedor: .vozIphone, modelo: nil)
        XCTAssertTrue(cost.isFree)
        XCTAssertEqual(Estimates.custoTexto(cost), "Grátis")
    }

    /// R9: Gemini = minutos × preço por minuto, em faixa ×0,8 a ×1,3.
    func testGeminiRangeUsesMinutesTimesPrice() throws {
        let cost = Estimates.custo(caracteres: 2_700, provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", em: novembro2026)
        let perMinute = try XCTUnwrap(cost.precoPorMinuto)
        XCTAssertEqual(perMinute, 1_500 * 6 / 1_000_000 + 225 * 0.5 / 1_000_000, accuracy: 1e-9)
        XCTAssertEqual(try XCTUnwrap(cost.usdMin), 3 * perMinute * 0.8, accuracy: 1e-9)
        XCTAssertEqual(try XCTUnwrap(cost.usdMax), 3 * perMinute * 1.3, accuracy: 1e-9)
        XCTAssertEqual(Estimates.custoTexto(cost), "~US$ 0,02–0,04")
    }

    /// O preço do Gemini muda com a vigência (01/01/2027) e a nota CU2 cita o mês.
    func testPriceChangesWithValidityPeriod() throws {
        let before = Estimates.custo(caracteres: 9_000, provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", em: novembro2026)
        let after = Estimates.custo(caracteres: 9_000, provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", em: fevereiro2027)
        XCTAssertGreaterThan(try XCTUnwrap(after.usdMin), try XCTUnwrap(before.usdMin) * 1.9)
        XCTAssertEqual(Estimates.mesAno(try XCTUnwrap(before.referencia)), "novembro/2026")
        XCTAssertEqual(Estimates.mesAno(try XCTUnwrap(after.referencia)), "janeiro/2027")
    }

    /// Flash-Lite custa menos que Flash; modelo fora da tabela usa o maior preço.
    func testModelLookup() throws {
        let lite = Estimates.custo(caracteres: 9_000, provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", em: novembro2026)
        let flash = Estimates.custo(caracteres: 9_000, provedor: .gemini, modelo: "gemini-3.8-flash-tts", em: novembro2026)
        let unknown = Estimates.custo(caracteres: 9_000, provedor: .gemini, modelo: "gemini-9-pro-tts", em: novembro2026)
        XCTAssertLessThan(try XCTUnwrap(lite.usdMax), try XCTUnwrap(flash.usdMax))
        let highest = TabelaPrecos.gemini.filter { $0.vigenteDesde <= novembro2026 }.map(\.usdPorMinuto).max()
        XCTAssertEqual(unknown.precoPorMinuto, highest)
    }

    /// R9: ElevenLabs em créditos (1,0 por caractere; 0,5 em Flash/Turbo), com saldo.
    func testElevenLabsCredits() {
        let multilingual = Estimates.custo(caracteres: 2_700, provedor: .elevenlabs, modelo: "eleven_multilingual_v2")
        let flash = Estimates.custo(caracteres: 2_700, provedor: .elevenlabs, modelo: "eleven_flash_v2_5")
        XCTAssertEqual(multilingual.creditos, 2_700)
        XCTAssertEqual(flash.creditos, 1_350)
        XCTAssertEqual(Estimates.custoTexto(multilingual, saldoCreditos: 41_200), "≈ 2.700 créditos · saldo 41.200")
    }

    /// Exemplo do fluxo 9.2: PDF de 25.000 caracteres ≈ 28 min.
    func testFlowExample() {
        XCTAssertEqual(Estimates.minutos(caracteres: 25_000), 28)
    }

    /// R10: gasto do trecho no ponto médio da faixa; voz do iPhone sem gasto.
    func testChunkSpend() throws {
        let perMinute = try XCTUnwrap(TabelaPrecos.preco(provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", em: novembro2026))
        let spend = Estimates.gastoDoTrecho(caracteres: 900, provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", em: novembro2026)
        XCTAssertEqual(try XCTUnwrap(spend.usd), perMinute.usdPorMinuto * 1.05, accuracy: 1e-9)
        XCTAssertEqual(Estimates.gastoDoTrecho(caracteres: 900, provedor: .vozIphone, modelo: nil).usd, nil)
    }
}
