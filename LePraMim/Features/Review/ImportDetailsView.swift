import SwiftUI

/// T8 — Detalhes da importação: método, endereço ou arquivo, caracteres,
/// idioma (R22) e data; abre o endereço no Safari.
struct ImportDetailsView: View {
    let document: ImportedDocument
    var importedAt = Date()
    @Environment(\.openURL) private var openURL

    /// Lista de detalhes.
    var body: some View {
        List {
            Section {
                LabeledContent("Método", value: Self.method(document.origem))
                if let url = document.urlOrigem {
                    LabeledContent("Endereço", value: url)
                } else if let file = document.nomeArquivo {
                    LabeledContent("Arquivo", value: file)
                }
                LabeledContent("Caracteres", value: Estimates.inteiro(document.texto.count))
                LabeledContent("Idioma", value: Self.languageName(document.idioma))
                LabeledContent("Importado em", value: importedAt.formatted(date: .abbreviated, time: .shortened))
            }
            if let address = document.urlOrigem, let url = URL(string: address) {
                Section {
                    Button("Abrir no Safari") { openURL(url) }
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Detalhes da importação")
        .navigationBarTitleDisplayMode(.inline)
    }

    /// Nome do método de importação (Link / Compartilhamento / Documento).
    static func method(_ origem: OrigemItem) -> String {
        switch origem {
        case .link: "Link"
        case .compartilhamento: "Compartilhamento"
        case .documento: "Documento"
        }
    }

    /// Nome do idioma em português; nulo é tratado como pt-BR (R22).
    static func languageName(_ code: String?) -> String {
        let locale = Locale(identifier: "pt_BR")
        return locale.localizedString(forIdentifier: code ?? "pt-BR")?.capitalized(with: locale) ?? (code ?? "pt-BR")
    }
}
