import AVFoundation

/// Toca o arquivo de amostra de um provedor pago (T13 "Gerar amostra").
@MainActor
final class SamplePlayer {
    private var player: AVAudioPlayer?

    /// Toca o arquivo do início; substitui a amostra anterior.
    func play(_ url: URL) throws {
        try AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio)
        try AVAudioSession.sharedInstance().setActive(true)
        player = try AVAudioPlayer(contentsOf: url)
        player?.play()
    }
}
