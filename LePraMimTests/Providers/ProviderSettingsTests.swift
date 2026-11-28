import Security
import XCTest
@testable import LePraMim

/// Testes do Keychain, do catálogo e da configuração de provedor (critérios do
/// épico 8.5). A "chave" é um texto de teste; nada vai para a rede.
@MainActor
final class ProviderSettingsTests: XCTestCase {
    private let testSecret = "chave-de-teste-a1B2"
    private let keychain = KeychainStore()
    /// Pasta do cache e suíte de preferências do último `makeModel`.
    private var catalogFolder = URL(fileURLWithPath: "/")
    private var suite = UserDefaults.standard

    /// Limpa o Keychain dos provedores antes e depois de cada teste.
    override func setUp() async throws {
        Provedor.allCases.forEach { keychain.delete(for: $0) }
    }

    /// Limpa o Keychain no fim.
    override func tearDown() async throws {
        Provedor.allCases.forEach { keychain.delete(for: $0) }
    }

    /// Monta o modelo da T13 com rede falsa, cache e preferências isolados.
    private func makeModel(_ provedor: Provedor = .gemini, clock: any AppClock = SystemClock(),
                           handler: @escaping @Sendable (URLRequest) -> FakeURLProtocol.Stub) throws
        -> (ProviderSettingsModel, Preferences, ProviderCatalog) {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)"))
        suite = defaults
        let preferences = Preferences(defaults: defaults)
        catalogFolder = try ImportFixtures.temporaryFolder()
        let catalog = ProviderCatalog(folder: catalogFolder, clock: clock)
        let directory = ProviderDirectory(configuration: FakeURLProtocol.configuration(handler))
        let model = ProviderSettingsModel(provedor: provedor, keychain: keychain, catalog: catalog,
                                          directory: directory, preferences: preferences)
        return (model, preferences, catalog)
    }

    /// Resposta de modelos do Gemini usada nos testes.
    nonisolated private static let geminiModels = #"""
    {"models":[{"name":"models/gemini-3.8-flash-tts","displayName":"Gemini 3.8 Flash TTS"},
               {"name":"models/gemini-3.8-flash-lite-tts","displayName":"Gemini 3.8 Flash-Lite TTS"}]}
    """#

    /// Critério 8.5: chave inválida mostra E7 e não é gravada.
    func testInvalidKeyIsNotSaved() async throws {
        let (model, _, _) = try makeModel { _ in .init(status: 401) }
        let connected = await model.connect(secret: testSecret)
        XCTAssertFalse(connected)
        XCTAssertFalse(keychain.hasKey(for: .gemini))
        XCTAssertEqual(model.errorMessage, "A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini.")
        XCTAssertNil(model.maskedKey)
    }

    /// Critério 8.5: chave válida fica só no Keychain, com o atributo
    /// `AfterFirstUnlockThisDeviceOnly`, e a tela mostra só os 4 últimos.
    /// Modelo e voz padrão vêm do catálogo (R16).
    func testValidKeyGoesOnlyToKeychainMasked() async throws {
        let (model, preferences, _) = try makeModel { _ in .init(body: json(Self.geminiModels)) }
        let connected = await model.connect(secret: "  " + testSecret + "\n")
        XCTAssertTrue(connected)
        XCTAssertEqual(keychain.read(for: .gemini), testSecret)
        XCTAssertEqual(keychain.accessibility(for: .gemini), kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly as String)
        XCTAssertEqual(model.maskedKey, "••••a1B2")
        XCTAssertEqual(model.statusText, "Conectado")
        XCTAssertEqual(model.config.modelID, "gemini-3.8-flash-lite-tts")
        XCTAssertEqual(model.config.voiceID, "Kore")

        // A chave não está no arquivo do cache nem nas preferências gravadas.
        let cacheFiles = try FileManager.default.contentsOfDirectory(at: catalogFolder, includingPropertiesForKeys: nil)
        XCTAssertFalse(cacheFiles.isEmpty)
        for file in cacheFiles {
            let raw = try String(contentsOf: file, encoding: .utf8)
            XCTAssertFalse(raw.contains(testSecret), "chave no cache \(file.lastPathComponent)")
        }
        XCTAssertNil(preferences.defaultVoice)
        let stored = suite.dictionaryRepresentation().description
        XCTAssertTrue(stored.contains("configProvedor.gemini"), "a suíte certa foi gravada")
        XCTAssertFalse(stored.contains(testSecret))
    }

    /// Critério 8.5: remover a chave apaga do Keychain e, se o provedor era o
    /// padrão, o padrão volta para a voz do iPhone.
    func testRemoveKeyResetsDefaultToIphone() async throws {
        let (model, preferences, _) = try makeModel { _ in .init(body: json(Self.geminiModels)) }
        _ = await model.connect(secret: testSecret)
        preferences.defaultVoice = try XCTUnwrap(model.selection)
        XCTAssertEqual(preferences.defaultVoice?.provedor, .gemini)

        model.removeKey()

        XCTAssertFalse(keychain.hasKey(for: .gemini))
        XCTAssertNil(preferences.defaultVoice)
        let voice = ProviderAvailability.initialVoice(preferences: preferences, keys: keychain, language: nil)
        XCTAssertEqual(voice.provedor, .vozIphone)
    }

    /// Critério 8.5: catálogo em cache por 24 h; sem rede, usa o cache e mostra
    /// "Lista salva em <data>".
    func testCatalogCacheAndOfflineNote() async throws {
        let start = Date(timeIntervalSince1970: 1_795_000_000)
        let folder = try ImportFixtures.temporaryFolder()
        let fresh = CatalogSnapshot(models: [VoiceModel(id: "m", name: "m")], voices: [], credits: nil, savedAt: start)

        let catalog = ProviderCatalog(folder: folder, clock: FixedClock(now: start))
        let first = try await catalog.load(.gemini) { _ in fresh }
        XCTAssertFalse(first.isOffline)

        // Dentro de 24 h, não vai à API.
        let soon = ProviderCatalog(folder: folder, clock: FixedClock(now: start + 23 * 3600))
        let cached = try await soon.load(.gemini) { _ in XCTFail("Não deveria buscar"); throw ProviderError.instavel }
        XCTAssertEqual(cached.snapshot, fresh)

        // Depois de 24 h e sem rede: cache marcado como offline.
        let later = ProviderCatalog(folder: folder, clock: FixedClock(now: start + 25 * 3600))
        let offline = try await later.load(.gemini) { _ in throw ProviderError.semConexao }
        XCTAssertTrue(offline.isOffline)
        XCTAssertEqual(offline.snapshot.savedAt, start)

        // Chave recusada não cai no cache: o erro aparece.
        do {
            _ = try await later.load(.gemini) { _ in throw ProviderError.chaveRecusada(.gemini) }
            XCTFail("Deveria lançar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .chaveRecusada(.gemini))
        }
    }

    /// Critério 8.5: sem rede, a T13 usa o cache e mostra "Lista salva em <data>".
    func testOfflineNoteText() async throws {
        let savedAt = Date(timeIntervalSince1970: 1_795_000_000)
        let folder = try ImportFixtures.temporaryFolder()
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)"))
        let preferences = Preferences(defaults: defaults)

        let online = ProviderSettingsModel(
            provedor: .gemini, keychain: keychain, catalog: ProviderCatalog(folder: folder, clock: FixedClock(now: savedAt)),
            directory: ProviderDirectory(configuration: FakeURLProtocol.configuration { _ in .init(body: json(Self.geminiModels)) }),
            preferences: preferences
        )
        _ = await online.connect(secret: testSecret)
        XCTAssertNil(online.offlineNote)

        let offline = ProviderSettingsModel(
            provedor: .gemini, keychain: keychain,
            catalog: ProviderCatalog(folder: folder, clock: FixedClock(now: savedAt + 2 * 24 * 3600)),
            directory: ProviderDirectory(configuration: FakeURLProtocol.configuration { _ in
                .init(error: URLError(.notConnectedToInternet))
            }),
            preferences: preferences
        )
        await offline.refresh()
        XCTAssertEqual(offline.offlineNote, "Lista salva em \(savedAt.formatted(date: .numeric, time: .omitted))")
        XCTAssertEqual(offline.models.count, 2)
    }

    /// Critério 8.5: a ElevenLabs mostra o saldo na T13.
    func testElevenLabsShowsCredits() async throws {
        let (model, _, _) = try makeModel(.elevenlabs) { request in
            switch request.url?.path() {
            case "/v1/user/subscription":
                return .init(body: json(#"{"character_count":58800,"character_limit":100000}"#))
            case "/v1/models":
                return .init(body: json(#"[{"model_id":"eleven_multilingual_v2","name":"Multilingual v2","can_do_text_to_speech":true}]"#))
            default:
                return .init(body: json(#"{"voices":[{"voice_id":"v1","name":"Bento"}],"has_more":false}"#))
            }
        }
        _ = await model.connect(secret: testSecret)
        XCTAssertEqual(model.creditsText, "Créditos: 41.200 de 100.000")
        XCTAssertEqual(model.config.modelID, "eleven_multilingual_v2")
        XCTAssertEqual(model.selection?.vozNome, "Bento")
    }

    /// Com chave conectada, o provedor passa a ser utilizável na T6 (critério 8.3).
    func testConnectedProviderBecomesUsable() async throws {
        let (model, _, _) = try makeModel { _ in .init(body: json(Self.geminiModels)) }
        XCTAssertFalse(ProviderAvailability.isUsable(.gemini, keys: keychain))
        _ = await model.connect(secret: testSecret)
        XCTAssertTrue(ProviderAvailability.isUsable(.gemini, keys: keychain))
    }

    /// "Restaurar padrão" (T15) volta estilo, estabilidade e similaridade.
    func testRestoreAdvancedDefaults() throws {
        var config = ProviderConfig(styleInstructions: "Tom calmo", stability: 0.1, similarity: 0.2)
        config.restoreAdvancedDefaults()
        XCTAssertEqual(config, ProviderConfig())
    }

    /// Máscara: "••••" + 4 últimos caracteres.
    func testMask() {
        XCTAssertEqual(KeychainStore.mask("qualquer-coisa-XyZ9"), "••••XyZ9")
        XCTAssertEqual(KeychainStore.service(for: .gemini), "lepramim.gemini")
    }
}
