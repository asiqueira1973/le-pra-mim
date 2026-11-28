import SwiftUI

/// Seções de vozes do iPhone por qualidade (Premium, Aprimorada, Padrão), com
/// botão de amostra e marca na escolhida. Usada na T6 e na T16.
struct IphoneVoiceList: View {
    let voices: [IphoneVoiceInfo]
    let selectedID: String?
    /// Prefixo do cabeçalho de cada grupo (T6: "Voz do iPhone · Premium").
    var sectionPrefix: String?
    let onSelect: (IphoneVoiceInfo) -> Void
    @State private var sampler = VoiceSampler()

    /// Uma `Section` por qualidade presente.
    var body: some View {
        ForEach(IphoneVoices.grouped(voices), id: \.quality) { group in
            Section(sectionPrefix.map { "\($0) · \(group.quality.title)" } ?? group.quality.title) {
                ForEach(group.voices) { voice in
                    row(voice)
                }
            }
        }
        .onDisappear { sampler.stop() }
    }

    /// Linha da voz: amostra à esquerda, nome, marca de selecionada.
    private func row(_ voice: IphoneVoiceInfo) -> some View {
        HStack(spacing: 12) {
            Button {
                sampler.toggleSample(voiceID: voice.id)
            } label: {
                Image(systemName: sampler.playingVoiceID == voice.id ? "stop.circle" : "play.circle")
                    .font(.title2)
                    .frame(width: 44, height: 44)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(Color.primary)
            .accessibilityLabel(sampler.playingVoiceID == voice.id ? "Parar amostra de \(voice.name)" : "Ouvir amostra de \(voice.name)")

            Button {
                onSelect(voice)
            } label: {
                HStack {
                    Text(voice.name)
                        .foregroundStyle(Color.primary)
                    Spacer()
                    if voice.id == selectedID {
                        Image(systemName: "checkmark")
                            .foregroundStyle(.tint)
                            .accessibilityLabel("Selecionada")
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.borderless)
        }
    }
}
