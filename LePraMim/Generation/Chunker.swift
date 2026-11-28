import Foundation
import NaturalLanguage

extension Provedor {
    /// Limite de caracteres por trecho (R5).
    var chunkLimit: Int {
        switch self {
        case .vozIphone: 2_000
        case .openai: 1_500
        case .gemini: 1_500
        case .elevenlabs: 2_500
        }
    }
}

/// Fatiamento do texto em trechos (regra R5, `Generation/Chunker`).
enum Chunker {
    /// Divide o texto em trechos de até `limit` caracteres:
    /// 1. junta parágrafos inteiros até o limite;
    /// 2. parágrafo maior que o limite é dividido em frases (`NLTokenizer(.sentence)`);
    /// 3. frase maior que o limite é dividida no último `,`/`;`/`:` antes do
    ///    limite e, na falta deles, no último espaço.
    /// Nenhum trecho corta palavra. Os offsets (`inicioCaractere`,
    /// `fimCaractere`) são em `Character`, no mesmo texto do item, e cada
    /// trecho é exatamente `texto[inicio..<fim]` sem espaços nas pontas.
    /// - Returns: os rascunhos de trecho em ordem.
    static func chunk(_ text: String, limit: Int) -> [ChunkDraft] {
        let characters = Array(text)
        var drafts: [ChunkDraft] = []
        var current: Range<Int>?

        /// Fecha o trecho em construção.
        func flush() {
            if let range = current, let draft = draft(characters, range) { drafts.append(draft) }
            current = nil
        }

        /// Acrescenta um pedaço (parágrafo ou frase) ao trecho atual se couber;
        /// senão fecha o atual e começa outro.
        func append(_ piece: Range<Int>) {
            if let range = current, piece.upperBound - range.lowerBound <= limit {
                current = range.lowerBound..<piece.upperBound
            } else {
                flush()
                current = piece
            }
        }

        for paragraph in paragraphRanges(characters) {
            if paragraph.count <= limit {
                append(paragraph)
                continue
            }
            for sentence in sentenceRanges(characters, in: paragraph) {
                if sentence.count <= limit {
                    append(sentence)
                } else {
                    for piece in splitLongSentence(characters, sentence, limit: limit) { append(piece) }
                }
            }
        }
        flush()
        return drafts
    }

    /// Faixas dos parágrafos (separados por linha em branco), sem espaços nas pontas.
    private static func paragraphRanges(_ characters: [Character]) -> [Range<Int>] {
        var ranges: [Range<Int>] = []
        var start = 0
        var index = 0
        while index < characters.count {
            if characters[index] == "\n", index + 1 < characters.count, characters[index + 1].isNewline {
                if let range = trimmed(characters, start..<index) { ranges.append(range) }
                while index < characters.count, characters[index].isWhitespace { index += 1 }
                start = index
                continue
            }
            index += 1
        }
        if let range = trimmed(characters, start..<characters.count) { ranges.append(range) }
        return ranges
    }

    /// Faixas das frases de um parágrafo, pelo `NLTokenizer` (R5).
    private static func sentenceRanges(_ characters: [Character], in paragraph: Range<Int>) -> [Range<Int>] {
        let text = String(characters[paragraph])
        let tokenizer = NLTokenizer(unit: .sentence)
        tokenizer.string = text
        var ranges: [Range<Int>] = []
        tokenizer.enumerateTokens(in: text.startIndex..<text.endIndex) { tokenRange, _ in
            let lower = paragraph.lowerBound + text.distance(from: text.startIndex, to: tokenRange.lowerBound)
            let upper = paragraph.lowerBound + text.distance(from: text.startIndex, to: tokenRange.upperBound)
            if let range = trimmed(characters, lower..<upper) { ranges.append(range) }
            return true
        }
        return ranges.isEmpty ? [paragraph] : ranges
    }

    /// Divide uma frase maior que o limite: corta logo depois do último `,`,
    /// `;` ou `:` antes do limite; sem eles, no último espaço; sem espaço
    /// (palavra única gigante), no próprio limite.
    private static func splitLongSentence(_ characters: [Character], _ sentence: Range<Int>, limit: Int) -> [Range<Int>] {
        var pieces: [Range<Int>] = []
        var start = sentence.lowerBound
        while sentence.upperBound - start > limit {
            let window = start..<(start + limit)
            let cut = window.reversed().first { [",", ";", ":"].contains(characters[$0]) && $0 > start }.map { $0 + 1 }
                ?? window.reversed().first { characters[$0].isWhitespace && $0 > start }
                ?? window.upperBound
            if let piece = trimmed(characters, start..<cut) { pieces.append(piece) }
            start = cut
            while start < sentence.upperBound, characters[start].isWhitespace { start += 1 }
        }
        if let rest = trimmed(characters, start..<sentence.upperBound) { pieces.append(rest) }
        return pieces
    }

    /// Faixa sem espaços nas pontas; nula se só houver espaço.
    private static func trimmed(_ characters: [Character], _ range: Range<Int>) -> Range<Int>? {
        var lower = range.lowerBound
        var upper = range.upperBound
        while lower < upper, characters[lower].isWhitespace { lower += 1 }
        while upper > lower, characters[upper - 1].isWhitespace { upper -= 1 }
        return lower < upper ? lower..<upper : nil
    }

    /// Monta o rascunho de trecho a partir da faixa.
    private static func draft(_ characters: [Character], _ range: Range<Int>) -> ChunkDraft? {
        guard let range = trimmed(characters, range) else { return nil }
        return ChunkDraft(texto: String(characters[range]), inicioCaractere: range.lowerBound, fimCaractere: range.upperBound)
    }
}
