import SwiftUI
import UniformTypeIdentifiers

/// Folha de adicionar: T3 Adicionar (colar link ou escolher documento) →
/// T4 Lendo a página → T5 Revisar e salvar (épico 8.2, telas no 8.9).
struct AddFlowView: View {
    let services: AppServices
    /// Fim do fluxo: item salvo e se o áudio foi criado (abre o player).
    let onDone: (UUID, Bool) -> Void
    @State private var link = ""
    @State private var errorMessage: String?
    @State private var reading: URL?
    @State private var shortDocument: ImportedDocument?
    @State private var review: ReviewModel?
    @State private var pickingFile = false
    @State private var readingTask: Task<Void, Never>?
    @State private var batch: LinkList?
    @Environment(\.dismiss) private var dismiss

    /// Uma das três etapas.
    var body: some View {
        if let batch {
            BatchImportView(list: batch,
                            importer: BatchImporter(repository: services.library, badges: services.badges)) {
                services.libraryChanged()
                dismiss()
            }
        } else if let review {
            ReviewView(model: review, library: services.library, generations: services.generations,
                       enqueue: { await services.enqueue($0) },
                       onFinish: { saved in
                           services.libraryChanged()
                           if let saved { onDone(saved, false) } else { self.review = nil }
                       },
                       onAudioCreated: { onDone($0, true) })
        } else if let url = reading {
            readingView(url)
        } else {
            inputView
        }
    }

    /// T3 — Adicionar.
    private var inputView: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 16) {
                TextField("Cole um link", text: $link, axis: .vertical)
                    .font(.title3)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .lineLimit(1...4)
                    .padding()
                    .background(Color(uiColor: .secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12))
                if let errorMessage {
                    Text(errorMessage)
                        .font(.footnote)
                        .foregroundStyle(.red)
                }
                HStack {
                    Button { pickingFile = true } label: {
                        VStack(spacing: 6) {
                            Image(systemName: "doc")
                                .font(.title3)
                                .frame(width: 52, height: 52)
                                .background(Color(uiColor: .secondarySystemFill), in: Circle())
                            Text("Documento").font(.footnote)
                        }
                    }
                    .foregroundStyle(Color.primary)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Escolher documento")
                    .accessibilityAddTraits(.isButton)
                    Spacer()
                    Button {
                        link = UIPasteboard.general.string ?? link
                    } label: {
                        VStack(spacing: 6) {
                            Image(systemName: "doc.on.clipboard")
                                .font(.title3)
                                .frame(width: 52, height: 52)
                                .background(Color(uiColor: .label), in: Circle())
                                .foregroundStyle(Color(uiColor: .systemBackground))
                            Text("Colar").font(.footnote).foregroundStyle(Color.primary)
                        }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Colar")
                    .accessibilityAddTraits(.isButton)
                }
                Spacer()
            }
            .padding(20)
            .navigationTitle("Adicionar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Continuar", action: startReading)
                        .disabled(URLCleaner.parse(link) == nil)
                }
            }
            .fileImporter(isPresented: $pickingFile, allowedContentTypes: DocumentImporter.acceptedTypes) { result in
                importFile(result)
            }
        }
        .presentationDetents([.medium, .large])
    }

    /// T4 — Lendo a página: indicador, domínio e Cancelar; alerta E3.
    private func readingView(_ url: URL) -> some View {
        NavigationStack {
            VStack(spacing: 12) {
                ProgressView()
                Text("Lendo a página…").font(.headline)
                if let domain = URLCleaner.domain(of: url) {
                    Text(domain).font(.footnote).foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancelar") {
                        readingTask?.cancel()
                        reading = nil
                    }
                }
            }
            .alert("Encontramos pouco texto nesta página. Ela pode exigir login ou assinatura.",
                   isPresented: Binding(get: { shortDocument != nil }, set: { if !$0 { shortDocument = nil } })) {
                Button("Salvar mesmo assim") {
                    if let document = shortDocument { review = ReviewModel(document: document) }
                }
                Button("Cancelar", role: .cancel) { reading = nil }
            }
        }
    }

    /// "Continuar": lê a página (E1, E2, E5; E3 com "Salvar mesmo assim").
    private func startReading() {
        guard let url = URLCleaner.parse(link) else { return }
        errorMessage = nil
        reading = url
        readingTask = Task {
            do {
                let document = try await ArticleExtractor().extract(from: url)
                guard !Task.isCancelled else { return }
                if document.isShortText {
                    shortDocument = document
                } else {
                    review = ReviewModel(document: document)
                }
            } catch {
                guard !Task.isCancelled else { return }
                errorMessage = ImportError.from(error).message
                reading = nil
            }
        }
    }

    /// Lê `.txt`/`.csv` e devolve a lista de links, se o arquivo for uma (R24).
    private func linkList(at url: URL) -> LinkList? {
        guard ["txt", "csv", "text"].contains(url.pathExtension.lowercased()) else { return nil }
        let accessing = url.startAccessingSecurityScopedResource()
        defer { if accessing { url.stopAccessingSecurityScopedResource() } }
        let isCSV = url.pathExtension.lowercased() == "csv"
        guard let data = try? Data(contentsOf: url), let text = try? PlainExtractor.decode(data),
              LinkListParser.isLinkList(text, isCSV: isCSV) else { return nil }
        let existing = (try? services.library.existingSourceURLs()) ?? []
        return LinkListParser.parse(text, existing: existing, isCSV: isCSV)
    }

    /// Documento escolhido no Arquivos: lista de links (R24) abre a T23;
    /// os demais, E4, E5, E6 ou revisão.
    private func importFile(_ result: Result<URL, any Error>) {
        do {
            let url = try result.get()
            if let list = linkList(at: url) {
                batch = list
                errorMessage = nil
                return
            }
            review = ReviewModel(document: try DocumentImporter.importDocument(at: url))
            errorMessage = nil
        } catch let error as ImportError {
            errorMessage = error.message
        } catch {
            errorMessage = ImportError.formatoNaoAceito.message
        }
    }
}
