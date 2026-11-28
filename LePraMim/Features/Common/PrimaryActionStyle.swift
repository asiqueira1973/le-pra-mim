import SwiftUI

/// Botão de ação principal em pílula preenchida ("Criar áudio", "Conectar",
/// "Começar") — seção 16. Usa a cor do texto (preto no claro, branco no
/// escuro) para não criar um segundo acento: o laranja fica só para progresso
/// de geração, retomar e estado ativo.
struct PrimaryActionStyle: ViewModifier {
    @Environment(\.isEnabled) private var isEnabled

    /// Aplica o estilo `.borderedProminent` em cápsula, tamanho grande, largura total.
    func body(content: Content) -> some View {
        content
            .frame(maxWidth: .infinity)
            .buttonStyle(.borderedProminent)
            .buttonBorderShape(.capsule)
            .controlSize(.large)
            .tint(Color(uiColor: .label))
            .foregroundStyle(Color(uiColor: .systemBackground))
            .opacity(isEnabled ? 1 : 0.4)
    }
}

extension View {
    /// Atalho para o estilo de ação principal.
    func primaryAction() -> some View { modifier(PrimaryActionStyle()) }
}

/// Linha de lista que abre uma folha, com a seta à direita como um link.
struct SheetRowLabel: View {
    let title: String
    let value: String

    /// Título, valor e seta.
    var body: some View {
        HStack {
            LabeledContent(title, value: value)
            Image(systemName: "chevron.right")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(.tertiary)
                .accessibilityHidden(true)
        }
    }
}
