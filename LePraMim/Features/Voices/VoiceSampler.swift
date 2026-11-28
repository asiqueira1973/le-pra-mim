import AVFoundation

/// Toca a amostra de uma voz do iPhone na hora, sem gravar arquivo (frase S1).
@MainActor
@Observable
final class VoiceSampler {
    /// Frase de amostra (S1, seção 15).
    static let sampleText = "Olá. Esta é a voz que vai ler seus artigos e documentos."

    private let synthesizer = AVSpeechSynthesizer()
    private let delegate = SamplerDelegate()
    /// Voz tocando agora, para o botão mostrar "parar".
    private(set) var playingVoiceID: String?

    /// Liga o aviso de fim de fala: quando a frase termina sozinha, o botão
    /// volta a "ouvir".
    init() {
        synthesizer.delegate = delegate
        delegate.onFinish = { [weak self] in self?.playingVoiceID = nil }
    }

    /// Toca a S1 com a voz; tocar de novo a mesma voz para a amostra.
    func toggleSample(voiceID: String) {
        if synthesizer.isSpeaking {
            synthesizer.stopSpeaking(at: .immediate)
            if playingVoiceID == voiceID {
                playingVoiceID = nil
                return
            }
        }
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try? AVAudioSession.sharedInstance().setActive(true)
        let utterance = AVSpeechUtterance(string: Self.sampleText)
        utterance.voice = AVSpeechSynthesisVoice(identifier: voiceID)
        playingVoiceID = voiceID
        synthesizer.speak(utterance)
    }

    /// Para qualquer amostra (ao sair da tela).
    func stop() {
        synthesizer.stopSpeaking(at: .immediate)
        playingVoiceID = nil
    }
}

/// Recebe o fim da fala do sintetizador e avisa o `VoiceSampler` na thread principal.
private final class SamplerDelegate: NSObject, AVSpeechSynthesizerDelegate, @unchecked Sendable {
    /// Chamado na thread principal quando a frase termina sozinha.
    var onFinish: (@MainActor () -> Void)?

    /// A frase terminou: avisa na thread principal. Só o fim natural; a
    /// parada pelo botão já zera o estado.
    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        let callback = onFinish
        Task { @MainActor in callback?() }
    }
}
