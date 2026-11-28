import AVFoundation
import Foundation

extension Provedor {
    /// Nome exibido do provedor (T5, T6, T12).
    var displayName: String {
        switch self {
        case .vozIphone: "Voz do iPhone"
        case .openai: "OpenAI"
        case .gemini: "Google Gemini"
        case .elevenlabs: "ElevenLabs"
        }
    }
}

/// Provedor, modelo e voz escolhidos para gerar um áudio (T5, T6).
struct VoiceSelection: Sendable, Equatable, Codable {
    let provedor: Provedor
    /// Nulo para a voz do iPhone.
    let modelo: String?
    let vozId: String
    let vozNome: String

    /// Texto da linha "Voz" da T5: "Kore · Google Gemini".
    var displayText: String { "\(vozNome) · \(provedor.displayName)" }

    /// Voz padrão do iPhone para o idioma do item (R22: nulo = pt-BR): a de
    /// melhor qualidade instalada (premium > aprimorada > padrão).
    static func iphoneDefault(language: String? = nil) -> VoiceSelection {
        let voice = IphoneVoices.best(for: language)
        return VoiceSelection(
            provedor: .vozIphone, modelo: nil,
            vozId: voice?.identifier ?? "pt-BR",
            vozNome: voice?.name ?? Provedor.vozIphone.displayName
        )
    }
}

/// Acesso às vozes instaladas do iPhone (AVSpeechSynthesisVoice). A lista
/// completa por qualidade (T16) entra no épico 8.4.
enum IphoneVoices {
    /// Vozes instaladas que falam o idioma (prefixo BCP-47; nulo = pt-BR).
    static func voices(for language: String?) -> [AVSpeechSynthesisVoice] {
        let code = (language ?? "pt-BR").lowercased()
        let prefix = code.split(separator: "-").first.map(String.init) ?? code
        let all = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.lowercased().hasPrefix(prefix) }
        // Para português sem região definida, prefere as vozes do Brasil.
        let brazil = all.filter { $0.language == "pt-BR" }
        return prefix == "pt" && !brazil.isEmpty && code != "pt-pt" ? brazil : all
    }

    /// A voz de melhor qualidade para o idioma, ou nula se não houver nenhuma.
    static func best(for language: String?) -> AVSpeechSynthesisVoice? {
        voices(for: language).max { $0.quality.rawValue < $1.quality.rawValue }
    }
}
