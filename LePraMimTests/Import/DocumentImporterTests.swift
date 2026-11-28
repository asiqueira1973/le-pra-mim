import UIKit
import XCTest
@testable import LePraMim

/// Testes da importação de documentos (épico 8.2: PDF, DOCX, TXT, MD, RTF, HTML).
@MainActor
final class DocumentImporterTests: XCTestCase {
    /// PDF com texto: tira cabeçalho/rodapé repetido e mantém o conteúdo.
    func testPDFWithTextImports() throws {
        let document = try DocumentImporter.importDocument(at: try ImportFixtures.textPDF(pages: 3))
        XCTAssertEqual(document.tipoDocumento, .pdf)
        XCTAssertEqual(document.origem, .documento)
        XCTAssertEqual(document.nomeArquivo, "texto.pdf")
        XCTAssertTrue(document.texto.contains("Engenho Novo"))
        XCTAssertFalse(document.texto.contains("Edição de teste"))
        XCTAssertFalse(document.texto.contains("Dom Casmurro"))
        XCTAssertEqual(document.idioma, "pt")
    }

    /// Critério 8.2: PDF sem camada de texto mostra E4 e não cria item.
    func testPDFWithoutTextThrowsE4() throws {
        XCTAssertThrowsError(try DocumentImporter.importDocument(at: try ImportFixtures.imageOnlyPDF())) {
            XCTAssertEqual($0 as? ImportError, .pdfSemTexto)
        }
    }

    /// Critério 8.2 (alvo 17.1): PDF de 10 páginas importa em menos de 3 s.
    /// No simulador é só um indicador; a medição oficial é no iPhone 13 (roteiro manual).
    func testTenPagePDFImportsUnderThreeSeconds() throws {
        let url = try ImportFixtures.textPDF(pages: 10)
        let start = Date()
        _ = try DocumentImporter.importDocument(at: url)
        XCTAssertLessThan(Date().timeIntervalSince(start), 3)
    }

    /// Critério 8.2: .docx com parágrafos, títulos e listas preserva a ordem.
    func testDocxPreservesParagraphOrder() throws {
        let document = try DocumentImporter.importDocument(at: try ImportFixtures.url("dom-casmurro", "docx"))
        XCTAssertEqual(document.titulo, "Dom Casmurro")
        XCTAssertEqual(document.tipoDocumento, .docx)
        XCTAssertEqual(document.texto.components(separatedBy: "\n\n"), [
            "Do título.",
            "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro.",
            "Do livro.",
            "Agora que expliquei o título, passo a escrever o livro.",
            "Primeiro item da lista",
            "Segundo item da lista",
            "Último parágrafo do documento."
        ])
    }

    /// Markdown perde a marcação: títulos, ênfase, links e marcadores de lista.
    func testMarkdownIsStripped() throws {
        let markdown = "# Dom Casmurro\n\nUm texto com **negrito**, _itálico_ e [um link](https://exemplo.com).\n\n- item um\n- item dois"
        let url = try ImportFixtures.file(named: "nota.md", contents: Data(markdown.utf8))
        let document = try DocumentImporter.importDocument(at: url)
        XCTAssertEqual(document.titulo, "nota")
        XCTAssertEqual(document.texto, "Dom Casmurro.\n\nUm texto com negrito, itálico e um link.\n\nitem um\n\nitem dois")
    }

    /// TXT é lido direto, com parágrafos separados por linha em branco.
    func testPlainTextImports() throws {
        let url = try ImportFixtures.file(named: "texto.txt", contents: Data(ImportFixtures.paragraphs.joined(separator: "\n\n").utf8))
        let document = try DocumentImporter.importDocument(at: url)
        XCTAssertEqual(document.texto, ImportFixtures.paragraphs.joined(separator: "\n\n"))
    }

