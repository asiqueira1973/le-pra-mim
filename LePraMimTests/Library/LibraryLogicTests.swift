import SwiftData
import XCTest
@testable import LePraMim

/// Testes da lógica da Biblioteca, Uso e Armazenamento (critérios do épico 8.9).
@MainActor
final class LibraryLogicTests: XCTestCase {
    /// Salva um item com título, domínio, estado e data.
    @discardableResult
    private func addItem(_ env: DataTestEnvironment, _ title: String, domain: String? = nil,
                         state: EstadoLeitura = .naoOuvido, created: Date) throws -> ItemBiblioteca {
        let item = ItemBiblioteca(titulo: title, origem: domain == nil ? .documento : .link,
                                  texto: DataTestEnvironment.sampleText, dominio: domain, agora: created)
        item.estadoLeitura = state
        try env.library.save(item)
        return item
    }

    /// Critério 8.9: não arquivados, por `criadoEm` decrescente; filtro e
    /// busca (título/domínio, sem acento nem maiúscula) funcionam juntos.
    func testFiltersAndSearchWorkTogether() throws {
        let env = try DataTestEnvironment()
        let base = Date(timeIntervalSince1970: 1_795_000_000)
        try addItem(env, "Dom Casmurro", domain: "machado.example", state: .emAndamento, created: base)
        try addItem(env, "O Alienista", domain: "machado.example", created: base + 10)
        try addItem(env, "Memórias Póstumas", domain: "outro.example", state: .emAndamento, created: base + 20)
        let archived = try addItem(env, "Arquivado", domain: "machado.example", created: base + 30)
        try env.library.archive(archived)

        XCTAssertEqual(try env.library.items(filter: .todos, search: "").map(\.titulo),
                       ["Memórias Póstumas", "O Alienista", "Dom Casmurro"])
        XCTAssertEqual(try env.library.items(filter: .emAndamento, search: "").map(\.titulo),
                       ["Memórias Póstumas", "Dom Casmurro"])
        XCTAssertEqual(try env.library.items(filter: .emAndamento, search: "MACHADO").map(\.titulo), ["Dom Casmurro"])
        XCTAssertEqual(try env.library.items(filter: .todos, search: "memorias").map(\.titulo), ["Memórias Póstumas"])
        XCTAssertTrue(try env.library.items(filter: .concluidos, search: "").isEmpty)
        XCTAssertEqual(LibraryFilter.allCases.map(\.title), ["Todos", "Não ouvidos", "Em andamento", "Concluídos"])
    }

    /// Arquivar não apaga; desarquivar volta à Biblioteca (seção 7.4, T19).
    func testArchiveAndUnarchive() throws {
        let env = try DataTestEnvironment()
        let item = try addItem(env, "Dom Casmurro", created: Date())
        try env.library.archive(item)
        XCTAssertTrue(try env.library.activeItems().isEmpty)
        XCTAssertEqual(try env.library.archivedItems().map(\.titulo), ["Dom Casmurro"])
        XCTAssertEqual(item.arquivadoEm, env.clock.now)
        try env.library.unarchive(item)
        XCTAssertEqual(try env.library.activeItems().count, 1)
        XCTAssertNil(item.arquivadoEm)
    }

    /// Critério 8.9: Uso — total, hoje, semana começando no domingo (fuso
    /// local), dias com escuta; gasto por provedor no mês civil e total.
    func testUsageStats() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "America/Sao_Paulo") ?? .current
        // Quarta-feira, 18/11/2026, 15h em São Paulo.
        let now = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 11, day: 18, hour: 15)))
        let day = { (offset: Int) in calendar.date(byAdding: .day, value: offset, to: calendar.startOfDay(for: now)) ?? now }
        let sessions: [(day: Date, seconds: Double)] = [
            (day(0), 600),   // hoje (quarta)
            (day(-3), 300),  // domingo, 15/11: mesma semana
            (day(-4), 1_200), // sábado, 14/11: semana anterior
            (day(-40), 60)   // outubro
        ]
        let spends: [(provedor: Provedor, usd: Double?, credits: Int?, date: Date)] = [
            (.gemini, 0.10, nil, day(-1)),
            (.gemini, 0.05, nil, day(-40)),
            (.elevenlabs, nil, 2_700, day(0))
        ]
        let stats = UsageStats.compute(sessions: sessions, spends: spends,
                                       providers: [.vozIphone, .gemini, .elevenlabs], now: now, calendar: calendar)
        XCTAssertEqual(stats.totalSeconds, 2_160)
        XCTAssertEqual(stats.todaySeconds, 600)
        XCTAssertEqual(stats.weekSeconds, 900)
        XCTAssertEqual(stats.daysWithListening, 4)
        let gemini = try XCTUnwrap(stats.spend.first { $0.provedor == .gemini })
        XCTAssertEqual(gemini.monthUSD, 0.10, accuracy: 0.0001)
        XCTAssertEqual(gemini.totalUSD, 0.15, accuracy: 0.0001)
        XCTAssertEqual(gemini.displayText, "US$ 0,10 no mês · US$ 0,15 no total")
        XCTAssertEqual(stats.spend.first { $0.provedor == .elevenlabs }?.displayText, "2.700 créditos no mês · 2.700 no total")
        XCTAssertEqual(stats.spend.first { $0.provedor == .vozIphone }?.displayText, "Grátis")
        XCTAssertEqual(UsageStats.duration(8_100), "2 h 15 min")
        XCTAssertEqual(UsageStats.duration(900), "15 min")
    }

    /// Critério 8.9: Armazenamento mostra o espaço de `Audio/`, e "Remover
    /// todos os áudios" mantém os textos.
    func testStorageAndRemoveAllAudio() async throws {
        let env = try DataTestEnvironment()
        let item = try addItem(env, "Dom Casmurro", created: Date())
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let generationID = try await env.generations.createGeneration(
            itemID: item.id, request: request, chunks: Chunker.chunk(item.texto, limit: 2_000)
        )
        let chunk = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<Trecho>()).first)
        try await env.generations.skipChunk(chunk.id)
        XCTAssertGreaterThan(env.audio.totalBytes(), 0)
        let withAudio = try await env.generations.itemsWithAudioCount()
        XCTAssertEqual(withAudio, 1)
        _ = generationID

        let removed = try await env.generations.removeAllAudio()

        XCTAssertEqual(removed, 1)
        XCTAssertEqual(env.audio.totalBytes(), 0)
        let check = ModelContext(env.container)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<GeracaoAudio>()), 0)
        XCTAssertEqual(try check.fetch(FetchDescriptor<ItemBiblioteca>()).first?.texto, DataTestEnvironment.sampleText)
    }
}

