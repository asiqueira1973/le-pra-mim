import SwiftUI
import UIKit

/// T14 — Configurar chave. Campo seguro com botão de colar e "Conectar", que
/// valida a chave na API antes de gravar (critério 8.5); erro mostra E7.
struct ConfigureKeyView: View {
    let model: ProviderSettingsModel
    @State private var secret = ""
    @Environment(\.dismiss) private var dismiss

    /// Campo, colar e Conectar.
    var body: some View {
        List {
            Section {
                HStack {
                    SecureField("Chave de API", text: $secret)
                        .textContentType(.password)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                    Button {
                        secret = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    } label: {
                        Image(systemName: "doc.on.clipboard")
                            .frame(width: 36, height: 36)
                            .background(Circle().fill(Color(uiColor: .label)))
                            .foregroundStyle(Color(uiColor: .systemBackground))
                    }
                    .buttonStyle(.borderless)
                    .accessibilityLabel("Colar")
                }
            } footer: {
                if let error = model.errorMessage {
                    Text(error).foregroundStyle(.red)
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Configurar chave")
        .navigationBarTitleDisplayMode(.inline)
        .safeAreaInset(edge: .bottom) {
            Button {
                Task {
                    if await model.connect(secret: secret) {
                        secret = ""
                        dismiss()
                    }
                }
            } label: {
                if model.isBusy {
                    ProgressView().frame(maxWidth: .infinity)
                } else {
                    Text("Conectar").frame(maxWidth: .infinity)
                }
            }
            .primaryAction()
            .disabled(secret.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || model.isBusy)
            .padding(.horizontal, 20)
            .padding(.bottom, 8)
        }
        .onAppear { model.errorMessage = nil }
    }
}