    /// RTF é lido pelo `NSAttributedString`.
    func testRTFImports() throws {
        let attributed = NSAttributedString(string: ImportFixtures.paragraphs[0])
        let data = try attributed.data(
            from: NSRange(location: 0, length: attributed.length),
            documentAttributes: [.documentType: NSAttributedString.DocumentType.rtf]
        )
        let document = try DocumentImporter.importDocument(at: try ImportFixtures.file(named: "texto.rtf", contents: data))
        XCTAssertEqual(document.texto, ImportFixtures.paragraphs[0])
    }

    /// HTML usa o `<title>` como título.
    func testHTMLFileUsesTitleTag() throws {
        let html = "<html><head><title>O Alienista</title></head><body><p>\(ImportFixtures.paragraphs[1])</p></body></html>"
        let document = try DocumentImporter.importDocument(at: try ImportFixtures.file(named: "pagina.html", contents: Data(html.utf8)))
        XCTAssertEqual(document.titulo, "O Alienista")
        XCTAssertTrue(document.texto.contains("ministros"))
    }

    /// Critério 8.2 / R2: texto acima de 200.000 caracteres é recusado com E5.
    func testTextAboveLimitThrowsE5() throws {
        let words = String(repeating: "palavra ", count: 25_001)
        let url = try ImportFixtures.file(named: "grande.txt", contents: Data(words.utf8))
        XCTAssertThrowsError(try DocumentImporter.importDocument(at: url)) {
            XCTAssertEqual($0 as? ImportError, .textoGrandeDemais)
        }
    }

    /// E6: formato fora da lista da seção 14.
    func testUnsupportedFormatThrowsE6() throws {
        let url = try ImportFixtures.file(named: "foto.png", contents: Data([0x89, 0x50]))
        XCTAssertThrowsError(try DocumentImporter.importDocument(at: url)) {
            XCTAssertEqual($0 as? ImportError, .formatoNaoAceito)
        }
    }

    /// Copy dos erros bate com a seção 15.
    func testErrorMessagesMatchCopy() {
        XCTAssertEqual(ImportError.semConexao.message, "Sem conexão. Verifique a internet e tente de novo.")
        XCTAssertEqual(ImportError.paginaNaoCarregou.message, "Não foi possível abrir esta página.")
        XCTAssertEqual(ImportError.pdfSemTexto.message, "Este PDF não tem texto selecionável (parece ser uma imagem escaneada).")
        XCTAssertEqual(
            ImportError.textoGrandeDemais.message,
            "Este texto passa de 200 mil caracteres. Divida o documento e importe as partes."
        )
        XCTAssertEqual(ImportError.formatoNaoAceito.message, "Este tipo de arquivo ainda não é aceito.")
    }

    /// Bloco de código cercado (```) em Markdown não vai para a voz.
    func testMarkdownDropsFencedCode() throws {
        let markdown = "Antes do código.\n\n```\nlet x = 1\n```\n\nDepois do código."
        let url = try ImportFixtures.file(named: "codigo.md", contents: Data(markdown.utf8))
        XCTAssertEqual(try DocumentImporter.importDocument(at: url).texto, "Antes do código.\n\nDepois do código.")
    }

    /// .docx corrompido (zip sem `word/document.xml`) vira E6, não erro bruto.
    func testBrokenDocxThrowsE6() throws {
        let url = try ImportFixtures.file(named: "quebrado.docx", contents: Data("não é zip".utf8))
        XCTAssertThrowsError(try DocumentImporter.importDocument(at: url)) {
            XCTAssertEqual($0 as? ImportError, .formatoNaoAceito)
        }
    }

    /// Parágrafo partido pela quebra de página vira um só; o que termina em
    /// ponto fica separado.
    func testPDFParagraphSplitAcrossPagesIsMerged() {
        let merged = PDFExtractor.mergeAcrossPages([
            ["Primeiro parágrafo.", "Uma noite destas, vindo da cidade"],
            ["para o Engenho Novo, encontrei um rapaz.", "Outro parágrafo."]
        ])
        XCTAssertEqual(merged, [
            "Primeiro parágrafo.",
            "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei um rapaz.",
            "Outro parágrafo."
        ])
    }
}