/// Revisão de item já salvo e "Gerar de novo com outra voz" (T2 → T5, R14).
@MainActor
final class ReviewModesTests: XCTestCase {
    /// Item sem áudio: "Salvar" atualiza o texto do mesmo item; "Criar áudio"
    /// cria a geração dele (sem item novo).
    func testExistingItemSavesTextAndCreatesGeneration() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        let model = ReviewModel(item: item, regenerate: false, keys: NoKeys(),
                                preferences: Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "t-\(UUID())"))))
        model.updateText("Texto revisado.")
        try model.save(using: env.library)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<ItemBiblioteca>()), 1)
        XCTAssertEqual(try env.library.item(id: item.id)?.contagemCaracteres, 15)

        let created = try await model.createAudio(library: env.library, generations: env.generations)
        XCTAssertEqual(created?.item, item.id)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<ItemBiblioteca>()), 1)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<GeracaoAudio>()), 1)
    }

    /// R14: "Gerar de novo" cria a geração de substituição; a antiga fica.
    func testRegenerateCreatesReplacement() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let old = try await env.generations.createGeneration(itemID: item.id, request: request,
                                                             chunks: Chunker.chunk(item.texto, limit: 2_000))
        let model = ReviewModel(item: item, regenerate: true, keys: NoKeys(),
                                preferences: Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "t-\(UUID())"))))
        XCTAssertFalse(model.mode.canEditText)

        let created = try await model.createAudio(library: env.library, generations: env.generations)

        XCTAssertNotEqual(created?.generation, old)
        let item2 = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<ItemBiblioteca>()).first)
        XCTAssertEqual(item2.geracao?.id, old, "a antiga continua até o trecho 0 da nova (R14)")
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<GeracaoAudio>()), 2)
    }
}

/// Achado do verificador: Apagar/Remover áudio durante uma troca de voz (R14)
/// precisa parar também a geração nova, que ainda não está ligada ao item.
@MainActor
final class ReplacementCancellationTests: XCTestCase {
    /// O store acha a troca em andamento do item, além da geração atual.
    func testStoreFindsReplacementInProgress() async throws {
        let env = try DataTestEnvironment()
        let suite = "teste-\(UUID().uuidString)"
        let store = GenerationStore(modelContainer: env.container, audio: env.audio, clock: env.clock,
                                    registry: ReplacementRegistry(suiteName: suite))
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let chunks = Chunker.chunk(item.texto, limit: 2_000)
        let old = try await store.createGeneration(itemID: item.id, request: request, chunks: chunks)
        let new = try await store.createReplacementGeneration(itemID: item.id, request: request, chunks: chunks)

        let ids = try await store.unfinishedGenerations(of: item.id)

        XCTAssertEqual(Set(ids), [old, new])
    }

    /// Apagar o item cancela a troca em andamento: nada continua gerando.
    func testDeleteCancelsReplacement() async throws {
        let services = AppServices(inMemory: true)
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try services.library.save(item)
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let chunks = Chunker.chunk(item.texto, limit: 2_000)
        let old = try await services.generations.createGeneration(itemID: item.id, request: request, chunks: chunks)
        for job in try await services.generations.pendingJobs(old) { try await services.generations.skipChunk(job.id) }
        let new = try await services.generations.createReplacementGeneration(itemID: item.id, request: request, chunks: chunks)

        await services.delete(item.id)

        let remaining = try ModelContext(services.container).fetch(FetchDescriptor<GeracaoAudio>())
        XCTAssertFalse(remaining.contains { $0.id == new }, "a geração nova continuou depois de apagar o item")
        XCTAssertNil(ReplacementRegistry().itemID(forGeneration: new))
    }
}
