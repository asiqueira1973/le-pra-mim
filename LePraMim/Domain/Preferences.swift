import Foundation

/// Escolhas de um provedor pago: modelo, voz e ajustes avançados (T13, T15).
struct ProviderConfig: Sendable, Equatable, Codable {
    var modelID: String?
    var voiceID: String?
    var voiceName: String?
    /// Instruções de estilo (OpenAI e Gemini, T15).
    var styleInstructions = ""
    /// Estabilidade e similaridade da ElevenLabs (T15); padrões da API.
    var stability = ProviderConfig.defaultStability
    var similarity = ProviderConfig.defaultSimilarity

    /// Padrões da ElevenLabs para "Restaurar padrão".
    static let defaultStability = 0.5
    static let defaultSimilarity = 0.75

    /// Volta os ajustes avançados ao padrão ("Restaurar padrão", T15).
    mutating func restoreAdvancedDefaults() {
        styleInstructions = ""
        stability = Self.defaultStability
        similarity = Self.defaultSimilarity
    }
}

/// Preferências do app no `UserDefaults` do App Group (seção 7: provedor
/// padrão, velocidade padrão, aparência, onboarding visto). Chaves de API
/// nunca entram aqui: só no Keychain (seção 20.2). `UserDefaults` é seguro
/// entre threads; por isso `@unchecked Sendable`.
struct Preferences: @unchecked Sendable {
    private enum Key {
        static let defaultVoice = "vozPadrao"
        static func config(_ provedor: Provedor) -> String { "configProvedor.\(provedor.rawValue)" }
    }

    private let defaults: UserDefaults

    /// Usa o `UserDefaults` do App Group (ou outro, nos testes).
    init(defaults: UserDefaults = UserDefaults(suiteName: AppGroup.identifier) ?? .standard) {
        self.defaults = defaults
    }

    /// Provedor, modelo e voz padrão (Ajustes > Voz > Provedor padrão). Sem
    /// escolha gravada, nula: quem lê cai na voz do iPhone.
    var defaultVoice: VoiceSelection? {
        get { decode(VoiceSelection.self, forKey: Key.defaultVoice) }
        nonmutating set { encode(newValue, forKey: Key.defaultVoice) }
    }

    /// Modelo, voz e ajustes avançados escolhidos para o provedor.
    func config(for provedor: Provedor) -> ProviderConfig {
        decode(ProviderConfig.self, forKey: Key.config(provedor)) ?? ProviderConfig()
    }

    /// Grava as escolhas do provedor.
    func setConfig(_ config: ProviderConfig, for provedor: Provedor) {
        encode(config, forKey: Key.config(provedor))
    }

    /// Lê um valor codificado em JSON.
    private func decode<T: Decodable>(_ type: T.Type, forKey key: String) -> T? {
        defaults.data(forKey: key).flatMap { try? JSONDecoder().decode(T.self, from: $0) }
    }

    /// Grava um valor em JSON; nulo apaga.
    private func encode<T: Encodable>(_ value: T?, forKey key: String) {
        if let value, let data = try? JSONEncoder().encode(value) {
            defaults.set(data, forKey: key)
        } else {
            defaults.removeObject(forKey: key)
        }
    }
}
