@preconcurrency import AVFoundation

/// As 13 vozes do endpoint de fala da OpenAI, conferidas na documentação em
/// 27/11/2026. A API não lista vozes.
enum OpenAIVoices {
    /// Voz padrão (R16).
    static let defaultVoice = "marin"

    /// Nomes na ordem da documentação.
    static let all = ["alloy", "ash", "ballad", "coral", "echo", "fable", "nova", "onyx", "sage", "shimmer", "verse",
                      "marin", "cedar"]

    /// As vozes como `Voice`, com o nome capitalizado.
    static var voices: [Voice] {
        all.map { Voice(id: $0, name: $0.capitalized, language: nil) }
    }
}

/// Chamadas de configuração à API da OpenAI (seções 13.1 e 13.4). Chave só no
/// header `Authorization: Bearer` (seção 20.2).
struct OpenAIClient: Sendable {
    /// Host oficial (seção 4).
    static let host = "api.openai.com"
    static let authHeader = "Authorization"
    static let authPrefix = "Bearer "
    /// Modelo padrão (P1, decisão de 27/11/2026).
    static let defaultModelID = "gpt-4o-mini-tts"

    let http: ProviderHTTP

    /// Cria o cliente; testes passam uma configuração com `URLProtocol` falso.
    init(configuration: URLSessionConfiguration = .ephemeral) {
        http = ProviderHTTP(provedor: .openai, host: Self.host, configuration: configuration)
    }

    /// Valida a chave com `GET /v1/models` (tabela 13.4).
    func validateKey(_ secret: String) async throws {
        _ = try await models(secret: secret)
    }

    /// Modelos da conta aceitos pelo `/v1/audio/speech`: os que têm `tts` no
    /// id (P1). Ordem alfabética.
    func listModels(secret: String) async throws -> [VoiceModel] {
        try await models(secret: secret)
            .filter { $0.lowercased().contains("tts") }
            .sorted()
            .map { VoiceModel(id: $0, name: $0) }
    }

    /// Modelo padrão: `gpt-4o-mini-tts` se existir; senão o primeiro.
    static func defaultModel(from models: [VoiceModel]) -> VoiceModel? {
        models.first { $0.id == defaultModelID } ?? models.first
    }

    /// Todos os ids de `GET /v1/models`.
    private func models(secret: String) async throws -> [String] {
        let (data, _) = try await http.send(path: "/v1/models", authHeader: Self.authHeader, secret: secret,
                                            authPrefix: Self.authPrefix)
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let items = json["data"] as? [[String: Any]] else { throw ProviderError.respostaInvalida }
        return items.compactMap { $0["id"] as? String }
    }
}

/// Provedor OpenAI (seção 13.1): `/v1/audio/speech` com `response_format: aac`
/// (R17). O AAC recebido (ADTS) é regravado como `.m4a` AAC 64 kbps mono.
struct OpenAIProvider: SpeechProvider {
    let client: OpenAIClient
    let secret: String
    /// Instruções de estilo da T15 (vazio = nenhuma).
    let styleInstructions: String

    var id: Provedor { .openai }
    var chunkLimit: Int { Provedor.openai.chunkLimit }

    /// Valida a chave (tabela 13.4).
    func validateKey(_ key: String) async throws { try await client.validateKey(key) }

    /// Modelos `tts` da conta (P1).
    func listModels() async throws -> [VoiceModel] { try await client.listModels(secret: secret) }

    /// As 13 vozes.
    func listVoices(model: String?) async throws -> [Voice] { OpenAIVoices.voices }

    /// Custo estimado (R9).
    func estimateCost(characters: Int, model: String?) -> CostEstimate {
        Estimates.custo(caracteres: characters, provedor: .openai, modelo: model)
    }

    /// Gera o trecho e grava `<saída>.m4a`.
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio {
        let body = try JSONSerialization.data(withJSONObject: Self.requestBody(
            text: text, model: context.model ?? OpenAIClient.defaultModelID, voice: context.voiceID, style: styleInstructions
        ))
        let (data, _) = try await client.http.send("POST", path: "/v1/audio/speech", authHeader: OpenAIClient.authHeader,
                                                   secret: secret, authPrefix: OpenAIClient.authPrefix, body: body)
        guard !data.isEmpty else { throw ProviderError.instavel }
        let raw = context.outputURLWithoutExtension.appendingPathExtension("aac")
        let url = context.outputURLWithoutExtension.appendingPathExtension(FormatoAudio.m4a.rawValue)
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try data.write(to: raw, options: .atomic)
        defer { try? FileManager.default.removeItem(at: raw) }
        let duration = try Self.remux(raw, to: url)
        return SynthesizedAudio(fileURL: url, format: .m4a, durationSeconds: duration)
    }

    /// Corpo da requisição (seção 13.1); `instructions` só se houver estilo.
    static func requestBody(text: String, model: String, voice: String, style: String) -> [String: Any] {
        var body: [String: Any] = ["model": model, "input": text, "voice": voice, "response_format": "aac"]
        let trimmed = style.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty { body["instructions"] = trimmed }
        return body
    }

    /// Lê o AAC recebido e regrava como `.m4a` AAC 64 kbps mono (R17).
    /// - Throws: `ProviderError.instavel` se o arquivo não tiver áudio legível.
    static func remux(_ source: URL, to destination: URL) throws -> Double {
        do {
            let input = try AVAudioFile(forReading: source)
            let writer = AudioFileWriter(url: destination)
            let capacity: AVAudioFrameCount = 16_384
            while input.framePosition < input.length {
                guard let buffer = AVAudioPCMBuffer(pcmFormat: input.processingFormat, frameCapacity: capacity) else { break }
                try input.read(into: buffer)
                if buffer.frameLength == 0 { break }
                try writer.append(buffer)
            }
            return try writer.finish()
        } catch {
            try? FileManager.default.removeItem(at: destination)
            throw ProviderError.instavel
        }
    }
}
