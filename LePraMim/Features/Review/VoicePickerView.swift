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
                            Text(model.voice.provedor == entry.provedor ? model.voice.vozNome : entry.provedor.displayName)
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
