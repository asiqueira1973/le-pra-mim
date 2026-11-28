import SwiftUI

/// T7 — Editar texto. Editor em tela cheia com contagem de caracteres e
/// duração estimada (R6) no rodapé. "Salvar" devolve o texto; "Cancelar"
/// descarta.
struct EditTextView: View {
    @State private var draft: String
    let onSave: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    /// Começa com o texto atual do item.
    init(text: String, onSave: @escaping (String) -> Void) {
        _draft = State(initialValue: text)
        self.onSave = onSave
    }

    /// Editor, rodapé com contagem e botões.
    var body: some View {
        TextEditor(text: $draft)
            .font(.body)
            .padding(.horizontal, 12)
            .navigationTitle("Editar texto")
            .navigationBarTitleDisplayMode(.inline)
            .navigationBarBackButtonHidden()
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Salvar") {
                        onSave(draft)
                        dismiss()
                    }
                }
            }
            .safeAreaInset(edge: .bottom) {
                Text("\(Estimates.inteiro(draft.count)) caracteres · \(Estimates.duracaoTexto(caracteres: draft.count))")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .background(.bar)
            }
    }
}
