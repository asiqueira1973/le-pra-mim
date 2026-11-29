import SwiftData
import XCTest
@testable import LePraMim

/// Chaves falsas: diz que há chave para os provedores informados.
private struct FakeKeys: KeyAvailability {
    let connected: Set<Provedor>

    /// Verdadeiro para os provedores da lista.
    func hasKey(for provedor: Provedor) -> Bool { connected.contains(provedor) }
}

/// Testes da tela Revisar e salvar (critérios do épico 8.3).
@MainActor
final class ReviewModelTests: XCTestCase {
    private let gemini = VoiceSelection(provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", vozId: "Kore", vozNome: "Kore")

    /// Preferências isoladas para o teste.
    private func preferences() throws -> Preferences {
        Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)")))
    }

    /// Sem chave, a voz inicial é a do iPhone e o custo é "Grátis".
    func testStartsWithIphoneVoiceWithoutKeys() throws {
        let model = ReviewModel(document: DemoContent.domCasmurro, preferences: try preferences())
        XCTAssertEqual(model.voice.provedor, .vozIphone)
        XCTAssertEqual(model.costText, "Grátis")
        XCTAssertEqual(model.subtitle, "\(model.durationText) · exemplo.com.br")
    }

    /// Critério 8.3: a escolha de voz só aceita provedores utilizáveis (voz do
    /// iPhone sempre; os outros só com chave). OpenAI aparece na lista (P1
    /// decidida em 27/11/2026), mas sem chave não é utilizável.
    func testOnlyUsableProvidersCanBeSelected() throws {
        let noKeys = ReviewModel(document: DemoContent.domCasmurro, preferences: try preferences())
        XCTAssertEqual(noKeys.providers.filter(\.usable).map(\.provedor), [.vozIphone])
        XCTAssertEqual(noKeys.providers.map(\.provedor).contains(.openai), FeatureFlags.openAIEnabled)
        XCTAssertFalse(noKeys.providers.first { $0.provedor == .openai }?.usable ?? false)
        noKeys.selectVoice(gemini)
        XCTAssertEqual(noKeys.voice.provedor, .vozIphone)

        let withGemini = ReviewModel(document: DemoContent.domCasmurro, keys: FakeKeys(connected: [.gemini]),
                                     preferences: try preferences())
        withGemini.selectVoice(gemini)
        XCTAssertEqual(withGemini.voice, gemini)
    }

    /// Critério 8.3: duração (R6) e custo (R9) se recalculam ao trocar a voz e
    /// ao editar o texto.
    func testRecalculatesOnVoiceChangeAndTextEdit() throws {
        let clock = FixedClock(now: Date(timeIntervalSince1970: 1_795_000_000))
        let model = ReviewModel(document: DemoContent.domCasmurro, keys: FakeKeys(connected: [.gemini]),
                                preferences: try preferences(), clock: clock)
        XCTAssertEqual(model.costText, "Grátis")
        model.selectVoice(gemini)
        let shortCost = try XCTUnwrap(model.cost.usdMax)
        XCTAssertNotEqual(model.costText, "Grátis")

        model.updateText(String(repeating: "Palavra de teste. ", count: 1_000))
        XCTAssertEqual(model.characterCount, 18_000)
        XCTAssertEqual(model.durationText, "20 min")
        XCTAssertGreaterThan(try XCTUnwrap(model.cost.usdMax), shortCost)
    }

