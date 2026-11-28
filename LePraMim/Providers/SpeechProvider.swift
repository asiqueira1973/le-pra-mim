import Foundation

/// Um modelo de voz de um provedor (ex.: `gemini-3.8-flash-lite-tts`).
struct VoiceModel: Sendable, Equatable, Codable, Identifiable {
    let id: String
    let name: String
}

/// Uma voz de um provedor.
struct Voice: Sendable, Equatable, Codable, Identifiable {
    let id: String
    let name: String
    /// Idioma BCP-47, quando o provedor informa.
    let language: String?
}

/// O que o provedor precisa para gerar um trecho.
struct SynthesisContext: Sendable {
    let voiceID: String
    /// Nulo para a voz do iPhone.
    let model: String?
    /// Idioma do item (R22); nulo = pt-BR.
    let language: String?
    /// Texto do trecho anterior e do seguinte, para a continuidade (R19).
    let previousText: String?
    let nextText: String?
    /// Arquivo a gravar, sem extensão: o provedor acrescenta a do formato.
    let outputURLWithoutExtension: URL
}

/// Áudio gerado de um trecho: arquivo gravado, formato e duração lida dele.
struct SynthesizedAudio: Sendable, Equatable {
    let fileURL: URL
    let format: FormatoAudio
    let durationSeconds: Double
}

/// Contrato que todo provedor de voz implementa (seções 4.2 e 13). O resto do
/// app não sabe qual provedor está em uso.
protocol SpeechProvider: Sendable {
    /// Qual provedor é.
    var id: Provedor { get }
    /// Limite de caracteres por trecho (R5).
    var chunkLimit: Int { get }
    /// Valida a chave com a chamada da tabela 13.4; lança erro se recusada.
    func validateKey(_ key: String) async throws
    /// Modelos disponíveis (R16).
    func listModels() async throws -> [VoiceModel]
    /// Vozes disponíveis para o modelo (R16).
    func listVoices(model: String?) async throws -> [Voice]
    /// Gera o áudio de um trecho e grava em arquivo (R17).
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio
    /// Custo estimado (R9).
    func estimateCost(characters: Int, model: String?) -> CostEstimate
}
