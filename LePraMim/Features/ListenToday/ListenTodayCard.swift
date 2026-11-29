import SwiftUI

/// Textos da fila "Ouvir hoje" (OH1–OH8, seção 15).
enum ListenTodayCopy {
    static let title = "Ouvir hoje"
    static let playAll = "Tocar tudo"
    static let add = "Adicionar ao Ouvir hoje"
    static let remove = "Remover do Ouvir hoje"
    /// OH9: deslizar na T24 (o botão do sistema diria "Apagar").
    static let removeShort = "Remover"
    static let clear = "Limpar lista"
    static let clearConfirmation = "Limpar a lista Ouvir hoje? Os itens continuam na Biblioteca."
    static let noAudio = "Sem áudio"

    /// OH2: "5 itens · 42 min"; com áudio que ainda falta, "cerca de 42 min".
    static func summary(_ rows: [LibraryRow]) -> String {
        let count = rows.count == 1 ? "1 item" : "\(rows.count) itens"
        let seconds = rows.reduce(0) { $0 + $1.durationSeconds }
        let minutes = max(1, Int((seconds / 60).rounded(.up)))
        let approximate = rows.contains { !$0.hasRealDuration } ? "cerca de " : ""
        return "\(count) · \(approximate)\(minutes) min"
    }
}

/// Cartão "Ouvir hoje" no topo da Biblioteca (R25): quantos itens, quanto
/// tempo e "Tocar tudo". Tocar no cartão abre a T24.
struct ListenTodayCard: View {
    let rows: [LibraryRow]
    let onOpen: () -> Void
    let onPlayAll: () -> Void

    /// Cartão.
    var body: some View {
        HStack(spacing: 12) {
            Button(action: onOpen) {
                HStack(spacing: 12) {
                    Image(systemName: "list.bullet")
                        .font(.title3)
                        .frame(width: 44, height: 44)
                        .background(Color(uiColor: .tertiarySystemFill), in: RoundedRectangle(cornerRadius: 10))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(ListenTodayCopy.title).font(.headline)
                        Text(ListenTodayCopy.summary(rows)).font(.footnote).foregroundStyle(.secondary)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityElement(children: .combine)
            Button(action: onPlayAll) {
                Label(ListenTodayCopy.playAll, systemImage: "play.fill")
                    .font(.subheadline.weight(.semibold))
            }
            .buttonStyle(.borderedProminent)
            .tint(Color.primary)
            .foregroundStyle(Color(uiColor: .systemBackground))
        }
        .padding(.vertical, 6)
    }
}
