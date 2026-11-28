import SwiftUI

/// T15 — Avançado (por provedor): instruções de estilo (OpenAI e Gemini);
/// estabilidade e similaridade (ElevenLabs); "Restaurar padrão".
struct AdvancedView: View {
    let model: ProviderSettingsModel

    /// Campos conforme o provedor.
    var body: some View {
        List {
            if model.provedor == .elevenlabs {
                Section {
                    slider("Estabilidade", value: \.stability)
                    slider("Similaridade", value: \.similarity)
                }
            } else {
                Section("Instruções de estilo") {
                    TextField("Instruções de estilo", text: Binding(
                        get: { model.config.styleInstructions },
                        set: { text in model.updateAdvanced { $0.styleInstructions = text } }
                    ), axis: .vertical)
                    .lineLimit(3...8)
                }
            }
            Section {
                Button("Restaurar padrão") { model.updateAdvanced { $0.restoreAdvancedDefaults() } }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Avançado")
        .navigationBarTitleDisplayMode(.inline)
    }

    /// Controle deslizante de 0 a 1 com o rótulo e o valor.
    private func slider(_ title: String, value keyPath: WritableKeyPath<ProviderConfig, Double>) -> some View {
        VStack(alignment: .leading) {
            LabeledContent(title, value: model.config[keyPath: keyPath].formatted(.number.precision(.fractionLength(2))))
            Slider(value: Binding(
                get: { model.config[keyPath: keyPath] },
                set: { newValue in model.updateAdvanced { $0[keyPath: keyPath] = newValue } }
            ), in: 0...1)
            .accessibilityLabel(title)
        }
    }
}
