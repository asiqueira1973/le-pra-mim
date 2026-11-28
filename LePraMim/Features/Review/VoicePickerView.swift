import AVFoundation
import SwiftUI

/// T6 — Escolher voz (folha). Uma seção por provedor: voz do iPhone sempre;
/// os outros só com chave conectada, senão aparecem desabilitados com
/// "Configurar chave" (critério 8.3). As vozes por qualidade e a amostra
/// entram nos épicos 8.4 e 8.5.
struct VoicePickerView: View {
    let model: ReviewModel
    @Environment(\.dismiss) private var dismiss

    /// Lista de provedores e vozes.
    var body: some View {
        NavigationStack {
            List {
                ForEach(model.providers, id: \.provedor) { entry in
                    Section(entry.provedor.displayName) {
                        if entry.provedor == .vozIphone {
                            iphoneVoices
                        } else if entry.usable {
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

    /// Vozes do iPhone instaladas para o idioma do item, com marca na escolhida.
    @ViewBuilder private var iphoneVoices: some View {
        let voices = IphoneVoices.voices(for: model.document.idioma)
        if voices.isEmpty {
            Text(VoiceSelection.iphoneDefault(language: model.document.idioma).vozNome)
        }
        ForEach(voices, id: \.identifier) { voice in
            Button {
                model.selectVoice(VoiceSelection(provedor: .vozIphone, modelo: nil, vozId: voice.identifier, vozNome: voice.name))
            } label: {
                HStack {
                    Text(voice.name)
                        .foregroundStyle(.primary)
                    Spacer()
                    if model.voice.provedor == .vozIphone, model.voice.vozId == voice.identifier {
                        Image(systemName: "checkmark")
                            .foregroundStyle(.tint)
                            .accessibilityLabel("Selecionada")
                    }
                }
            }
        }
    }
}
