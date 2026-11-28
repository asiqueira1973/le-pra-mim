/// As 30 vozes pré-prontas do Gemini TTS (seção 13.2), conferidas na
/// documentação oficial de geração de fala em 27/11/2026. A API não lista
/// vozes, então a lista é fixa aqui.
enum GeminiVoices {
    /// Voz padrão (R16).
    static let defaultVoice = "Kore"

    /// Nomes na ordem da documentação.
    static let all = [
        "Zephyr", "Puck", "Charon", "Kore", "Fenrir", "Leda", "Orus", "Aoede", "Callirrhoe", "Autonoe",
        "Enceladus", "Iapetus", "Umbriel", "Algieba", "Despina", "Erinome", "Algenib", "Rasalgethi",
        "Laomedeia", "Achernar", "Alnilam", "Schedar", "Gacrux", "Pulcherrima", "Achird", "Zubenelgenubi",
        "Vindemiatrix", "Sadachbia", "Sadaltager", "Sulafat"
    ]

    /// As vozes como `Voice` (o id é o próprio nome).
    static var voices: [Voice] {
        all.map { Voice(id: $0, name: $0, language: nil) }
    }
}
