import SwiftUI

/// T16 — Voz do iPhone (em Ajustes > Voz). Lista as vozes em português
/// instaladas por qualidade, com amostra; a escolhida vira a voz padrão. Se
/// só houver voz padrão, mostra a dica D1 (critério 8.4).
struct IphoneVoicesView: View {
    let preferences: Preferences
    @State private var selectedID: String?

    /// Começa marcando a voz padrão gravada, ou a melhor instalada.
    init(preferences: Preferences = Preferences()) {
        self.preferences = preferences
        let saved = preferences.defaultVoice
        _selectedID = State(initialValue: saved?.provedor == .vozIphone ? saved?.vozId : IphoneVoices.best(for: nil)?.identifier)
    }

    /// Lista de vozes e, se for o caso, a dica de download.
    var body: some View {
        let voices = IphoneVoices.voiceInfos(for: nil)
        List {
            IphoneVoiceList(voices: voices, selectedID: selectedID) { voice in
                selectedID = voice.id
                preferences.defaultVoice = VoiceSelection(provedor: .vozIphone, modelo: nil, vozId: voice.id, vozNome: voice.name)
            }
            if IphoneVoices.needsDownloadTip(voices) {
                Section {
                    Text(IphoneVoices.downloadTip)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Voz do iPhone")
        .navigationBarTitleDisplayMode(.inline)
    }
}
