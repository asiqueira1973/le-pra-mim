import Foundation
import ZIPFoundation

/// Extração de .docx: ZIPFoundation abre o pacote e um `XMLParser` lê
/// `word/document.xml` (seção 4). O iOS não lê .docx via `NSAttributedString`.
enum DocxExtractor {
    /// Lê os parágrafos na ordem do documento; estilos de título (`Heading`,
    /// `Title`, `Título`) viram bloco de título; itens de lista viram parágrafos.
    /// - Returns: título (`docProps/core.xml` ou nome do arquivo) e texto limpo (R3).
    /// - Throws: `ImportError.formatoNaoAceito` (E6) se não for um .docx válido.
    static func extract(from url: URL) throws -> (titulo: String, texto: String) {
        let archive: Archive
        do {
            archive = try Archive(url: url, accessMode: .read)
        } catch {
            throw ImportError.formatoNaoAceito
        }
        guard let documentXML = try data(of: "word/document.xml", in: archive) else {
            throw ImportError.formatoNaoAceito
        }
        let parser = DocumentXMLParser()
        let blocks = parser.parse(documentXML)
        let text = TextCleaner.clean(blocks: blocks)
        let coreTitle = try data(of: "docProps/core.xml", in: archive).flatMap(CoreTitleParser().parse)
        let title = (coreTitle?.isEmpty == false ? coreTitle : nil)
            ?? ImportValidation.title(fromFileName: url.lastPathComponent)
        return (title, text)
    }

    /// Lê um arquivo de dentro do pacote zip, ou nulo se não existir.
    private static func data(of path: String, in archive: Archive) throws -> Data? {
        guard let entry = archive[path] else { return nil }
        var result = Data()
        _ = try archive.extract(entry, skipCRC32: true) { result.append($0) }
        return result
    }
}

/// Lê `word/document.xml` e devolve um bloco por parágrafo (`w:p`).
private final class DocumentXMLParser: NSObject, XMLParserDelegate {
    private var blocks: [TextBlock] = []
    private var current = ""
    private var currentIsHeading = false
    private var insideText = false

    /// Faz a leitura e devolve os blocos na ordem do documento.
    func parse(_ data: Data) -> [TextBlock] {
        let parser = XMLParser(data: data)
        parser.delegate = self
        parser.parse()
        return blocks
    }

    /// Abre parágrafo, texto, tab/quebra ou estilo de parágrafo.
    func parser(
        _ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
        qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]
    ) {
        switch elementName {
        case "w:p":
            current = ""
            currentIsHeading = false
        case "w:t":
            insideText = true
        case "w:tab", "w:br", "w:cr":
            current += " "
        case "w:pStyle":
            let style = (attributeDict["w:val"] ?? "").lowercased()
            currentIsHeading = style.hasPrefix("heading") || style.hasPrefix("title")
                || style.hasPrefix("ttulo") || style.hasPrefix("título")
        default:
            break
        }
    }

    /// Acumula o texto de `w:t`.
    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if insideText { current += string }
    }

    /// Fecha texto ou parágrafo; parágrafo vazio é descartado.
    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        if elementName == "w:t" { insideText = false }
        if elementName == "w:p", !current.trimmingCharacters(in: .whitespaces).isEmpty {
            blocks.append(TextBlock(current, isHeading: currentIsHeading))
        }
    }
}

/// Lê o `dc:title` de `docProps/core.xml`.
private final class CoreTitleParser: NSObject, XMLParserDelegate {
    private var title = ""
    private var inside = false

    /// Devolve o título do documento, ou nulo se não houver.
    func parse(_ data: Data) -> String? {
        let parser = XMLParser(data: data)
        parser.delegate = self
        parser.parse()
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    /// Entra em `dc:title`.
    func parser(
        _ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
        qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]
    ) {
        if elementName == "dc:title" { inside = true }
    }

    /// Acumula o texto do título.
    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if inside { title += string }
    }

    /// Sai de `dc:title`.
    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?) {
        if elementName == "dc:title" { inside = false }
    }
}
