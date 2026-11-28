@preconcurrency import AVFoundation

/// Provedor ElevenLabs (seção 13.3): MP3 44,1 kHz 128 kbps (R17), com
/// continuidade entre trechos (R19). Chave só no header `xi-api-key`.
struct ElevenLabsProvider: SpeechProvider {
    /// Máximo de caracteres de contexto do trecho vizinho (R19).
    static let contextLength = 500

    let client: ElevenLabsClient
    let secret: String
    /// Estabilidade e similaridade da T15.
    let stability: Double
    let similarity: Double

    var id: Provedor { .elevenlabs }
    var chunkLimit: Int { Provedor.elevenlabs.chunkLimit }

    /// Valida a chave (tabela 13.4).
    func validateKey(_ key: String) async throws { _ = try await client.checkKey(secret: key) }

    /// Modelos que fazem texto para fala (R16).
    func listModels() async throws -> [VoiceModel] { try await client.listModels(secret: secret) }

    /// Vozes da conta (R16).
    func listVoices(model: String?) async throws -> [Voice] { try await client.listVoices(secret: secret) }

    /// Créditos estimados (R9).
    func estimateCost(characters: Int, model: String?) -> CostEstimate {
        Estimates.custo(caracteres: characters, provedor: .elevenlabs, modelo: model)
    }

    /// Gera o trecho e grava `<saída>.mp3` (R17).
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio {
        let model = context.model ?? ElevenLabsClient.defaultModelID
        let body = try JSONSerialization.data(withJSONObject: Self.requestBody(
            text: text, model: model, previous: context.previousText, next: context.nextText,
            settings: (stability, similarity)
        ))
        // Codifica só o que não pode ir num segmento de caminho (inclusive `/` e `?`).
        var segment = CharacterSet.urlPathAllowed
        segment.remove(charactersIn: "/?")
        let voice = context.voiceID.addingPercentEncoding(withAllowedCharacters: segment) ?? context.voiceID
        let path = "/v1/text-to-speech/\(voice)?output_format=mp3_44100_128"
        let (data, _) = try await client.http.send("POST", path: path, authHeader: ElevenLabsClient.authHeader,
                                                   secret: secret, body: body)
        guard !data.isEmpty else { throw ProviderError.instavel }
        let url = context.outputURLWithoutExtension.appendingPathExtension(FormatoAudio.mp3.rawValue)
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        try data.write(to: url, options: .atomic)
        do {
            let file = try AVAudioFile(forReading: url)
            let duration = Double(file.length) / file.fileFormat.sampleRate
            guard duration > 0 else { throw ProviderError.instavel }
            return SynthesizedAudio(fileURL: url, format: .mp3, durationSeconds: duration)
        } catch {
            try? FileManager.default.removeItem(at: url)
            throw ProviderError.instavel
        }
    }

    /// Diz se o modelo aceita `previous_text`/`next_text` (R19): todos menos
    /// a família v3, que não tem costura entre requisições.
    static func supportsContinuity(_ model: String) -> Bool {
        !model.lowercased().contains("v3")
    }

    /// Corpo da requisição (seção 13.3) com continuidade (R19) e ajustes (T15).
    static func requestBody(text: String, model: String, previous: String?, next: String?,
                            settings: (stability: Double, similarity: Double)) -> [String: Any] {
        var body: [String: Any] = [
            "text": text,
            "model_id": model,
            "voice_settings": ["stability": settings.stability, "similarity_boost": settings.similarity]
        ]
        if supportsContinuity(model) {
            if let previous, !previous.isEmpty { body["previous_text"] = String(previous.suffix(contextLength)) }
            if let next, !next.isEmpty { body["next_text"] = String(next.prefix(contextLength)) }
        }
        return body
    }
}
