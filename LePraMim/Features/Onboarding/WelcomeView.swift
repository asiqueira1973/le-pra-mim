import SwiftUI

/// T1 — Boas-vindas (critério 8.10, copy O1): página 1 da apresentação do
/// primeiro uso (épico 8.15). Sem `onStart`, não mostra o botão (a
/// apresentação tem o seu).
/// Animação de abertura pedida pelo responsável de produto (pedidos-do-produto):
/// "clean e suave" — barras de onda sonora monocromáticas que respiram devagar e
/// o texto entrando em sequência. Sem gradiente decorativo (seção 16). Com
/// "Reduzir movimento", tudo aparece parado.
struct WelcomeView: View {
    var onStart: (() -> Void)?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var step = 0

    /// Onda, textos e botão.
    var body: some View {
        // Em letras grandes (até AX3, 17.6) a tela rola em vez de cortar.
        GeometryReader { proxy in
            ScrollView {
                content.frame(minHeight: proxy.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
        .background(Color(uiColor: .systemBackground))
        .task {
            // Voltar à página 1 na apresentação não repete a entrada.
            guard step == 0 else { return }
            if reduceMotion {
                step = 4
                return
            }
            for next in 0...4 {
                try? await Task.sleep(for: .milliseconds(next == 0 ? 150 : 260))
                withAnimation(.easeOut(duration: 0.6)) { step = next }
            }
        }
    }

    /// Onda, textos e botão, com a entrada em sequência.
    private var content: some View {
        VStack(spacing: 0) {
            Spacer()
            BreathingWave(animated: !reduceMotion)
                .frame(height: 72)
                .padding(.bottom, 40)
                .opacity(visible(0) ? 1 : 0)
            VStack(spacing: 16) {
                Text(OnboardingContent.pages[0].title)
                    .font(.largeTitle.weight(.bold))
                    .opacity(visible(1) ? 1 : 0)
                    .offset(y: visible(1) ? 0 : 8)
                Text(OnboardingContent.pages[0].text)
                    .font(.title2)
                    .opacity(visible(2) ? 1 : 0)
                    .offset(y: visible(2) ? 0 : 8)
                Text(OnboardingContent.privacyLine)
                    .font(.body)
                    .foregroundStyle(.secondary)
                    .opacity(visible(3) ? 1 : 0)
                    .offset(y: visible(3) ? 0 : 8)
            }
            .multilineTextAlignment(.center)
            .padding(.horizontal, 32)
            Spacer()
            if let onStart {
                Button(action: onStart) {
                    Text(OnboardingContent.start).frame(maxWidth: .infinity)
                }
                .primaryAction()
                .padding(.horizontal, 24)
                .padding(.bottom, 24)
                .opacity(visible(4) ? 1 : 0)
            } else {
                // Na apresentação, folga para os pontos de página não cobrirem o texto.
                Color.clear.frame(height: 48)
            }
        }
    }

    /// Diz se o elemento da etapa já entrou.
    private func visible(_ index: Int) -> Bool { step >= index }
}

/// Barras de onda sonora que sobem e descem devagar, em fase deslocada, na
/// cor do texto (monocromático). Paradas quando `animated` é falso.
private struct BreathingWave: View {
    let animated: Bool
    private static let heights: [CGFloat] = [0.35, 0.6, 0.9, 0.6, 0.35]

    /// Desenha as barras; a altura varia com o tempo.
    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !animated)) { context in
            let time = context.date.timeIntervalSinceReferenceDate
            HStack(alignment: .center, spacing: 10) {
                ForEach(Self.heights.indices, id: \.self) { index in
                    Capsule()
                        .fill(Color.primary)
                        .frame(width: 10, height: barHeight(index, time: time))
                }
            }
            .frame(height: 72)
        }
        .accessibilityHidden(true)
    }

    /// Altura da barra no instante: base × (0,75 + 0,25 × seno defasado).
    private func barHeight(_ index: Int, time: TimeInterval) -> CGFloat {
        let phase: Double = sin(time * 1.6 + Double(index) * 0.7)
        let scale: Double = animated ? 0.75 + 0.25 * phase : 1
        return 72 * Self.heights[index] * CGFloat(scale)
    }
}
