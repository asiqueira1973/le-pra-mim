import SwiftData
import XCTest
@testable import LePraMim

/// Fonte de artigos falsa: devolve um documento com o título do HTML e
/// falha sem internet quando não há HTML.
@MainActor
private final class FakeArticleSource: ArticleSource {
    var downloads = 0

    /// Usa o próprio HTML como texto, para o teste saber de qual entrada veio.
    /// Espera um pouco, como uma extração de verdade, para o teste de
    /// reentrada ter duas passadas sobrepostas.
    func extract(html: String, url: URL, origem: OrigemItem) async throws -> ImportedDocument {
        try await Task.sleep(for: .milliseconds(50))
        return ImportedDocument(titulo: html, texto: "Texto de \(html). " + ImportFixtures.paragraphs[0],
                         origem: origem, urlOrigem: url.absoluteString, dominio: url.host())
    }

    /// Simula aparelho sem internet (E1).
    func extract(from url: URL) async throws -> ImportedDocument {
        downloads += 1
        throw ImportError.semConexao
    }
}

/// Testes da caixa de entrada da Share Extension (regra R4).
@MainActor
final class InboxProcessorTests: XCTestCase {
    /// Peças do cenário de teste.
    private struct Scenario {
        let processor: InboxProcessor
        let folder: InboxFolder
        let env: DataTestEnvironment
        let badges: NewBadgeStore
        let source: FakeArticleSource
    }

    /// Monta pasta, repositório, selos e fonte falsa.
    private func makeScenario() throws -> Scenario {
        let env = try DataTestEnvironment()
        let folder = InboxFolder(url: try ImportFixtures.temporaryFolder())
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)"))
        let badges = NewBadgeStore(defaults: defaults)
        let source = FakeArticleSource()
        let processor = InboxProcessor(folder: folder, repository: env.library, source: source, badges: badges)
        return Scenario(processor: processor, folder: folder, env: env, badges: badges, source: source)
    }

    /// R4: entradas processadas em ordem de chegada, com origem
    /// `compartilhamento`, selo "Novo" e a caixa de entrada limpa.
    func testProcessesEntriesInArrivalOrderAndCleansInbox() async throws {
        let scenario = try makeScenario()
        let (processor, folder, env, badges) = (scenario.processor, scenario.folder, scenario.env, scenario.badges)
        let base = Date(timeIntervalSince1970: 1_795_000_000)
        try folder.write(InboxEntry(url: "https://revista.example/segundo", html: "segundo", titulo: nil, recebidoEm: base + 60))
        try folder.write(InboxEntry(url: "https://revista.example/primeiro", html: "primeiro", titulo: nil, recebidoEm: base))

        let result = await processor.process()

        XCTAssertEqual(result.created.count, 2)
        XCTAssertEqual(result.failed, [])
        let items = try ModelContext(env.container).fetch(FetchDescriptor<ItemBiblioteca>())
        let ordered = result.created.compactMap { id in items.first { $0.id == id } }
        XCTAssertEqual(ordered.map(\.titulo), ["primeiro", "segundo"])
        XCTAssertTrue(ordered.allSatisfy { $0.origem == .compartilhamento })
        XCTAssertEqual(ordered.first?.criadoEm, base)
        XCTAssertTrue(result.created.allSatisfy(badges.isNew))
        XCTAssertTrue(folder.pending().isEmpty)
    }

    /// Sem internet e sem HTML, a entrada fica para a próxima vez (E1).
    func testEntryWithoutHTMLStaysWhenOffline() async throws {
        let scenario = try makeScenario()
        let (processor, folder, source) = (scenario.processor, scenario.folder, scenario.source)
        try folder.write(InboxEntry(url: "https://revista.example/x", html: nil, titulo: nil, recebidoEm: Date()))

        let result = await processor.process()

        XCTAssertEqual(result.deferred, 1)
        XCTAssertEqual(source.downloads, 1)
        XCTAssertEqual(folder.pending().count, 1)
    }

    /// Arquivo ilegível é descartado e contado como falha.
    func testUnreadableEntryIsDiscarded() async throws {
        let scenario = try makeScenario()
        let (processor, folder) = (scenario.processor, scenario.folder)
        try FileManager.default.createDirectory(at: folder.url, withIntermediateDirectories: true)
        try Data("não é json".utf8).write(to: folder.url.appending(path: "0-quebrado.json"))

        let result = await processor.process()

        XCTAssertEqual(result.failed, [.paginaNaoCarregou])
        XCTAssertTrue(folder.pending().isEmpty)
    }

    /// RK10: o HTML gravado pela extensão é cortado em 5 MB sem partir caractere.
    func testInboxEntryTruncatesHTMLAtFiveMegabytes() {
        let html = String(repeating: "ç", count: InboxEntry.maximumHTMLBytes / 2 + 10)
        let entry = InboxEntry(url: "https://x.example", html: html, titulo: nil, recebidoEm: Date())
        let bytes = entry.html?.utf8.count ?? 0
        XCTAssertLessThanOrEqual(bytes, InboxEntry.maximumHTMLBytes)
        XCTAssertGreaterThan(bytes, InboxEntry.maximumHTMLBytes - 4)
    }

    /// O selo "Novo" some ao limpar (A11).
    func testNewBadgeClears() throws {
        let badges = NewBadgeStore(defaults: try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)")))
        let id = UUID()
        badges.mark(id)
        XCTAssertTrue(badges.isNew(id))
        badges.clear(id)
        XCTAssertFalse(badges.isNew(id))
    }

    /// Duas passadas ao mesmo tempo (app ativo duas vezes seguidas) não
    /// duplicam itens: a segunda devolve vazio.
    func testConcurrentProcessingDoesNotDuplicate() async throws {
        let scenario = try makeScenario()
        try scenario.folder.write(InboxEntry(url: "https://revista.example/a", html: "a", titulo: nil, recebidoEm: Date()))

        let processor = scenario.processor
        let first = Task { await processor.process() }
        let second = Task { await processor.process() }
        let results = [await first.value, await second.value]

        XCTAssertEqual(results.map(\.created.count).reduce(0, +), 1)
        XCTAssertEqual(try ModelContext(scenario.env.container).fetchCount(FetchDescriptor<ItemBiblioteca>()), 1)
    }
}
