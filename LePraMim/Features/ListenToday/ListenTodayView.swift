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
                ForEach(Array(rows.enumerated()), id: \.element.id) { index, row in
                    Button {
                        Task {
                            await services.playListenToday(startAt: index)
                            onPlay()
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            LibraryRowView(row: row)
                            if !row.hasAudio {
                                Text(ListenTodayCopy.noAudio).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .foregroundStyle(Color.primary)
                }
                .onMove { source, destination in
                    services.moveListenToday(fromOffsets: source, toOffset: destination)
                    reload()
                }
                .onDelete { offsets in
                    offsets.map { rows[$0].id }.forEach(services.removeFromListenToday)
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
                        Task {
                            await services.playListenToday()
                            onPlay()
                        }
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
