import Foundation
import PDFKit

/// Extração de texto de PDF com PDFKit (`PDFDocument.string` por página, seção 4).
enum PDFExtractor {
    /// Lê o texto página a página, remove cabeçalho/rodapé repetido e limpa (R3).
    /// - Parameter url: arquivo PDF local.
    /// - Returns: título (metadado do PDF ou nome do arquivo) e texto limpo.
    /// - Throws: `ImportError.pdfSemTexto` (E4) se nenhuma página tiver texto;
    ///   `.formatoNaoAceito` (E6) se o arquivo não abrir como PDF.
    static func extract(from url: URL) throws -> (titulo: String, texto: String) {
        guard let document = PDFDocument(url: url) else { throw ImportError.formatoNaoAceito }
        let pages = (0..<document.pageCount).compactMap { document.page(at: $0)?.string ?? "" }
        let useful = pages.joined().unicodeScalars.contains { CharacterSet.alphanumerics.contains($0) }
        guard useful else { throw ImportError.pdfSemTexto }
        let cleanedPages = TextCleaner.removeRepeatedPageLines(pages)
        let blocks = mergeAcrossPages(cleanedPages.map { TextCleaner.paragraphs(in: joinHyphenatedLines($0)) })
            .map { TextBlock($0) }
        let text = TextCleaner.clean(blocks: blocks)
        let metadataTitle = (document.documentAttributes?[PDFDocumentAttribute.titleAttribute] as? String)?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let title = (metadataTitle?.isEmpty == false ? metadataTitle : nil)
            ?? ImportValidation.title(fromFileName: url.lastPathComponent)
        return (title, text)
    }

    /// Junta o parágrafo que termina uma página sem pontuação final com o
    /// primeiro da página seguinte: é o mesmo parágrafo partido pela quebra de
    /// página.
    static func mergeAcrossPages(_ pages: [[String]]) -> [String] {
        let terminators: Set<Character> = [".", "!", "?", "…", ":", "\"", "”", "»"]
        var result: [String] = []
        var carry: String?
        for paragraphs in pages {
            var current = paragraphs
            if let pending = carry, let first = current.first {
                current[0] = pending + " " + first
                carry = nil
            } else if let pending = carry {
                current = [pending]
                carry = nil
            }
            if let last = current.last,
               let end = last.trimmingCharacters(in: .whitespacesAndNewlines).last, !terminators.contains(end) {
                carry = current.removeLast()
            }
            result.append(contentsOf: current)
        }
        if let carry { result.append(carry) }
        return result
    }

    /// Junta palavras partidas por hífen no fim da linha ("pala-\nvra" → "palavra").
    private static func joinHyphenatedLines(_ text: String) -> String {
        text.replacingOccurrences(of: #"(\p{L})-\n(\p{Ll})"#, with: "$1$2", options: .regularExpression)
    }
}
