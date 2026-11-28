import SwiftData
import XCTest
@testable import LePraMim

/// Fonte falsa para o lote: devolve um documento por link e falha nos que
/// contêm "quebrado"; registra a ordem.
@MainActor
private final class BatchFakeSource: ArticleSource {
    var order: [String] = []
    var onExtract: (() -> Void)?

    /// Não usado no lote.
    func extract(html: String, url: URL, origem: OrigemItem) async throws -> ImportedDocument {
        try await extract(from: url)
    }

    /// Documento com o caminho do link como título.
    func extract(from url: URL) async throws -> ImportedDocument {
        order.append(url.absoluteString)
        onExtract?()
        if url.absoluteString.contains("quebrado") { throw ImportError.paginaNaoCarregou }
        return ImportedDocument(titulo: url.lastPathComponent, texto: "Texto de \(url.lastPathComponent).",
                                origem: .compartilhamento, urlOrigem: url.absoluteString, dominio: url.host())
    }
}

/// Testes do épico 8.13 (R24, copy B1–B6).
@MainActor
final class BatchImportTests: XCTestCase {
    /// Critério 8.13: lista de links abre a T23; texto comum não.
    func testRecognizesLinkLists() {
        XCTAssertTrue(LinkListParser.isLinkList("https://a.example/1\n\n  https://b.example/2  \r\nhttp://c.example/3\n", isCSV: false))
        XCTAssertTrue(LinkListParser.isLinkList("url,titulo\nhttps://a.example/1,Primeiro\n\"https://b.example/2\";Segundo",
                                                isCSV: true))
        XCTAssertFalse(LinkListParser.isLinkList("Uma linha de texto.\nhttps://a.example/1"
                                                 + "\nOutra linha de texto.", isCSV: false))
        XCTAssertFalse(LinkListParser.isLinkList(DemoContent.domCasmurro.texto, isCSV: false))
        XCTAssertFalse(LinkListParser.isLinkList("   \n ", isCSV: false))
    }

    /// R24: repetidos (depois da R1) contam uma vez; já na biblioteca são
    /// pulados; no máximo 20, na ordem do arquivo.
    func testParseDedupesSkipsExistingAndLimits() {
        var lines = (1...25).map { "https://site.example/artigo-\($0)" }
        lines.insert("https://site.example/artigo-1?utm_source=x", at: 3)
        lines.append("https://site.example/ja-tenho")
        let list = LinkListParser.parse(lines.joined(separator: "\n"), existing: ["https://site.example/ja-tenho"], isCSV: false)
        XCTAssertEqual(list.found, 26)
        XCTAssertEqual(list.alreadyInLibrary, 1)
        XCTAssertTrue(list.truncated)
        XCTAssertEqual(list.links.count, 20)
        XCTAssertEqual(list.links.first?.absoluteString, "https://site.example/artigo-1")
        XCTAssertEqual(list.links.last?.absoluteString, "https://site.example/artigo-20")
    }

