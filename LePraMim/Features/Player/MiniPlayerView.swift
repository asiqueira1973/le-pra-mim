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
                // "Título rolando" (seção 16): o título comprido desliza
                // devagar em vez de ser cortado, em qualquer tamanho de letra.
                MarqueeText(text: player.snapshot?.title ?? "", font: .subheadline.weight(.semibold))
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

/// Texto de uma linha que, quando não cabe, desliza devagar para mostrar o
/// resto (mini player, seção 16). Com "Reduzir movimento", quebra em linhas.
struct MarqueeText: View {
    let text: String
    let font: Font
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var textWidth: CGFloat = 0
    @State private var containerWidth: CGFloat = 0

    /// Texto fixo se couber; senão desliza (ou quebra, sem movimento).
    var body: some View {
        if reduceMotion {
            Text(text).font(font).fixedSize(horizontal: false, vertical: true)
        } else {
            let overflow = max(0, textWidth - containerWidth)
            // O texto que desliza fica num overlay: não entra no cálculo de
            // tamanho do layout (senão alargaria a tela inteira).
            Text(text)
                .font(font)
                .lineLimit(1)
                .hidden()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(GeometryReader { proxy in
                    Color.clear.onAppear { containerWidth = proxy.size.width }
                        .onChange(of: proxy.size.width) { _, width in containerWidth = width }
                })
                .overlay(alignment: .leading) {
                    TimelineView(.animation(minimumInterval: 1.0 / 30, paused: overflow == 0)) { context in
                        Text(text)
                            .font(font)
                            .lineLimit(1)
                            .fixedSize()
                            .background(GeometryReader { proxy in
                                Color.clear.onAppear { textWidth = proxy.size.width }
                                    .onChange(of: proxy.size.width) { _, width in textWidth = width }
                            })
                            .offset(x: -Self.offset(overflow: overflow, time: context.date.timeIntervalSinceReferenceDate))
                    }
                }
                .clipped()
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(text)
        }
    }

    /// Deslocamento no instante: pausa no começo, desliza até o fim a 30 pt/s,
    /// pausa no fim e volta.
    static func offset(overflow: CGFloat, time: TimeInterval) -> CGFloat {
        guard overflow > 0 else { return 0 }
        let pause = 2.0
        let travel = Double(overflow) / 30
        let cycle = time.truncatingRemainder(dividingBy: pause * 2 + travel * 2)
        switch cycle {
        case ..<pause: return 0
        case ..<(pause + travel): return CGFloat((cycle - pause) * 30)
        case ..<(pause * 2 + travel): return overflow
        default: return overflow - CGFloat((cycle - pause * 2 - travel) * 30)
        }
    }
}
