import Foundation

/// Saldo de créditos da conta ElevenLabs (seção 13.3).
struct ElevenLabsCredits: Sendable, Equatable, Codable {
    /// Caracteres já usados no período (`character_count`).
    let used: Int
    /// Limite do período (`character_limit`).
    let limit: Int

    /// Créditos que sobram.
    var remaining: Int { max(0, limit - used) }

    /// Texto da linha da T13: "Créditos: 41.200 de 100.000".
    var displayText: String {
        "Créditos: \(Estimates.inteiro(remaining)) de \(Estimates.inteiro(limit))"
    }
}

/// Chamadas de configuração à API da ElevenLabs (seções 13.3 e 13.4):
/// validação e saldo, modelos e vozes da conta. A síntese entra no
/// `ElevenLabsProvider` (épico 8.6). Chave só no header `xi-api-key`.
struct ElevenLabsClient: Sendable {
    /// Host oficial (seção 4).
    static let host = "api.elevenlabs.io"
    /// Header da chave.
    static let authHeader = "xi-api-key"
    /// Modelo padrão (R16).
    static let defaultModelID = "eleven_multilingual_v2"

    let http: ProviderHTTP

    /// Cria o cliente; testes passam uma configuração com `URLProtocol` falso.
    init(configuration: URLSessionConfiguration = .ephemeral) {
        http = ProviderHTTP(provedor: .elevenlabs, host: Self.host, configuration: configuration)
    }

    /// Valida a chave e devolve o saldo com `GET /v1/user/subscription` (tabela 13.4).
    /// - Throws: `ProviderError.chaveRecusada` (E7) em 401/403.
    func credits(secret: String) async throws -> ElevenLabsCredits {
        let (data, _) = try await http.send(path: "/v1/user/subscription", authHeader: Self.authHeader, secret: secret)
        return try Self.decodeCredits(data)
    }

    /// Lê o saldo da resposta de `/v1/user/subscription`.
    private static func decodeCredits(_ data: Data) throws -> ElevenLabsCredits {
        guard let subscription = try? JSONDecoder().decode(Subscription.self, from: data) else {
            throw ProviderError.respostaInvalida
        }
        return ElevenLabsCredits(used: subscription.characterCount, limit: subscription.characterLimit)
    }

    /// Valida a chave e devolve o saldo, se a chave puder lê-lo. Chaves da
    /// ElevenLabs têm permissões por área; sem "User → Read" o saldo responde
    /// 401 `missing_permissions`, mas a chave é válida: aceita sem saldo.
    /// - Throws: `ProviderError.chaveRecusada` (E7) se a chave for inválida.
    func checkKey(secret: String) async throws -> ElevenLabsCredits? {
        let (data, response) = try await http.sendUnchecked(path: "/v1/user/subscription",
                                                            authHeader: Self.authHeader, secret: secret)
        if response.statusCode == 401, Self.isMissingPermission(data) { return nil }
        if let error = ProviderHTTP.error(for: response, body: data, provedor: .elevenlabs) { throw error }
        return try Self.decodeCredits(data)
    }

    /// O 401 veio por falta de permissão da chave, não por chave inválida.
    static func isMissingPermission(_ data: Data) -> Bool {
        struct Body: Decodable {
            struct Detail: Decodable { let status: String? }
            let detail: Detail?
        }
        return (try? JSONDecoder().decode(Body.self, from: data))?.detail?.status == "missing_permissions"
    }

    /// Modelos que fazem texto para fala (`can_do_text_to_speech = true`, R16).
    func listModels(secret: String) async throws -> [VoiceModel] {
        let (data, _) = try await http.send(path: "/v1/models", authHeader: Self.authHeader, secret: secret)
        guard let models = try? JSONDecoder().decode([Model].self, from: data) else { throw ProviderError.respostaInvalida }
        return models.filter { $0.canDoTextToSpeech ?? false }.map { VoiceModel(id: $0.modelId, name: $0.name ?? $0.modelId) }
    }

    /// Vozes da conta (`GET /v2/voices`, paginado), incluindo as clonadas que a
    /// pessoa já tiver (seção 3, "Fora": o app não cria vozes).
    func listVoices(secret: String) async throws -> [Voice] {
        var voices: [Voice] = []
        var token: String?
        repeat {
            var path = "/v2/voices?page_size=100"
            if let encoded = token?.addingPercentEncoding(withAllowedCharacters: .alphanumerics) {
                path += "&next_page_token=\(encoded)"
            }
            let (data, _) = try await http.send(path: path, authHeader: Self.authHeader, secret: secret)
            guard let page = try? JSONDecoder().decode(VoicesPage.self, from: data) else { throw ProviderError.respostaInvalida }
            voices += page.voices.map { Voice(id: $0.voiceId, name: $0.name, language: nil) }
            token = page.hasMore == true ? page.nextPageToken : nil
        } while token != nil
        return voices
    }

    /// Modelo padrão: `eleven_multilingual_v2` se existir; senão o primeiro.
    static func defaultModel(from models: [VoiceModel]) -> VoiceModel? {
        models.first { $0.id == defaultModelID } ?? models.first
    }

    /// Resposta de `/v1/user/subscription`.
    private struct Subscription: Decodable {
        let characterCount: Int
        let characterLimit: Int

        enum CodingKeys: String, CodingKey {
            case characterCount = "character_count"
            case characterLimit = "character_limit"
        }
    }

    /// Um modelo de `/v1/models`.
    private struct Model: Decodable {
        let modelId: String
        let name: String?
        let canDoTextToSpeech: Bool?

        enum CodingKeys: String, CodingKey {
            case modelId = "model_id"
            case name
            case canDoTextToSpeech = "can_do_text_to_speech"
        }
    }

    /// Uma página de `/v2/voices`.
    private struct VoicesPage: Decodable {
        struct Item: Decodable {
            let voiceId: String
            let name: String

            enum CodingKeys: String, CodingKey {
                case voiceId = "voice_id"
                case name
            }
        }

        let voices: [Item]
        let hasMore: Bool?
        let nextPageToken: String?

        enum CodingKeys: String, CodingKey {
            case voices
            case hasMore = "has_more"
            case nextPageToken = "next_page_token"
        }
    }
}
