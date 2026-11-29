import Foundation

/// Provedor Google Gemini (seção 13.2): `generateContent` com saída de áudio.
/// A chave vai só no header `x-goog-api-key` (seção 20.2). Não repete por
/// conta própria: quem chama aplica a `RetryPolicy` (R8).
struct GeminiProvider: SpeechProvider {
    let client: GeminiClient
    let secret: String
    /// Instruções de estilo da T15 (vazio = nenhuma).
    let styleInstructions: String

    var id: Provedor { .gemini }
    var chunkLimit: Int { Provedor.gemini.chunkLimit }

    /// Valida a chave (tabela 13.4).
    func validateKey(_ key: String) async throws { try await client.validateKey(key) }

    /// Modelos de TTS da conta (R16).
    func listModels() async throws -> [VoiceModel] { try await client.listModels(secret: secret) }

    /// As 30 vozes pré-prontas (seção 13.2).
    func listVoices(model: String?) async throws -> [Voice] { GeminiVoices.voices }

    /// Custo estimado (R9).
    func estimateCost(characters: Int, model: String?) -> CostEstimate {
        Estimates.custo(caracteres: characters, provedor: .gemini, modelo: model)
    }

    /// Gera o trecho e grava `<saída>.m4a` (R17).
    /// - Throws: `ProviderError` — `instavel` quando a resposta não traz áudio
    ///   (o Gemini às vezes devolve texto, RK3, contado como 5xx pela R8).
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio {
        guard let model = context.model else { throw ProviderError.modeloIndisponivel }
        let body = try JSONSerialization.data(withJSONObject: Self.requestBody(
            text: text, voice: context.voiceID, language: context.language, style: styleInstructions, model: model
        ))
        let path = "/v1beta/models/\(model):generateContent"
        let (data, _) = try await client.http.send("POST", path: path, authHeader: GeminiClient.authHeader,
                                                   secret: secret, body: body)
        let audio = try Self.audioData(from: data)
        let url = context.outputURLWithoutExtension.appendingPathExtension(FormatoAudio.m4a.rawValue)
        let duration = try PCMAudio.writeM4A(try PCMAudio.parse(audio), to: url)
        return SynthesizedAudio(fileURL: url, format: .m4a, durationSeconds: duration)
    }

    /// Texto enviado com o preâmbulo da R18. O idioma do item troca
    /// "português do Brasil" pelo nome do idioma; instruções de estilo, se
    /// houver, entram antes da linha `TEXTO:` (T15).
    static func prompt(text: String, language: String?, style: String) -> String {
        let styleLine = style.trimmingCharacters(in: .whitespacesAndNewlines)
        let extra = styleLine.isEmpty ? "" : " Estilo: \(styleLine)."
        return "Leia em voz alta, em \(languageName(language)), com ritmo natural de narração, "
            + "exatamente o texto após a linha TEXTO:. Não acrescente nada.\(extra)\nTEXTO:\n\(text)"
    }

    /// Nome do idioma para o preâmbulo: pt (ou nulo, R22) = "português do
    /// Brasil"; outros, o nome em português ("inglês").
    static func languageName(_ language: String?) -> String {
        guard let language, !language.lowercased().hasPrefix("pt") else { return "português do Brasil" }
        let code = String(language.split(separator: "-").first ?? Substring(language))
        return Locale(identifier: "pt_BR").localizedString(forLanguageCode: code)?.lowercased() ?? "português do Brasil"
    }

    /// O modelo lê o campo de texto ao pé da letra (Gemini 3.8 em diante, doc
    /// da Google de 28/11/2026): nada de preâmbulo, senão ele é falado.
    static func readsTextVerbatim(_ model: String) -> Bool {
        !GeminiClient.version(model).lexicographicallyPrecedes([3, 8])
    }

    /// Corpo da requisição (seção 13.2). No 3.8 em diante vai só o trecho
    /// (R18 revisada); nos modelos anteriores, o preâmbulo da R18.
    static func requestBody(text: String, voice: String, language: String?, style: String,
                            model: String) -> [String: Any] {
        let content = readsTextVerbatim(model) ? text : prompt(text: text, language: language, style: style)
        return [
            "contents": [["parts": [["text": content]]]],
            "generationConfig": [
                "responseModalities": ["AUDIO"],
                "speechConfig": ["voiceConfig": ["prebuiltVoiceConfig": ["voiceName": voice]]]
            ]
        ]
    }

    /// Tira o áudio de `candidates[0].content.parts[*].inlineData.data` (base64).
    /// - Throws: `ProviderError.instavel` se não houver áudio (R8, RK3).
    static func audioData(from response: Data) throws -> Data {
        guard let json = try? JSONSerialization.jsonObject(with: response) as? [String: Any],
              let candidates = json["candidates"] as? [[String: Any]],
              let content = candidates.first?["content"] as? [String: Any],
              let parts = content["parts"] as? [[String: Any]] else { throw ProviderError.instavel }
        for part in parts {
            if let inline = part["inlineData"] as? [String: Any], let base64 = inline["data"] as? String,
               let audio = Data(base64Encoded: base64), !audio.isEmpty {
                return audio
            }
        }
        throw ProviderError.instavel
    }
}
