import Foundation

/// Monta o provedor de voz certo para uma geração ou amostra (seção 4.2). A
/// chave sai do Keychain só aqui, para o provedor colocá-la no header da
/// requisição ao host oficial (seção 20.2).
struct SpeechProviders: Sendable {
    let keychain: KeychainStore
    let directory: ProviderDirectory

    /// Usa o Keychain e os clientes reais (ou falsos, nos testes).
    init(keychain: KeychainStore = KeychainStore(), directory: ProviderDirectory = ProviderDirectory()) {
        self.keychain = keychain
        self.directory = directory
    }

    /// O provedor com a chave e os ajustes avançados (T15).
    /// - Throws: `ProviderError.chaveRecusada` se o provedor pago não tiver chave.
    func make(_ provedor: Provedor, config: ProviderConfig) throws -> any SpeechProvider {
        if provedor == .vozIphone { return IphoneSpeechProvider() }
        guard let secret = keychain.read(for: provedor) else { throw ProviderError.chaveRecusada(provedor) }
        switch provedor {
        case .gemini:
            return GeminiProvider(client: directory.gemini, secret: secret, styleInstructions: config.styleInstructions)
        case .elevenlabs:
            return ElevenLabsProvider(client: directory.elevenLabs, secret: secret,
                                      stability: config.stability, similarity: config.similarity)
        case .openai:
            return OpenAIProvider(client: directory.openAI, secret: secret, styleInstructions: config.styleInstructions)
        case .vozIphone:
            return IphoneSpeechProvider()
        }
    }
}
