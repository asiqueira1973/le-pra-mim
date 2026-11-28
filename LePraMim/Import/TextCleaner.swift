import Foundation

/// Um bloco de texto extraído (parágrafo ou título), antes da limpeza.
struct TextBlock: Sendable, Equatable {
    let text: String
    let isHeading: Bool

    /// Cria um bloco; por padrão, parágrafo comum.
    init(_ text: String, isHeading: Bool = false) {
        self.text = text
        self.isHeading = isHeading
    }
}

/// Limpeza do texto antes da voz (regra R3).
enum TextCleaner {
    private static let urlPattern = try! NSRegularExpression( // swiftlint:disable:this force_try
        pattern: #"(https?://|www\.)\S+"#, options: [.caseInsensitive]
    )
    private static let footnotePattern = try! NSRegularExpression( // swiftlint:disable:this force_try
        // `[1]` em qualquer lugar; sobrescrito só depois de letra ou pontuação e
        // nunca depois de unidade de medida (m², km²) nem de número (10³).
        pattern: #"\[\d{1,3}\]|(?<=[\p{L}.,;:!?"”)\]])(?<!\b(?:m|cm|mm|km|dm))[¹²³⁰⁴⁵⁶⁷⁸⁹]+"#
    )
    private static let sentenceEnd: Set<Character> = [".", "!", "?", ":", ";", "…"]

    /// Limpa uma lista de blocos e junta em texto único, um parágrafo por bloco
    /// separado por linha em branco (R3): remove URLs soltas e marcas de nota
    /// (`[1]`, `¹`), descarta linhas só com símbolos, normaliza espaços e
    /// quebras, e termina títulos em ponto para virarem parágrafo próprio.
    /// - Returns: o texto limpo que vai para `ItemBiblioteca.texto`.
    static func clean(blocks: [TextBlock]) -> String {
        blocks.compactMap { block -> String? in
            let lines = block.text.components(separatedBy: .newlines)
                .map(removeNoise)
                .filter(hasLetterOrDigit)
            var paragraph = normalizeSpaces(lines.joined(separator: " "))
            guard !paragraph.isEmpty else { return nil }
            if block.isHeading, let last = paragraph.last, !sentenceEnd.contains(last) {
                paragraph += "."
            }
            return paragraph
        }
        .joined(separator: "\n\n")
    }

    /// Limpa texto corrido (TXT, RTF, HTML convertido): cada sequência de linha
    /// em branco separa parágrafos; quebras simples viram espaço (R3).
    static func clean(plainText: String) -> String {
        clean(blocks: paragraphs(in: plainText).map { TextBlock($0) })
    }

    /// Divide texto corrido em parágrafos pelas linhas em branco.
    static func paragraphs(in text: String) -> [String] {
        text.replacingOccurrences(of: "\r\n", with: "\n")
            .components(separatedBy: "\n")
            .split(whereSeparator: { $0.trimmingCharacters(in: .whitespaces).isEmpty })
            .map { $0.joined(separator: "\n") }
    }

    /// Remove de páginas de PDF as linhas de cabeçalho ou rodapé repetidas: uma
    /// linha idêntica entre as duas primeiras ou duas últimas de cada página que
    /// aparece em pelo menos 50% das páginas (R3). Com menos de 2 páginas não
    /// há repetição a detectar.
    /// - Returns: as páginas sem essas linhas.
    static func removeRepeatedPageLines(_ pages: [String]) -> [String] {
        guard pages.count >= 2 else { return pages }
        let pageLines = pages.map { $0.components(separatedBy: .newlines) }
        var counts: [String: Int] = [:]
        for lines in pageLines {
            let nonEmpty = lines.map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
            let edges = Set(nonEmpty.prefix(2) + nonEmpty.suffix(2))
            for line in edges { counts[line, default: 0] += 1 }
        }
        let threshold = Double(pages.count) * 0.5
        let repeated = Set(counts.filter { Double($0.value) >= threshold }.keys)
        guard !repeated.isEmpty else { return pages }
        return pageLines.map { lines in
            lines.filter { !repeated.contains($0.trimmingCharacters(in: .whitespaces)) }.joined(separator: "\n")
        }
    }

    /// Tira URLs soltas e marcas de nota de uma linha.
    private static func removeNoise(_ line: String) -> String {
        let range = NSRange(line.startIndex..., in: line)
        let noURL = urlPattern.stringByReplacingMatches(in: line, range: range, withTemplate: "")
        let noURLRange = NSRange(noURL.startIndex..., in: noURL)
        return footnotePattern.stringByReplacingMatches(in: noURL, range: noURLRange, withTemplate: "")
    }

    /// Linha que tem ao menos uma letra ou número (linhas só com símbolos saem).
    private static func hasLetterOrDigit(_ line: String) -> Bool {
        line.unicodeScalars.contains { CharacterSet.alphanumerics.contains($0) }
    }

    /// Junta espaços, tabs e quebras repetidos num só espaço e apara as pontas.
    /// Também tira o espaço que sobra antes de pontuação ao remover uma nota.
    private static func normalizeSpaces(_ text: String) -> String {
        let collapsed = text.split(whereSeparator: { $0.isWhitespace }).joined(separator: " ")
        return collapsed.replacingOccurrences(of: #" ([.,;:!?])"#, with: "$1", options: .regularExpression)
    }
}
