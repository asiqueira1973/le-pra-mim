import SwiftUI

/// T23 — Importar links (folha, épico 8.13): quantidade e avisos (B1–B3),
/// "Importar" (B4), progresso com Cancelar (B5) e resultado (B6).
struct BatchImportView: View {
    let list: LinkList
    @State var importer: BatchImporter
    /// Fim: volta à Biblioteca.
    let onDone: () -> Void

    /// Antes, durante e depois da importação.
    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                if importer.isFinished {
                    Text(BatchCopy.result(imported: importer.imported, failed: importer.failed))
                        .font(.headline)
                } else if importer.isRunning {
                    Text(BatchCopy.progress(importer.current, of: importer.total))
                        .font(.headline)
                    ProgressView(value: Double(max(0, importer.current - 1)), total: Double(max(1, importer.total)))
                        .tint(Color.accentColor)
                } else {
                    Text(BatchCopy.found(list.found))
                        .font(.headline)
                    if list.truncated {
                        Text(BatchCopy.limit).font(.body).foregroundStyle(.secondary)
                    }
                    if list.alreadyInLibrary > 0 {
                        Text(BatchCopy.alreadyInLibrary(list.alreadyInLibrary)).font(.body).foregroundStyle(.secondary)
                    }
                }
                Spacer()
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
            .navigationTitle("Importar links")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if !importer.isFinished {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancelar") {
                            if importer.isRunning { importer.cancel() } else { onDone() }
                        }
                    }
                }
            }
            .safeAreaInset(edge: .bottom) {
                Group {
                    if importer.isFinished {
                        Button(action: onDone) { Text("OK").frame(maxWidth: .infinity) }
                            .primaryAction()
                    } else if !importer.isRunning {
                        Button {
                            Task { await importer.run(list.links) }
                        } label: {
                            Text(BatchCopy.importButton).frame(maxWidth: .infinity)
                        }
                        .primaryAction()
                        .disabled(list.links.isEmpty)
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 8)
            }
        }
        .interactiveDismissDisabled(importer.isRunning)
    }
}
