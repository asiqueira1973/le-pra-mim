/// Chaves de funcionalidade do v1.
enum FeatureFlags {
    /// OpenAI no v1 (P1 decidida em 27/11/2026): lista os modelos `tts` da
    /// conta. Fica como chave para desligar o provedor sem afetar o resto se o
    /// endpoint `/v1/audio/speech` sair do ar (PV1, 06/01/2027).
    static let openAIEnabled = true
}
