import UIKit
import XCTest
@testable import LePraMim

/// Utilidades dos testes de importação: fixtures do bundle de teste e PDFs
/// gerados na hora (só texto de domínio público, seção 20.5).
enum ImportFixtures {
    /// Parágrafos de "Dom Casmurro" (Machado de Assis, domínio público).
    static let paragraphs = [
        "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro,"
            + " que eu conheço de vista e de chapéu.",
        "Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos.",
        "A viagem era curta, e os versos pode ser que não fossem inteiramente maus."
    ]

    /// URL de um arquivo de `LePraMimTests/Fixtures/`.
    static func url(_ name: String, _ ext: String) throws -> URL {
        let bundle = Bundle(for: BundleToken.self)
        return try XCTUnwrap(bundle.url(forResource: name, withExtension: ext), "Fixture \(name).\(ext) ausente")
    }

    /// Pasta temporária exclusiva do teste.
    static func temporaryFolder() throws -> URL {
        let url = FileManager.default.temporaryDirectory.appending(path: "LePraMimImport-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    /// Gera um PDF com `pages` páginas de texto, com o mesmo cabeçalho e rodapé
    /// em todas (para a R3 remover).
    static func textPDF(pages: Int, header: String = "Dom Casmurro", footer: String = "Edição de teste") throws -> URL {
        let url = try temporaryFolder().appending(path: "texto.pdf")
        let bounds = CGRect(x: 0, y: 0, width: 612, height: 792)
        let attributes: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 12)]
        try UIGraphicsPDFRenderer(bounds: bounds).writePDF(to: url) { context in
            for page in 0..<pages {
                context.beginPage()
                (header as NSString).draw(at: CGPoint(x: 72, y: 40), withAttributes: attributes)
                let body = "Capítulo \(page + 1)\n\n" + paragraphs.joined(separator: "\n\n")
                (body as NSString).draw(in: CGRect(x: 72, y: 90, width: 468, height: 600), withAttributes: attributes)
                (footer as NSString).draw(at: CGPoint(x: 72, y: 740), withAttributes: attributes)
            }
        }
        return url
    }

    /// Gera um PDF só com imagem, sem camada de texto (simula documento escaneado).
    static func imageOnlyPDF() throws -> URL {
        let url = try temporaryFolder().appending(path: "escaneado.pdf")
        let bounds = CGRect(x: 0, y: 0, width: 612, height: 792)
        try UIGraphicsPDFRenderer(bounds: bounds).writePDF(to: url) { context in
            context.beginPage()
            UIColor.gray.setFill()
            context.fill(CGRect(x: 72, y: 72, width: 468, height: 300))
        }
        return url
    }

    /// Grava texto num arquivo com o nome informado e devolve a URL.
    static func file(named name: String, contents: Data) throws -> URL {
        let url = try temporaryFolder().appending(path: name)
        try contents.write(to: url)
        return url
    }
}

/// Classe vazia só para achar o bundle de teste.
private final class BundleToken {}
