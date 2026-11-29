import SwiftUI

/// T24 — Ouvir hoje: a fila na ordem, com arrastar para reordenar, deslizar
/// para remover, "Tocar tudo" e "Limpar lista" (R25).
struct ListenTodayView: View {
    let services: AppServices
    /// Começou a tocar: a Biblioteca fecha a folha e abre o player.
    let onPlay: () -> Void
    @State private var rows: [LibraryRow] = []
    @State private var confirmClear = false
    @Environment(\.dismiss) private var dismiss

    /// Lista.
    var body: some View {
        NavigationStack {
            List {
                ForEach(rows) { row in
                    Button {
                        Task { if await services.playListenToday(from: row.id) { onPlay() } }
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            LibraryRowView(row: row)
                            if !row.hasAudio {
                                Text(ListenTodayCopy.noAudio).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .foregroundStyle(Color.primary)
                    // Item sem áudio não toca: tocar nele não pode abrir outro item.
                    .disabled(!row.hasAudio)
                    .swipeActions(edge: .trailing) {
                        Button(ListenTodayCopy.removeShort, role: .destructive) {
                            services.removeFromListenToday(row.id)
                            reload()
                        }
                    }
                }
                .onMove { source, destination in
                    services.moveListenToday(visible: rows.map(\.id), fromOffsets: source, toOffset: destination)
                    reload()
                }
            }
            .listStyle(.plain)
            .navigationTitle(ListenTodayCopy.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("OK") { dismiss() }
                }
                ToolbarItem(placement: .bottomBar) {
                    Button(ListenTodayCopy.clear, role: .destructive) { confirmClear = true }
                        .disabled(rows.isEmpty)
                }
                ToolbarItem(placement: .bottomBar) {
                    Button {
                        Task { if await services.playListenToday() { onPlay() } }
                    } label: {
                        Label(ListenTodayCopy.playAll, systemImage: "play.fill")
                    }
                    .disabled(rows.isEmpty)
                }
            }
            .alert(ListenTodayCopy.clearConfirmation, isPresented: $confirmClear) {
                Button("Limpar", role: .destructive) {
                    services.clearListenToday()
                    dismiss()
                }
                Button("Cancelar", role: .cancel) {}
            }
        }
        .task(id: services.libraryVersion) { reload() }
    }

    /// Relê a fila.
    private func reload() {
        rows = services.queries.rows(ids: services.listenToday.ids)
    }
}
