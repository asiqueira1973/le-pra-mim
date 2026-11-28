import SwiftUI

/// T13 — Provedor (um modelo para OpenAI, Google Gemini e ElevenLabs).
/// Seção da chave (Configurar, Obter, Remover) com o rodapé K1; seção Voz e
/// modelo (Modelo, Voz, Gerar amostra, Avançado), desabilitada sem chave;
/// créditos na ElevenLabs; "Lista salva em <data>" sem rede.
struct ProviderView: View {
    @State var model: ProviderSettingsModel
    @State private var confirmRemoval = false
    @Environment(\.openURL) private var openURL

    /// As duas seções da T13.
    var body: some View {
        List {
            Section {
                NavigationLink {
                    ConfigureKeyView(model: model)
                } label: {
                    LabeledContent("Configurar chave", value: model.maskedKey ?? "")
                }
                if let url = Self.getKeyURL(model.provedor) {
                    Button {
                        openURL(url)
                    } label: {
                        HStack {
                            Text("Obter uma chave")
                            Spacer()
                            Image(systemName: "arrow.up.right")
                                .font(.footnote)
                                .accessibilityHidden(true)
                        }
                    }
                    .foregroundStyle(Color.primary)
                }
                if model.isConnected {
                    Button("Remover chave", role: .destructive) { confirmRemoval = true }
                }
            } footer: {
                Text("Sua chave fica no Keychain e é enviada só para a \(model.provedor.displayName). "
                     + "O uso da API é cobrado pelo provedor.")
            }

            Section {
                Picker("Modelo", selection: Binding(get: { model.config.modelID ?? "" }, set: { model.selectModel($0) })) {
                    ForEach(model.models) { Text($0.name).tag($0.id) }
                }
                .pickerStyle(.menu)
                .tint(Color.secondary)
                .foregroundStyle(model.isConnected ? Color.primary : Color.secondary)
                Picker("Voz", selection: Binding(
                    get: { model.config.voiceID ?? "" },
                    set: { id in if let voice = model.voices.first(where: { $0.id == id }) { model.selectVoice(voice) } }
                )) {
                    ForEach(model.voices) { Text($0.name).tag($0.id) }
                }
                .pickerStyle(.menu)
                .tint(Color.secondary)
                .foregroundStyle(model.isConnected ? Color.primary : Color.secondary)
                Button {
                    Task { await model.generateSample() }
                } label: {
                    HStack {
                        Text("Gerar amostra")
                        if model.isGeneratingSample {
                            Spacer()
                            ProgressView()
                        }
                    }
                }
                .disabled(model.config.voiceID == nil || model.isGeneratingSample)
                NavigationLink {
                    AdvancedView(model: model)
                } label: {
                    Text("Avançado")
                        .foregroundStyle(model.isConnected ? Color.primary : Color.secondary)
                }
                if let credits = model.creditsText {
                    Text(credits)
                        .foregroundStyle(.secondary)
                }
            } header: {
                Text("Voz e modelo")
            } footer: {
                if let error = model.errorMessage {
                    Text(error).foregroundStyle(.red)
                } else if let note = model.offlineNote {
                    Text(note)
                }
            }
            .disabled(!model.isConnected)
        }
        .listStyle(.insetGrouped)
        .navigationTitle(model.provedor.displayName)
        .navigationBarTitleDisplayMode(.inline)
        .task { await model.refresh() }
        .alert("Remover a chave da \(model.provedor.displayName)? Os áudios já criados continuam no app.",
               isPresented: $confirmRemoval) {
            Button("Remover chave", role: .destructive) { model.removeKey() }
            Button("Cancelar", role: .cancel) {}
        }
    }

    /// Página oficial para criar uma chave ("Obter uma chave").
    static func getKeyURL(_ provedor: Provedor) -> URL? {
        switch provedor {
        case .gemini: URL(string: "https://aistudio.google.com/apikey")
        case .elevenlabs: URL(string: "https://elevenlabs.io/app/settings/api-keys")
        case .openai: URL(string: "https://platform.openai.com/api-keys")
        case .vozIphone: nil
        }
    }
}
