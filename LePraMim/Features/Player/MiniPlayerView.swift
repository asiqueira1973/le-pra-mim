import SwiftUI

/// T11 — Mini player: barra flutuante acima da área segura inferior (seção 16),
/// com capa, título, progresso fino e tocar/pausar. Tocar abre a T10.
struct MiniPlayerView: View {
    let player: PlayerController
    let onOpen: () -> Void

    /// Cápsula com o material translúcido do sistema.
    var body: some View {
        HStack(spacing: 12) {
            cover
            VStack(alignment: .leading, spacing: 6) {
                Text(player.snapshot?.title ?? "")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                    // Barra compacta: o título rola na T10; aqui limita o crescimento.
                    .dynamicTypeSize(...DynamicTypeSize.accessibility1)
                ProgressView(value: player.timeline.progress(at: player.currentTime))
                    .tint(Color.primary)
                    .accessibilityHidden(true)
            }
            Button { player.togglePlayPause() } label: {
                Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                    .font(.title3)
                    .frame(width: 44, height: 44)
            }
            .foregroundStyle(Color.primary)
            .accessibilityLabel(player.isPlaying ? "Pausar" : "Tocar")
        }
        .padding(.leading, 10)
        .padding(.trailing, 6)
        .padding(.vertical, 8)
        .modifier(GlassCapsule())
        .contentShape(Capsule())
        .onTapGesture(perform: onOpen)
        .accessibilityElement(children: .contain)
        .accessibilityAction(named: "Abrir player", onOpen)
        .padding(.horizontal, 12)
    }

    /// Capa pequena ou ícone do tipo.
    @ViewBuilder private var cover: some View {
        if let data = player.snapshot?.cover, let image = UIImage(data: data) {
            Image(uiImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 40, height: 40)
                .clipShape(RoundedRectangle(cornerRadius: 8))
                .accessibilityHidden(true)
        } else {
            Image(systemName: "waveform")
                .frame(width: 40, height: 40)
                .background(Color(uiColor: .secondarySystemFill), in: RoundedRectangle(cornerRadius: 8))
                .accessibilityHidden(true)
        }
    }
}

/// Fundo "Liquid Glass" no iOS 26; material translúcido nas versões anteriores.
private struct GlassCapsule: ViewModifier {
    /// Aplica o efeito conforme a versão.
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.glassEffect(.regular, in: Capsule())
        } else {
            content.background(.ultraThinMaterial, in: Capsule())
        }
    }
}
