import SwiftUI
import UIKit

/// Arquivo exportado pronto para a folha de compartilhamento.
struct ExportedFile: Identifiable {
    let url: URL
    var id: URL { url }
}

/// Folha de compartilhamento do áudio exportado (R15). Ao fechar, apaga o
/// arquivo temporário.
struct ExportShareSheet: UIViewControllerRepresentable {
    let file: ExportedFile
    let onClose: () -> Void

    /// Cria a folha do sistema com o arquivo.
    func makeUIViewController(context: Context) -> UIActivityViewController {
        let controller = UIActivityViewController(activityItems: [file.url], applicationActivities: nil)
        controller.completionWithItemsHandler = { _, _, _, _ in
            AudioExporter.cleanUp(file.url)
            onClose()
        }
        return controller
    }

    /// Nada a atualizar.
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

/// Exporta o áudio do item e devolve o arquivo para a folha (R15).
@MainActor
enum ExportAction {
    /// E12 — exportação falhou (seção 15).
    static let failureMessage = "Não foi possível exportar o áudio. Tente de novo."

    /// Lê o item no store e exporta; nulo se a R15 não permitir ou falhar.
    static func run(itemID: UUID, store: GenerationStore) async -> ExportedFile? {
        guard let snapshot = try? await store.playerSnapshot(itemID: itemID),
              let url = try? await AudioExporter.export(snapshot) else { return nil }
        return ExportedFile(url: url)
    }
}
