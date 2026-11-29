import SwiftUI

/// T1 — Apresentação do primeiro uso (épico 8.15): 5 páginas que passam
/// arrastando para o lado, "Pular" em todas e "Continuar"/"Começar" embaixo.
/// A página 1 é a boas-vindas com a onda animada. Com "Reduzir movimento",
/// as páginas trocam sem animação.
struct OnboardingView: View {
    let onFinish: () -> Void
    @State private var index = 0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Páginas, "Pular" e botão principal.
    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Spacer()
                Button(OnboardingContent.skip, action: onFinish)
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 20)
                    .frame(minHeight: 44)
                    .opacity(OnboardingContent.isLast(index) ? 0 : 1)
                    .disabled(OnboardingContent.isLast(index))
                    .accessibilityHidden(OnboardingContent.isLast(index))
            }
            TabView(selection: $index) {
                ForEach(OnboardingContent.pages) { page in
                    Group {
                        if page.symbol == nil {
                            WelcomeView()
                        } else {
                            FeaturePage(page: page)
                        }
                    }
                    .tag(page.id)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .always))
            .indexViewStyle(.page(backgroundDisplayMode: .always))
            Button {
                if let next = OnboardingContent.nextIndex(after: index) {
                    if reduceMotion { index = next } else { withAnimation(.easeInOut) { index = next } }
                } else {
                    onFinish()
                }
            } label: {
                Text(OnboardingContent.buttonTitle(at: index)).frame(maxWidth: .infinity)
            }
            .primaryAction()
            .padding(.horizontal, 24)
            .padding(.vertical, 24)
        }
        .background(Color(uiColor: .systemBackground))
    }
}

/// Uma página de funcionalidade: ícone grande monocromático, título e texto.
private struct FeaturePage: View {
    let page: OnboardingPage

    /// Página (rola em letras grandes, até AX3).
    var body: some View {
        GeometryReader { proxy in
            ScrollView {
                VStack(spacing: 20) {
                    Spacer(minLength: 0)
                    if let symbol = page.symbol {
                        Image(systemName: symbol)
                            .font(.system(size: 64, weight: .regular))
                            .foregroundStyle(Color.primary)
                            .frame(height: 88)
                            .accessibilityHidden(true)
                    }
                    Text(page.title)
                        .font(.title.weight(.bold))
                    Text(page.text)
                        .font(.body)
                        .foregroundStyle(.secondary)
                    Spacer(minLength: 0)
                }
                .multilineTextAlignment(.center)
                .padding(.horizontal, 32)
                .padding(.bottom, 48)
                .frame(minHeight: proxy.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
    }
}
