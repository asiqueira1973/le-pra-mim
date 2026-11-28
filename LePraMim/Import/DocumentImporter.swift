import Foundation
import UniformTypeIdentifiers

/// Importação de documento do app Arquivos (fluxo "arquivo" do épico 8.2):
/// escolhe o extrator pelo tipo, valida o tamanho (R2) e detecta o idioma (R22).
@MainActor
enum DocumentImporter {
    /// Tipos aceitos pelo seletor de arquivos (seção 14).
    static let acceptedTypes: [UTType] = [
        .pdf,
        UTType("org.openxmlformats.wordprocessingml.document") ?? .data,
        .plainText,
        UTType("net.daringfireball.markdown") ?? .plainText,
        .rtf,
        .html,
        // Só para listas de links em lote (R24); CSV não é documento.
        .commaSeparatedText
    ]

    /// Descobre o `TipoDocumento` pela extensão do arquivo.
    /// - Returns: o tipo, ou nulo se não for aceito (E6).
    static func documentType(for url: URL) -> TipoDocumento? {
        switch url.pathExtension.lowercased() {
        case "pdf": .pdf
        case "docx": .docx
        case "txt", "text": .txt
        case "md", "markdown": .md
        case "rtf": .rtf
        case "html", "htm": .html
        default: nil
        }
    }

    /// Importa o arquivo local e devolve o documento pronto para revisar.
    /// - Throws: `ImportError` E4, E5 ou E6.
    static func importDocument(at url: URL) throws -> ImportedDocument {
        guard let type = documentType(for: url) else { throw ImportError.formatoNaoAceito }
        let accessing = url.startAccessingSecurityScopedResource()
        defer { if accessing { url.stopAccessingSecurityScopedResource() } }
        let extracted: (titulo: String, texto: String)
        do {
            switch type {
            case .pdf: extracted = try PDFExtractor.extract(from: url)
            case .docx: extracted = try DocxExtractor.extract(from: url)
            case .txt, .md, .rtf, .html: extracted = try PlainExtractor.extract(from: url, type: type)
            }
        } catch let error as ImportError {
            throw error
        } catch {
            // Erro de leitura que não é da copy (ex.: zip corrompido): E6.
            throw ImportError.formatoNaoAceito
        }
        try ImportValidation.checkSize(extracted.texto)
        return ImportedDocument(
            titulo: extracted.titulo,
            texto: extracted.texto,
            origem: .documento,
            nomeArquivo: url.lastPathComponent,
            tipoDocumento: type,
            idioma: LanguageDetector.detect(extracted.texto)
        )
    }
}
