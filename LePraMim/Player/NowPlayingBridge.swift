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
            info[MPMediaItemPropertyArtwork] = Self.artwork(for: image)
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    /// Monta a capa da tela de bloqueio. Fica fora do `MainActor` porque o iOS
    /// chama o bloco da capa numa fila de fundo; herdando o ator, o Swift 6
    /// derrubaria o app (crash de 28/11/2026).
    /// - Parameter image: capa já decodificada.
    /// - Returns: o artwork que devolve a mesma imagem em qualquer tamanho.
    nonisolated private static func artwork(for image: UIImage) -> MPMediaItemArtwork {
        nonisolated(unsafe) let image = image
        return MPMediaItemArtwork(boundsSize: image.size) { @Sendable _ in image }
    }

    /// Limpa a tela de bloqueio.
    func clear() {
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}
