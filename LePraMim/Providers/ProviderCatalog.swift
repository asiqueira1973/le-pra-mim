import Foundation

/// Modelos e vozes de um provedor, com a data em que vieram da API (R16).
/// Nunca contém a chave (seção 20.2).
struct CatalogSnapshot: Sendable, Equatable, Codable {
    let models: [VoiceModel]
    let voices: [Voice]
    /// Saldo da ElevenLabs no momento da consulta; nulo nos outros provedores.
    let credits: ElevenLabsCredits?
    let savedAt: Date
}

/// Resultado de uma consulta ao catálogo.
struct CatalogResult: Sendable, Equatable {
    let snapshot: CatalogSnapshot
    /// Veio do cache porque a API não respondeu (sem rede): a tela mostra
    /// "Lista salva em <data>" (critério 8.5).
    let isOffline: Bool
}

/// Cache de 24 h por provedor, em arquivo JSON no App Group (R16).
struct ProviderCatalog: Sendable {
    /// Validade do cache (R16).
    static let maxAge: TimeInterval = 24 * 60 * 60

    private let folder: URL
    private let clock: any AppClock

    /// Pasta `Catalog/` do App Group (ou temporária, nos testes).
    init(folder: URL = AppGroup.containerURL().appending(path: "Catalog", directoryHint: .isDirectory),
         clock: any AppClock = SystemClock()) {
        self.folder = folder
        self.clock = clock
    }

    /// O que está salvo para o provedor, se houver.
    func cached(_ provedor: Provedor) -> CatalogSnapshot? {
        guard let data = try? Data(contentsOf: file(provedor)) else { return nil }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return try? decoder.decode(CatalogSnapshot.self, from: data)
    }

    /// Devolve o catálogo: do cache se tiver menos de 24 h (e não for pedido
    /// para atualizar); senão busca na API e salva. Se a busca falhar sem
    /// rede ou por instabilidade e houver cache, devolve o cache marcado como
    /// "offline" (critério 8.5).
    /// - Parameter fetch: busca na API; recebe a data de agora para carimbar.
    /// - Throws: o erro da busca quando não há cache (ou é chave recusada).
    func load(_ provedor: Provedor, forceRefresh: Bool = false,
              fetch: @Sendable (Date) async throws -> CatalogSnapshot) async throws -> CatalogResult {
        let now = clock.now
        if !forceRefresh, let cached = cached(provedor), now.timeIntervalSince(cached.savedAt) < Self.maxAge {
            return CatalogResult(snapshot: cached, isOffline: false)
        }
        do {
            let fresh = try await fetch(now)
            try save(fresh, for: provedor)
            return CatalogResult(snapshot: fresh, isOffline: false)
        } catch let error as ProviderError where error == .semConexao || error == .instavel {
            if let cached = cached(provedor) { return CatalogResult(snapshot: cached, isOffline: true) }
            throw error
        }
    }

    /// Apaga o cache do provedor (ao remover a chave).
    func clear(_ provedor: Provedor) {
        try? FileManager.default.removeItem(at: file(provedor))
    }

    /// Grava o catálogo em JSON.
    private func save(_ snapshot: CatalogSnapshot, for provedor: Provedor) throws {
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        try encoder.encode(snapshot).write(to: file(provedor), options: .atomic)
    }

    /// Arquivo do provedor: `Catalog/<provedor>.json`.
    private func file(_ provedor: Provedor) -> URL {
        folder.appending(path: "\(provedor.rawValue).json")
    }
}

/// Busca o catálogo de cada provedor nas APIs (R16).
struct ProviderDirectory: Sendable {
    let gemini: GeminiClient
    let elevenLabs: ElevenLabsClient
    let openAI: OpenAIClient

    /// Cria os clientes com a configuração de rede informada.
    init(configuration: @autoclosure () -> URLSessionConfiguration = .ephemeral) {
        gemini = GeminiClient(configuration: configuration())
        elevenLabs = ElevenLabsClient(configuration: configuration())
        openAI = OpenAIClient(configuration: configuration())
    }

    /// Valida a chave com a chamada da tabela 13.4.
    /// - Throws: `ProviderError.chaveRecusada` (E7) se a chave for recusada.
    func validate(_ provedor: Provedor, secret: String) async throws {
        switch provedor {
        case .gemini: try await gemini.validateKey(secret)
        case .elevenlabs: _ = try await elevenLabs.checkKey(secret: secret)
        case .openai: try await openAI.validateKey(secret)
        case .vozIphone: break
        }
    }

    /// Busca modelos, vozes (e saldo, na ElevenLabs) carimbando a data.
    func fetch(_ provedor: Provedor, secret: String, at date: Date) async throws -> CatalogSnapshot {
        switch provedor {
        case .gemini:
            let models = try await gemini.listModels(secret: secret)
            return CatalogSnapshot(models: models, voices: GeminiVoices.voices, credits: nil, savedAt: date)
        case .elevenlabs:
            async let models = elevenLabs.listModels(secret: secret)
            async let voices = elevenLabs.listVoices(secret: secret)
            async let credits = elevenLabs.checkKey(secret: secret)
            return try await CatalogSnapshot(models: models, voices: voices, credits: credits, savedAt: date)
        case .openai:
            let models = try await openAI.listModels(secret: secret)
            return CatalogSnapshot(models: models, voices: OpenAIVoices.voices, credits: nil, savedAt: date)
        case .vozIphone:
            return CatalogSnapshot(models: [], voices: [], credits: nil, savedAt: date)
        }
    }

    /// Modelo padrão de cada provedor (R16).
    static func defaultModel(_ provedor: Provedor, from models: [VoiceModel]) -> VoiceModel? {
        switch provedor {
        case .gemini: GeminiClient.defaultModel(from: models)
        case .elevenlabs: ElevenLabsClient.defaultModel(from: models)
        case .openai: OpenAIClient.defaultModel(from: models)
        case .vozIphone: models.first
        }
    }

    /// Voz padrão (R16): Gemini Kore; OpenAI marin; ElevenLabs a primeira da conta.
    static func defaultVoice(_ provedor: Provedor, from voices: [Voice]) -> Voice? {
        switch provedor {
        case .gemini: voices.first { $0.id == GeminiVoices.defaultVoice } ?? voices.first
        case .openai: voices.first { $0.id == OpenAIVoices.defaultVoice } ?? voices.first
        case .elevenlabs, .vozIphone: voices.first
        }
    }
}
