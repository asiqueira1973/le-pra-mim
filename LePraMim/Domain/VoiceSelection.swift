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

/// Qualidade de uma voz do iPhone, na ordem da T16 (Premium, Aprimorada, Padrão).
enum IphoneVoiceQuality: Int, CaseIterable, Sendable, Comparable {
    case premium
    case aprimorada
    case padrao

    /// Converte a qualidade do sistema.
    init(_ quality: AVSpeechSynthesisVoiceQuality) {
        switch quality {
        case .premium: self = .premium
        case .enhanced: self = .aprimorada
        default: self = .padrao
        }
    }

    /// Nome da seção na T16.
    var title: String {
        switch self {
        case .premium: "Premium"
        case .aprimorada: "Aprimorada"
        case .padrao: "Padrão"
        }
    }

    /// Ordem das seções: melhor primeiro.
    static func < (lhs: Self, rhs: Self) -> Bool { lhs.rawValue < rhs.rawValue }
}

/// Uma voz instalada, só com o que as telas precisam (testável sem o sistema).
struct IphoneVoiceInfo: Sendable, Equatable, Identifiable {
    let id: String
    let name: String
    let language: String
    let quality: IphoneVoiceQuality
}

/// Acesso às vozes instaladas do iPhone (AVSpeechSynthesisVoice), filtradas
/// pelo idioma do item e agrupadas por qualidade (critério 8.4, T16).
enum IphoneVoices {
    /// Vozes instaladas que falam o idioma (prefixo BCP-47; nulo = pt-BR, R22).
    static func voices(for language: String?) -> [AVSpeechSynthesisVoice] {
        let infos = filter(AVSpeechSynthesisVoice.speechVoices().map(info), language: language)
        let ids = Set(infos.map(\.id))
        return AVSpeechSynthesisVoice.speechVoices().filter { ids.contains($0.identifier) }
    }

    /// Mesmas vozes, como `IphoneVoiceInfo`.
    static func voiceInfos(for language: String?) -> [IphoneVoiceInfo] {
        filter(AVSpeechSynthesisVoice.speechVoices().map(info), language: language)
    }

    /// A voz de melhor qualidade para o idioma, ou nula se não houver nenhuma.
    static func best(for language: String?) -> AVSpeechSynthesisVoice? {
        voices(for: language).max { $0.quality.rawValue < $1.quality.rawValue }
    }

    /// Filtra pelo idioma (R22). Com região (`pt-PT`), fica só com as vozes
    /// daquela região, se houver; sem região, mesmo prefixo BCP-47, e para
    /// português (ou nulo) prefere as vozes do Brasil quando houver.
    static func filter(_ voices: [IphoneVoiceInfo], language: String?) -> [IphoneVoiceInfo] {
        let code = (language ?? "pt-BR").lowercased()
        let prefix = code.split(separator: "-").first.map(String.init) ?? code
        let matching = voices.filter { $0.language.lowercased().hasPrefix(prefix) }
        if code.contains("-") {
            let exact = matching.filter { $0.language.lowercased() == code }
            if !exact.isEmpty { return exact }
        }
        let brazil = matching.filter { $0.language == "pt-BR" }
        return prefix == "pt" && !brazil.isEmpty ? brazil : matching
    }

    /// Agrupa por qualidade, melhor primeiro, só com grupos não vazios; dentro
    /// do grupo, por nome.
    static func grouped(_ voices: [IphoneVoiceInfo]) -> [(quality: IphoneVoiceQuality, voices: [IphoneVoiceInfo])] {
        IphoneVoiceQuality.allCases.compactMap { quality in
            let group = voices.filter { $0.quality == quality }.sorted { $0.name < $1.name }
            return group.isEmpty ? nil : (quality, group)
        }
    }

    /// Dica D1: aparece quando só há vozes de qualidade padrão (ou nenhuma) e
    /// o item é em português (nulo conta como pt-BR, R22) — o texto da D1 manda
    /// baixar uma voz em "Português (Brasil)".
    static func needsDownloadTip(_ voices: [IphoneVoiceInfo], language: String? = nil) -> Bool {
        let isPortuguese = (language ?? "pt").lowercased().hasPrefix("pt")
        return isPortuguese && voices.allSatisfy { $0.quality == .padrao }
    }

    /// Texto da dica D1 (seção 15).
    static let downloadTip = "Para vozes mais naturais, baixe uma voz aprimorada em Ajustes > Acessibilidade > "
        + "Conteúdo Falado > Vozes > Português (Brasil)."

    /// Converte a voz do sistema.
    private static func info(_ voice: AVSpeechSynthesisVoice) -> IphoneVoiceInfo {
        IphoneVoiceInfo(id: voice.identifier, name: voice.name, language: voice.language, quality: IphoneVoiceQuality(voice.quality))
    }
}
