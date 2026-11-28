import Foundation
import UIKit

/// Extração de RTF e HTML (`NSAttributedString`) e de MD e TXT (leitura
/// direta; MD sem marcação) — seção 4.
@MainActor
enum PlainExtractor {
    /// Lê o arquivo conforme o tipo e devolve título e texto limpo (R3).
    /// HTML com `<title>` usa esse título; os demais usam o nome do arquivo.
    /// Roda na thread principal porque o importador de HTML do
    /// `NSAttributedString` exige.
    /// - Throws: `ImportError.formatoNaoAceito` (E6) se não conseguir ler.
    static func extract(from url: URL, type: TipoDocumento) throws -> (titulo: String, texto: String) {
        let data: Data
        do {
            data = try Data(contentsOf: url)
        } catch {
            throw ImportError.formatoNaoAceito
        }
        let fileTitle = ImportValidation.title(fromFileName: url.lastPathComponent)
        switch type {
        case .txt:
            return (fileTitle, TextCleaner.clean(plainText: try decode(data)))
        case .md:
            return (fileTitle, TextCleaner.clean(blocks: markdownBlocks(try decode(data))))
        case .rtf:
            return (fileTitle, TextCleaner.clean(plainText: try attributedString(data, type: .rtf)))
        case .html:
            let title = htmlTitle(String(bytes: data, encoding: .utf8) ?? "") ?? fileTitle
            return (title, TextCleaner.clean(plainText: try attributedString(data, type: .html)))
        case .pdf, .docx:
            throw ImportError.formatoNaoAceito
        }
    }

    /// Decodifica texto em UTF-8; se falhar, em Latin-1.
    static func decode(_ data: Data) throws -> String {
        if let text = String(data: data, encoding: .utf8) { return text }
        if let text = String(data: data, encoding: .isoLatin1) { return text }
        throw ImportError.formatoNaoAceito
    }

    /// Converte Markdown em blocos sem marcação: `#` vira título; ênfase,
    /// imagens e marcadores de citação somem; link fica só com o texto; cada
    /// item de lista vira parágrafo próprio; bloco de código cercado (```) sai.
    static func markdownBlocks(_ markdown: String) -> [TextBlock] {
        var lines: [String] = []
        var insideFence = false
        for raw in markdown.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: "\n") {
            if raw.trimmingCharacters(in: .whitespaces).hasPrefix("```") {
                insideFence.toggle()
                lines.append("")
                continue
            }
            guard !insideFence else { continue }
            // Item de lista começa parágrafo novo, para a voz não emendar os itens.
            if raw.range(of: #"^\s*([-*+]|\d+[.)])\s+"#, options: .regularExpression) != nil {
                lines.append("")
            }
            lines.append(raw)
        }
        return TextCleaner.paragraphs(in: lines.joined(separator: "\n")).map { paragraph in
            let isHeading = paragraph.trimmingCharacters(in: .whitespaces).hasPrefix("#")
            return TextBlock(stripMarkdown(paragraph), isHeading: isHeading)
        }
    }

    /// Remove a sintaxe Markdown de um parágrafo.
    private static func stripMarkdown(_ text: String) -> String {
        var result = text
        let replacements: [(String, String)] = [
            (#"!\[[^\]]*\]\([^)]*\)"#, ""),            // imagens
            (#"\[([^\]]+)\]\([^)]*\)"#, "$1"),         // links → texto
            (#"(?m)^\s{0,3}#{1,6}\s*"#, ""),            // títulos
            (#"(?m)^\s*>\s?"#, ""),                     // citação
            (#"(?m)^\s*([-*+]|\d+[.)])\s+"#, ""),       // marcadores de lista
            (#"(\*\*|__|\*|_|`|~~)"#, "")               // ênfase e código
        ]
        for (pattern, template) in replacements {
            result = result.replacingOccurrences(of: pattern, with: template, options: .regularExpression)
        }
        return result
    }

    /// Lê RTF ou HTML como texto simples, com parágrafos separados por linha em branco.
    private static func attributedString(_ data: Data, type: NSAttributedString.DocumentType) throws -> String {
        let options: [NSAttributedString.DocumentReadingOptionKey: Any] = [
            .documentType: type,
            .characterEncoding: String.Encoding.utf8.rawValue
        ]
        do {
            let string = try NSAttributedString(data: data, options: options, documentAttributes: nil).string
            return string.replacingOccurrences(of: "\n", with: "\n\n")
        } catch {
            throw ImportError.formatoNaoAceito
        }
    }

    /// Conteúdo de `<title>` de um HTML, se houver.
    private static func htmlTitle(_ html: String) -> String? {
        guard let range = html.range(of: #"<title[^>]*>([^<]*)</title>"#, options: [.regularExpression, .caseInsensitive])
        else { return nil }
        let tag = String(html[range])
        let inner = tag.replacingOccurrences(of: #"</?title[^>]*>"#, with: "", options: [.regularExpression, .caseInsensitive])
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return inner.isEmpty ? nil : inner
    }
}