    /// Critério 8.3: "Salvar" cria o item sem geração.
    func testSaveCreatesItemWithoutGeneration() throws {
        let env = try DataTestEnvironment()
        let model = ReviewModel(document: DemoContent.domCasmurro, preferences: try preferences(), clock: env.clock)
        model.updateText(model.document.texto + "\n\nParágrafo acrescentado.")
        let item = try model.save(using: env.library)
        XCTAssertNil(item.geracao)
        XCTAssertEqual(item.contagemCaracteres, model.characterCount)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<GeracaoAudio>()), 0)
    }

    /// R26 (28/11/2026, pedido após teste no aparelho): a voz usada no "Criar
    /// áudio" vira a sugestão do próximo texto.
    func testCreateAudioRemembersVoiceForNextText() async throws {
        let env = try DataTestEnvironment()
        let prefs = try preferences()
        let keys = FakeKeys(connected: [.gemini])
        let leda = VoiceSelection(provedor: .gemini, modelo: "gemini-3.8-flash-lite-tts", vozId: "Leda", vozNome: "Leda")
        let first = ReviewModel(document: DemoContent.domCasmurro, keys: keys, preferences: prefs, clock: env.clock)
        first.selectVoice(leda)
        _ = try await first.createAudio(library: env.library, generations: env.generations)

        let next = ReviewModel(document: DemoContent.domCasmurro, keys: keys, preferences: prefs, clock: env.clock)
        XCTAssertEqual(next.voice, leda)
    }

    /// Critério 8.3: "Criar áudio" cria item + geração pendente com os trechos
    /// da R5 e o custo estimado.
    func testCreateAudioCreatesItemGenerationAndChunks() async throws {
        let env = try DataTestEnvironment()
        let model = ReviewModel(document: DemoContent.domCasmurro, keys: FakeKeys(connected: [.gemini]),
                                preferences: try preferences(), clock: env.clock)
        model.selectVoice(gemini)
        model.updateText(String(repeating: DemoContent.domCasmurro.texto + "\n\n", count: 4))

        let result = try await model.createAudio(library: env.library, generations: env.generations)
        let created = try XCTUnwrap(result)

        let check = ModelContext(env.container)
        let generation = try XCTUnwrap(try check.fetch(FetchDescriptor<GeracaoAudio>()).first)
        XCTAssertEqual(generation.id, created.generation)
        XCTAssertEqual(generation.item?.id, created.item)
        XCTAssertEqual(generation.status, .pendente)
        XCTAssertEqual(generation.provedor, .gemini)
        XCTAssertEqual(generation.modelo, "gemini-3.8-flash-lite-tts")
        XCTAssertEqual(generation.vozId, "Kore")
        XCTAssertEqual(generation.custoEstimadoMin, model.cost.usdMin)
        let expected = Chunker.chunk(try XCTUnwrap(generation.item?.texto), limit: Provedor.gemini.chunkLimit)
        XCTAssertEqual(generation.totalTrechos, expected.count)
        XCTAssertEqual(try check.fetchCount(FetchDescriptor<Trecho>()), expected.count)
    }

    /// Critério 8.3 / R2: A-CUSTO só com provedor pago acima de 30.000 caracteres.
    func testLongTextWarningOnlyForPaidProviderAboveLimit() throws {
        let model = ReviewModel(document: DemoContent.domCasmurro, keys: FakeKeys(connected: [.gemini]),
                                preferences: try preferences())
        model.updateText(String(repeating: "a", count: 30_001))
        XCTAssertFalse(model.needsLongTextWarning, "voz do iPhone é grátis: sem aviso")
        model.selectVoice(gemini)
        XCTAssertTrue(model.needsLongTextWarning)
        XCTAssertTrue(model.longTextWarningMessage.hasPrefix("Este texto é longo e deve custar cerca de US$ "))
        XCTAssertTrue(model.longTextWarningMessage.hasSuffix(". Quer criar o áudio mesmo assim?"))
        model.updateText(String(repeating: "a", count: 30_000))
        XCTAssertFalse(model.needsLongTextWarning)
    }

    /// Texto só com espaços não pode ser salvo (R2).
    func testCannotSaveEmptyText() throws {
        let model = ReviewModel(document: DemoContent.domCasmurro, preferences: try preferences())
        model.updateText("  \n ")
        XCTAssertFalse(model.canSave)
    }
}

/// Criador de geração que sempre falha, para provar o desfazer de "Criar áudio".
private struct FailingGenerations: GenerationCreating {
    /// Sempre lança erro.
    func createGeneration(itemID: UUID, request: GenerationRequest, chunks: [ChunkDraft]) async throws -> UUID {
        throw GenerationStoreError.itemNaoEncontrado
    }

    /// Sempre lança erro.
    func createReplacementGeneration(itemID: UUID, request: GenerationRequest, chunks: [ChunkDraft]) async throws -> UUID {
        throw GenerationStoreError.itemNaoEncontrado
    }
}

/// Testes de robustez de "Criar áudio" (achados do verificador no 8.3).
@MainActor
final class ReviewCreateAudioTests: XCTestCase {
    /// Se a geração não puder ser criada, o item recém-salvo é desfeito: nada
    /// de item sem geração na biblioteca.
    func testFailedGenerationRollsBackItem() async throws {
        let env = try DataTestEnvironment()
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)"))
        let model = ReviewModel(document: DemoContent.domCasmurro, preferences: Preferences(defaults: defaults), clock: env.clock)
        do {
            _ = try await model.createAudio(library: env.library, generations: FailingGenerations())
            XCTFail("Deveria falhar")
        } catch {}
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<ItemBiblioteca>()), 0)
        XCTAssertFalse(model.isCreatingAudio)
    }

    /// Dois toques seguidos em "Criar áudio" criam um item só.
    func testDoubleTapCreatesSingleItem() async throws {
        let env = try DataTestEnvironment()
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)"))
        let model = ReviewModel(document: DemoContent.domCasmurro, preferences: Preferences(defaults: defaults), clock: env.clock)
        let generations = env.generations
        let library = env.library
        let first = Task { try? await model.createAudio(library: library, generations: generations) }
        let second = Task { try? await model.createAudio(library: library, generations: generations) }
        let results = [await first.value, await second.value]
        XCTAssertEqual(results.compactMap { $0 }.count, 1)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<ItemBiblioteca>()), 1)
    }
}
