import XCTest
@testable import LePraMim

/// Testes de "Adicionar ao Ouvir hoje" (R25).
@MainActor
final class ListenTodayAdderTests: XCTestCase {
    private var suite = ""
    private var defaults: UserDefaults!

    override func setUp() {
        suite = "ouvir-hoje-adder-\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suite)
    }

    override func tearDown() {
        defaults.removePersistentDomain(forName: suite)
    }

    /// Chaves de teste: nenhuma configurada, ou todas.
    private struct Keys: KeyAvailability {
        let all: Bool
        func hasKey(for provedor: Provedor) -> Bool { all }
    }

    /// Item sem áudio com a voz do iPhone como padrão: gera direto e entra na fila.
    func testItemWithoutAudioGeneratesWithIphoneVoice() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Texto", origem: .documento, texto: "Uma frase para ouvir hoje.")
        try env.library.save(item)
        let store = ListenTodayStore(defaults: defaults)
        let adder = ListenTodayAdder(store: store, library: env.library, generations: env.generations,
                                     keys: Keys(all: false), preferences: Preferences(defaults: defaults))

        let outcome = try await adder.add(item.id)
        guard case .generating = outcome else { return XCTFail("deveria gerar: \(String(describing: outcome))") }
        XCTAssertEqual(store.ids, [item.id])
        XCTAssertNotNil(try env.library.item(id: item.id)?.geracao)
    }

    /// Voz padrão paga: pede confirmação (custo) e o item já fica na fila.
    func testPaidDefaultVoiceAsksConfirmation() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Texto", origem: .documento, texto: "Uma frase para ouvir hoje.")
        try env.library.save(item)
        let preferences = Preferences(defaults: defaults)
        preferences.defaultVoice = VoiceSelection(provedor: .gemini, modelo: "gemini-tts", vozId: "Kore", vozNome: "Kore")
        let store = ListenTodayStore(defaults: defaults)
        let adder = ListenTodayAdder(store: store, library: env.library, generations: env.generations,
                                     keys: Keys(all: true), preferences: preferences)

        let outcome = try await adder.add(item.id)
        guard case .confirm(let review) = outcome else { return XCTFail("deveria confirmar") }
        XCTAssertEqual(review.voice.provedor, .gemini)
        XCTAssertEqual(store.ids, [item.id])
        XCTAssertNil(try env.library.item(id: item.id)?.geracao, "nada é gerado sem confirmar")
    }

    /// Item que já tem áudio só entra na fila.
    func testItemWithAudioJustJoins() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Texto", origem: .documento, texto: "Uma frase.")
        try env.library.save(item)
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: "v", vozNome: "Voz",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        _ = try await env.generations.createGeneration(itemID: item.id, request: request,
                                                       chunks: Chunker.chunk(item.texto, limit: 200))
        let store = ListenTodayStore(defaults: defaults)
        let adder = ListenTodayAdder(store: store, library: env.library, generations: env.generations,
                                     keys: Keys(all: false), preferences: Preferences(defaults: defaults))
        guard case .hasAudio = try await adder.add(item.id) else { return XCTFail("já tinha áudio") }
        XCTAssertEqual(store.ids, [item.id])
    }

    /// Achado 8: item cuja geração falhou sem nenhum trecho pronto gera de novo.
    func testFailedGenerationWithoutAudioGeneratesAgain() async throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Texto", origem: .documento, texto: "Uma frase.")
        try env.library.save(item)
        let request = GenerationRequest(provedor: .gemini, modelo: "m", vozId: "Kore", vozNome: "Kore",
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let failedID = try await env.generations.createGeneration(itemID: item.id, request: request,
                                                                  chunks: Chunker.chunk(item.texto, limit: 200))
        try await env.generations.fail(failedID, code: "chave_recusada", message: "x")
        let store = ListenTodayStore(defaults: defaults)
        let adder = ListenTodayAdder(store: store, library: env.library, generations: env.generations,
                                     keys: Keys(all: false), preferences: Preferences(defaults: defaults))
        guard case .generating(let newID) = try await adder.add(item.id) else { return XCTFail("deveria gerar de novo") }
        XCTAssertNotEqual(newID, failedID)
    }
}