    /// Critério 8.13: cada link vira item `link` só com texto, na ordem, com
    /// selo "Novo"; falha conta e não para o lote.
    func testImporterCreatesTextOnlyItemsAndCountsFailures() async throws {
        let env = try DataTestEnvironment()
        let source = BatchFakeSource()
        let badges = NewBadgeStore(defaults: try XCTUnwrap(UserDefaults(suiteName: "t-\(UUID())")))
        let importer = BatchImporter(repository: env.library, source: source, badges: badges)
        let links = ["https://a.example/um", "https://a.example/quebrado", "https://a.example/tres"].compactMap(URL.init(string:))

        await importer.run(links)

        XCTAssertEqual(source.order, links.map(\.absoluteString))
        XCTAssertEqual(importer.imported, 2)
        XCTAssertEqual(importer.failed, 1)
        XCTAssertTrue(importer.isFinished)
        let items = try ModelContext(env.container).fetch(FetchDescriptor<ItemBiblioteca>())
        XCTAssertEqual(Set(items.map(\.titulo)), ["um", "tres"])
        XCTAssertTrue(items.allSatisfy { $0.origem == .link && $0.geracao == nil && badges.isNew($0.id) })
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<GeracaoAudio>()), 0)
    }

    /// Critério 8.13: Cancelar para depois do link em andamento; o que entrou fica.
    func testCancelStopsAfterCurrentLink() async throws {
        let env = try DataTestEnvironment()
        let source = BatchFakeSource()
        let importer = BatchImporter(repository: env.library, source: source,
                                     badges: NewBadgeStore(defaults: try XCTUnwrap(UserDefaults(suiteName: "t-\(UUID())"))))
        source.onExtract = { [weak importer] in if source.order.count == 2 { importer?.cancel() } }
        let links = (1...5).compactMap { URL(string: "https://a.example/\($0)") }

        await importer.run(links)

        XCTAssertEqual(source.order.count, 2)
        XCTAssertEqual(importer.imported, 2)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<ItemBiblioteca>()), 2)
    }

    /// Links já na biblioteca: o repositório devolve os endereços limpos (R1).
    func testExistingSourceURLs() throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "A", origem: .link, texto: "Texto.", urlOrigem: "https://a.example/x?utm_source=y")
        try env.library.save(item)
        try env.library.archive(item)
        XCTAssertEqual(try env.library.existingSourceURLs(), ["https://a.example/x"])
    }

    /// Copy B1–B6 (seção 15), singular e plural.
    func testCopy() {
        XCTAssertEqual(BatchCopy.found(1), "1 link encontrado")
        XCTAssertEqual(BatchCopy.found(12), "12 links encontrados")
        XCTAssertEqual(BatchCopy.limit, "Só os primeiros 20 serão importados.")
        XCTAssertEqual(BatchCopy.alreadyInLibrary(1), "1 já está na biblioteca e será pulado.")
        XCTAssertEqual(BatchCopy.alreadyInLibrary(3), "3 já estão na biblioteca e serão pulados.")
        XCTAssertEqual(BatchCopy.importButton, "Importar")
        XCTAssertEqual(BatchCopy.progress(3, of: 12), "Importando 3 de 12…")
        XCTAssertEqual(BatchCopy.result(imported: 12, failed: 2), "12 itens importados. 2 links não abriram.")
        XCTAssertEqual(BatchCopy.result(imported: 1, failed: 1), "1 item importado. 1 link não abriu.")
        XCTAssertEqual(BatchCopy.result(imported: 5, failed: 0), "5 itens importados.")
    }

    /// Achado do verificador: em `.txt` a linha inteira é o link — vírgula e
    /// ponto e vírgula dentro do endereço não cortam.
    func testCommaInsideLinkIsKeptInText() {
        let link = "https://www.google.com/maps/@-23.55,-46.63,15z"
        let list = LinkListParser.parse(link + "\nhttps://a.example/b;c", existing: [], isCSV: false)
        XCTAssertEqual(list.links.map(\.absoluteString), [link, "https://a.example/b;c"])
    }

    /// Achado do verificador: em `.csv`, link entre aspas com vírgula fica inteiro.
    func testQuotedCSVLinkWithComma() {
        let text = "url,titulo\n\"https://www.google.com/maps/@-23.55,-46.63,15z\",Mapa"
        XCTAssertTrue(LinkListParser.isLinkList(text, isCSV: true))
        XCTAssertEqual(LinkListParser.parse(text, existing: [], isCSV: true).links.first?.absoluteString,
                       "https://www.google.com/maps/@-23.55,-46.63,15z")
    }

    /// Achado do verificador: cabeçalho só em `.csv`; em `.txt`, uma nota com
    /// título e link continua sendo documento.
    func testHeaderOnlyInCSV() {
        let text = "Leituras da semana\nhttps://a.example/1"
        XCTAssertFalse(LinkListParser.isLinkList(text, isCSV: false))
        XCTAssertTrue(LinkListParser.isLinkList(text, isCSV: true))
    }
}
