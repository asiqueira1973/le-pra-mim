import AVFoundation
import SwiftUI

/// T6 — Escolher voz (folha). Uma seção por provedor: voz do iPhone sempre;
/// os outros só com chave conectada, senão aparecem desabilitados com
/// "Configurar chave" (critério 8.3). Vozes do iPhone por qualidade, com
/// amostra (8.4); modelos e vozes dos provedores pagos entram no 8.5.
struct VoicePickerView: View {
    let model: ReviewModel
    @Environment(\.dismiss) private var dismiss

    /// Lista de provedores e vozes.
    var body: some View {
        NavigationStack {
            List {
                iphoneVoices
                ForEach(model.providers.filter { $0.provedor != .vozIphone }, id: \.provedor) { entry in
                    Section(entry.provedor.displayName) {
                        if entry.usable {
                            paidVoices(entry.provedor)
                        } else {
                            Text("Configurar chave")
                                .foregroundStyle(.secondary)
                        }
                    }
                    .disabled(!entry.usable)
                }
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Voz")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("OK") { dismiss() }
                }
            }
        }
    }

    /// Vozes de um provedor pago conectado, com o modelo escolhido nos Ajustes.
    @ViewBuilder private func paidVoices(_ provedor: Provedor) -> some View {
        let catalog = model.paidVoices(for: provedor)
        ForEach(catalog.voices) { voice in
            Button {
                model.selectVoice(VoiceSelection(provedor: provedor, modelo: catalog.model, vozId: voice.id, vozNome: voice.name))
            } label: {
                HStack {
                    Text(voice.name).foregroundStyle(Color.primary)
                    Spacer()
                    if model.voice.provedor == provedor, model.voice.vozId == voice.id {
                        Image(systemName: "checkmark")
                            .foregroundStyle(.tint)
                            .accessibilityLabel("Selecionada")
                    }
                }
            }
        }
    }

    /// Vozes do iPhone do idioma do item, por qualidade, com amostra; dica D1
    /// quando só há voz padrão.
    @ViewBuilder private var iphoneVoices: some View {
        let voices = IphoneVoices.voiceInfos(for: model.document.idioma)
        let selected = model.voice.provedor == .vozIphone ? model.voice.vozId : nil
        IphoneVoiceList(voices: voices, selectedID: selected, sectionPrefix: Provedor.vozIphone.displayName) { voice in
            model.selectVoice(VoiceSelection(provedor: .vozIphone, modelo: nil, vozId: voice.id, vozNome: voice.name))
        }
        if IphoneVoices.needsDownloadTip(voices, language: model.document.idioma) {
            Section {
                Text(IphoneVoices.downloadTip)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }
}
