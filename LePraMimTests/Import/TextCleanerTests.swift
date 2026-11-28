import XCTest
@testable import LePraMim

/// Testes da regra R3 (limpeza do texto antes da voz).
final class TextCleanerTests: XCTestCase {
    /// R3: URLs soltas e marcas de nota (`[1]`, `¹`) somem; espaços se normalizam.
    func testRemovesURLsAndFootnoteMarks() {
        let text = TextCleaner.clean(blocks: [
            TextBlock("Veja   https://exemplo.com/x e www.exemplo.com.br agora[1]. Fim¹ do\ttrecho.")
        ])
        XCTAssertEqual(text, "Veja e agora. Fim do trecho.")
    }

    /// R3: linhas só com símbolos saem; quebras simples viram espaço.
    func testDropsSymbolOnlyLinesAndJoinsLines() {
        let text = TextCleaner.clean(plainText: "Primeira linha\ncontinua aqui.\n* * *\n\n---\n\nSegundo parágrafo.")
        XCTAssertEqual(text, "Primeira linha continua aqui.\n\nSegundo parágrafo.")
    }

    /// R3: título vira parágrafo próprio terminado em ponto; título que já
    /// termina em pontuação fica como está.
    func testHeadingsEndWithPeriod() {
        let text = TextCleaner.clean(blocks: [
            TextBlock("Capítulo primeiro", isHeading: true),
            TextBlock("Texto do capítulo."),
            TextBlock("Quem conta?", isHeading: true)
        ])
        XCTAssertEqual(text, "Capítulo primeiro.\n\nTexto do capítulo.\n\nQuem conta?")
    }

    /// R3: cabeçalho e rodapé idênticos em ≥ 50% das páginas são removidos.
    func testRemovesRepeatedPageHeaderAndFooter() {
        let pages = (1...4).map { "Dom Casmurro\nTexto da página \($0).\nEdição de teste" }
        let cleaned = TextCleaner.removeRepeatedPageLines(pages)
        XCTAssertEqual(cleaned, (1...4).map { "Texto da página \($0)." })
    }

    /// Linha repetida em menos da metade das páginas fica.
    func testKeepsLinesRepeatedInFewPages() {
        let pages = ["Aviso\nA", "B", "C", "D"]
        XCTAssertEqual(TextCleaner.removeRepeatedPageLines(pages), pages)
    }

    /// R3: sobrescrito que faz parte do texto (unidade, potência) fica; só a
    /// marca de nota depois de palavra ou pontuação sai.
    func testKeepsSuperscriptUnits() {
        let text = TextCleaner.clean(blocks: [TextBlock("Um terreno de 100 m² e 2 km², volume de 10³. Fim do texto¹.")])
        XCTAssertEqual(text, "Um terreno de 100 m² e 2 km², volume de 10³. Fim do texto.")
    }
}
