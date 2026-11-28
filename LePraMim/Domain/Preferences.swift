import Foundation

/// Preferências do app no `UserDefaults` do App Group (seção 7: provedor
/// padrão, velocidade padrão, aparência, onboarding visto). Chaves de API
/// nunca entram aqui: só no Keychain (seção 20.2).
struct Preferences {
    private enum Key {
        static let defaultVoice = "vozPadrao"
    }

    private let defaults: UserDefaults

    /// Usa o `UserDefaults` do App Group (ou outro, nos testes).
    init(defaults: UserDefaults = UserDefaults(suiteName: AppGroup.identifier) ?? .standard) {
        self.defaults = defaults
    }

    /// Provedor, modelo e voz padrão (Ajustes > Voz > Provedor padrão). Sem
    /// escolha gravada, nula: quem lê cai na voz do iPhone.
    var defaultVoice: VoiceSelection? {
        get {
            defaults.data(forKey: Key.defaultVoice).flatMap { try? JSONDecoder().decode(VoiceSelection.self, from: $0) }
        }
        nonmutating set {
            if let newValue, let data = try? JSONEncoder().encode(newValue) {
                defaults.set(data, forKey: Key.defaultVoice)
            } else {
                defaults.removeObject(forKey: Key.defaultVoice)
            }
        }
    }
}
