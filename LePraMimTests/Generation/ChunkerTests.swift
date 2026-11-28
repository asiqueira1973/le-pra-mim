import XCTest
@testable import LePraMim

/// Testes da regra R5 (fatiamento).
final class ChunkerTests: XCTestCase {
    /// Confere as invariantes da R5 sobre qualquer resultado: nenhum trecho
    /// passa do limite, cada trecho é exatamente o texto nos seus offsets, os
    /// trechos estão em ordem sem sobreposição, nenhum corta palavra e todo
    /// caractere não branco do texto está em algum trecho.
    private func assertInvariants(_ text: String, limit: Int, file: StaticString = #filePath, line: UInt = #line) -> [ChunkDraft] {
        let chunks = Chunker.chunk(text, limit: limit)
        let characters = Array(text)
        var previousEnd = 0
        var covered = 0
        for chunk in chunks {
            XCTAssertLessThanOrEqual(chunk.texto.count, limit, "trecho acima do limite", file: file, line: line)
            XCTAssertEqual(String(characters[chunk.inicioCaractere..<chunk.fimCaractere]), chunk.texto, file: file, line: line)
            XCTAssertGreaterThanOrEqual(chunk.inicioCaractere, previousEnd, "sobreposição", file: file, line: line)
            XCTAssertTrue(characters[previousEnd..<chunk.inicioCaractere].allSatisfy(\.isWhitespace),
                          "texto perdido entre trechos", file: file, line: line)
            if chunk.fimCaractere < characters.count {
                let cutsWord = characters[chunk.fimCaractere - 1].isLetter && characters[chunk.fimCaractere].isLetter
                XCTAssertFalse(cutsWord, "palavra cortada", file: file, line: line)
            }
            previousEnd = chunk.fimCaractere
            covered += chunk.texto.filter { !$0.isWhitespace }.count
        }
        XCTAssertTrue(characters[previousEnd...].allSatisfy(\.isWhitespace), "texto perdido no fim", file: file, line: line)
        XCTAssertEqual(covered, text.filter { !$0.isWhitespace }.count, file: file, line: line)
        return chunks
    }

    /// Limites por provedor (R5).
    func testProviderLimits() {
        XCTAssertEqual(Provedor.vozIphone.chunkLimit, 2_000)
        XCTAssertEqual(Provedor.openai.chunkLimit, 1_500)
        XCTAssertEqual(Provedor.gemini.chunkLimit, 1_500)
        XCTAssertEqual(Provedor.elevenlabs.chunkLimit, 2_500)
    }

    /// Parágrafos inteiros são juntados até o limite.
    func testJoinsWholeParagraphsUpToLimit() {
        let paragraph = String(repeating: "palavra ", count: 10).trimmingCharacters(in: .whitespaces) + "."
        let text = Array(repeating: paragraph, count: 5).joined(separator: "\n\n")
        let chunks = assertInvariants(text, limit: paragraph.count * 2 + 2)
        XCTAssertEqual(chunks.count, 3)
        XCTAssertEqual(chunks[0].texto, paragraph + "\n\n" + paragraph)
    }

    /// Parágrafo maior que o limite é dividido em frases, sem cortar frase que cabe.
    func testLongParagraphSplitsBySentences() {
        let sentences = ImportFixtures.paragraphs
        let text = sentences.joined(separator: " ")
        let limit = sentences.map(\.count).max()! + 5
        let chunks = assertInvariants(text, limit: limit)
        for sentence in sentences {
            XCTAssertTrue(chunks.contains { $0.texto.contains(sentence) }, "frase cortada sem precisar: \(sentence)")
        }
    }

    /// Frase maior que o limite é cortada no último `,`/`;`/`:` antes do limite.
    func testLongSentenceSplitsAtPunctuation() {
        let text = "Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos"
        let chunks = assertInvariants(text, limit: 45)
        XCTAssertEqual(chunks.first?.texto, "Cumprimentou-me, sentou-se ao pé de mim,")
    }

    /// Sem pontuação, corta no último espaço.
    func testLongSentenceWithoutPunctuationSplitsAtSpace() {
        let text = String(repeating: "longa ", count: 40)
        _ = assertInvariants(text, limit: 23)
    }

    /// Artigo real de demonstração com os limites de cada provedor.
    func testDemoArticleWithEveryProviderLimit() {
        let text = String(repeating: DemoContent.domCasmurro.texto + "\n\n", count: 6)
        for provedor in Provedor.allCases {
            let chunks = assertInvariants(text, limit: provedor.chunkLimit)
            XCTAssertGreaterThan(chunks.count, 1)
        }
    }

    /// Texto vazio não gera trecho.
    func testEmptyText() {
        XCTAssertTrue(Chunker.chunk("  \n\n ", limit: 100).isEmpty)
    }
}
