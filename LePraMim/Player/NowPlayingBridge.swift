import MediaPlayer
import UIKit

/// Tela de bloqueio e Central de Controle (seção 4, critério 8.8): título,
/// fonte e capa em `MPNowPlayingInfoCenter`; tocar/pausar, ±15 s e arrastar
/// em `MPRemoteCommandCenter`.
@MainActor
final class NowPlayingBridge {
    /// Ações que os comandos remotos disparam no player.
    struct Handlers {
        let play: @MainActor () -> Void
        let pause: @MainActor () -> Void
        let skip: @MainActor (Double) -> Void
        let seek: @MainActor (Double) -> Void
    }

    private var installed = false

    /// Liga os comandos remotos uma única vez.
    func install(_ handlers: Handlers) {
        guard !installed else { return }
        installed = true
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.addTarget { _ in MainActor.assumeIsolated { handlers.play() }; return .success }
        center.pauseCommand.addTarget { _ in MainActor.assumeIsolated { handlers.pause() }; return .success }
        center.togglePlayPauseCommand.isEnabled = false
        center.skipForwardCommand.preferredIntervals = [15]
        center.skipBackwardCommand.preferredIntervals = [15]
        center.skipForwardCommand.addTarget { _ in MainActor.assumeIsolated { handlers.skip(15) }; return .success }
        center.skipBackwardCommand.addTarget { _ in MainActor.assumeIsolated { handlers.skip(-15) }; return .success }
        center.changePlaybackPositionCommand.addTarget { event in
            guard let event = event as? MPChangePlaybackPositionCommandEvent else { return .commandFailed }
            let time = event.positionTime
            MainActor.assumeIsolated { handlers.seek(time) }
            return .success
        }
        center.nextTrackCommand.isEnabled = false
        center.previousTrackCommand.isEnabled = false
    }

    /// Atualiza o que a tela de bloqueio mostra: título, fonte e capa do item,
    /// duração, tempo decorrido e velocidade.
    func update(_ snapshot: PlayerSnapshot, duration: Double, elapsed: Double, rate: Double) {
        let source = snapshot.source
        let cover = snapshot.cover
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: snapshot.title,
            MPMediaItemPropertyPlaybackDuration: duration,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: elapsed,
            MPNowPlayingInfoPropertyPlaybackRate: rate,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.audio.rawValue
        ]
        if let source { info[MPMediaItemPropertyArtist] = source }
        if let cover, let image = UIImage(data: cover) {
            info[MPMediaItemPropertyArtwork] = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    /// Limpa a tela de bloqueio.
    func clear() {
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}
