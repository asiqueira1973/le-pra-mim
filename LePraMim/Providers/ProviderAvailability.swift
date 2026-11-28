import Foundation

/// Diz quais provedores têm chave conectada. A implementação com Keychain
/// (`KeychainStore`) entra no épico 8.5; até lá só a voz do iPhone é utilizável.
protocol KeyAvailability: Sendable {
    /// Se há chave válida gravada para o provedor.
    func hasKey(for provedor: Provedor) -> Bool
}

/// Nenhuma chave conectada (estado até o épico 8.5 e o padrão de quem instala).
struct NoKeys: KeyAvailability {
    /// Sempre falso.
    func hasKey(for provedor: Provedor) -> Bool { false }
}

/// Provedores que aparecem na escolha de voz (T6, critério 8.3).
enum ProviderAvailability {
    /// Provedores exibidos, na ordem da T6: voz do iPhone sempre; OpenAI só com
    /// a feature flag ligada (P1).
    static var listed: [Provedor] {
        Provedor.allCases.filter { $0 != .openai || FeatureFlags.openAIEnabled }
    }

    /// Diz se o provedor pode ser escolhido agora: voz do iPhone sempre; os
    /// outros só com chave válida (critério 8.3).
    static func isUsable(_ provedor: Provedor, keys: any KeyAvailability) -> Bool {
        provedor == .vozIphone || (listed.contains(provedor) && keys.hasKey(for: provedor))
    }

    /// Voz para começar a revisão: a padrão das preferências, se o provedor
    /// dela ainda for utilizável; senão a voz do iPhone (princípio 3).
    static func initialVoice(preferences: Preferences, keys: any KeyAvailability, language: String?) -> VoiceSelection {
        if let saved = preferences.defaultVoice, isUsable(saved.provedor, keys: keys) {
            // Voz do iPhone gravada só vale se ainda estiver instalada e falar o idioma do item.
            if saved.provedor == .vozIphone {
                let installed = IphoneVoices.voices(for: language).contains { $0.identifier == saved.vozId }
                return installed ? saved : .iphoneDefault(language: language)
            }
            return saved
        }
        return .iphoneDefault(language: language)
    }
}
