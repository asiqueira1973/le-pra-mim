import Foundation

/// Chamadas de configuração à Gemini API (seções 13.2 e 13.4): validação da
/// chave e lista de modelos. A síntese entra no `GeminiProvider` (épico 8.6).
/// A chave vai sempre no header `x-goog-api-key`, nunca na URL (seção 20.2).
struct GeminiClient: Sendable {
    /// Host oficial (seção 4).
    static let host = "generativelanguage.googleapis.com"
    /// Header da chave.
    static let authHeader = "x-goog-api-key"

    let http: ProviderHTTP

    /// Cria o cliente; testes passam uma configuração com `URLProtocol` falso.
    init(configuration: URLSessionConfiguration = .ephemeral) {
        http = ProviderHTTP(provedor: .gemini, host: Self.host, configuration: configuration)
    }

    /// Valida a chave com `GET /v1beta/models?pageSize=1` (tabela 13.4).
    /// - Throws: `ProviderError.chaveRecusada` (E7) em 401/403.
    func validateKey(_ secret: String) async throws {
        _ = try await http.send(path: "/v1beta/models?pageSize=1", authHeader: Self.authHeader, secret: secret)
    }

    /// Lista os modelos de TTS: todos os da conta (paginados) cujo nome contém
    /// `tts` (PV2, R16). O id fica sem o prefixo `models/`.
    func listModels(secret: String) async throws -> [VoiceModel] {
        var models: [VoiceModel] = []
        var pageToken: String?
        repeat {
            var path = "/v1beta/models?pageSize=1000"
            if let token = pageToken?.addingPercentEncoding(withAllowedCharacters: .alphanumerics) {
                path += "&pageToken=\(token)"
            }
            let (data, _) = try await http.send(path: path, authHeader: Self.authHeader, secret: secret)
            guard let page = try? JSONDecoder().decode(ModelsPage.self, from: data) else { throw ProviderError.respostaInvalida }
            models += (page.models ?? []).compactMap { model in
                let id = model.name.hasPrefix("models/") ? String(model.name.dropFirst(7)) : model.name
                guard id.lowercased().contains("tts") else { return nil }
                return VoiceModel(id: id, name: model.displayName ?? id)
            }
            pageToken = page.nextPageToken?.isEmpty == false ? page.nextPageToken : nil
        } while pageToken != nil
        return models
    }

    /// Modelo padrão (R16, decisão de 27/11/2026): o "flash-lite" de versão mais
    /// alta; na falta dele, o "flash" de versão mais alta; senão o primeiro.
    static func defaultModel(from models: [VoiceModel]) -> VoiceModel? {
        let lite = models.filter { $0.id.contains("flash-lite") }
        let flash = models.filter { $0.id.contains("flash") && !$0.id.contains("flash-lite") }
        let pool = !lite.isEmpty ? lite : (!flash.isEmpty ? flash : models)
        return pool.max { version($0.id).lexicographicallyPrecedes(version($1.id)) }
    }

    /// Versão numérica do id (`gemini-3.8-flash-tts` → [3, 8]); modelo estável
    /// vence a prévia da mesma versão.
    static func version(_ id: String) -> [Int] {
        guard let range = id.range(of: #"\d+(\.\d+)*"#, options: .regularExpression) else { return [0] }
        let numbers = id[range].split(separator: ".").compactMap { Int($0) }
        return numbers + [id.contains("preview") ? 0 : 1]
    }

    /// Uma página de `GET /v1beta/models`.
    private struct ModelsPage: Decodable {
        struct Model: Decodable {
            let name: String
            let displayName: String?
        }

        let models: [Model]?
        let nextPageToken: String?
    }
}
