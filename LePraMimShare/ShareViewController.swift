import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Controlador da Share Extension (tela T22, regra R4).
/// Lê o link (e, no Safari, o HTML da página), grava um JSON na caixa de
/// entrada do App Group e mostra "Salvo no Lê pra Mim". Não extrai nem gera:
/// isso fica para o app, ao ficar ativo.
final class ShareViewController: UIViewController {
    private let state = ShareState()

    /// Monta a folha e começa a gravação.
    override func viewDidLoad() {
        super.viewDidLoad()
        let host = UIHostingController(rootView: ShareSheetView(state: state) { [weak self] in
            self?.extensionContext?.completeRequest(returningItems: nil)
        })
        addChild(host)
        host.view.frame = view.bounds
        host.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(host.view)
        host.didMove(toParent: self)
        Task { await save() }
    }

    /// Lê o que foi compartilhado e grava na caixa de entrada; atualiza a folha
    /// para sucesso (SH1) ou erro (SH2).
    private func save() async {
        let items = (extensionContext?.inputItems as? [NSExtensionItem]) ?? []
        let providers = items.flatMap { $0.attachments ?? [] }
        guard let shared = await SharedPage.read(from: providers) else {
            state.status = .failed
            return
        }
        // Sem o container do App Group o app nunca acharia o arquivo: SH2 (R4).
        guard let container = AppGroup.sharedContainerURL() else {
            state.status = .failed
            return
        }
        do {
            let folder = InboxFolder(url: container.appending(path: "Inbox", directoryHint: .isDirectory))
            try folder.write(InboxEntry(url: shared.url, html: shared.html, titulo: shared.title, recebidoEm: Date()))
            state.status = .saved
        } catch {
            state.status = .failed
        }
    }
}

/// O que veio do Compartilhar: endereço e, quando houver, título e HTML.
struct SharedPage {
    let url: String
    let title: String?
    let html: String?

    /// Procura primeiro o resultado do `SharePreprocessing.js` (Safari); sem
    /// ele, um link (URL, texto ou dados) e, por fim, o primeiro link de um
    /// texto compartilhado (R23).
    /// - Returns: a página, ou nulo se não houver link http(s) (SH2).
    @MainActor
    static func read(from providers: [NSItemProvider]) async -> SharedPage? {
        let propertyList = UTType.propertyList.identifier
        for provider in providers where provider.hasItemConformingToTypeIdentifier(propertyList) {
            if let item = try? await provider.loadItem(forTypeIdentifier: propertyList),
               let dictionary = item as? NSDictionary,
               let results = dictionary[NSExtensionJavaScriptPreprocessingResultsKey] as? [String: Any],
               let url = results["url"] as? String, url.hasPrefix("http") {
                return SharedPage(url: url, title: results["title"] as? String, html: results["html"] as? String)
            }
        }
        // Link (Substack, Medium e outros) e texto com link (X, LinkedIn), R23.
        // Só texto puro: `public.text` incluiria HTML/RTF, onde o primeiro link
        // pode ser de um script ou estilo e não do artigo.
        for type in [UTType.url.identifier, UTType.plainText.identifier] {
            for provider in providers where provider.hasItemConformingToTypeIdentifier(type) {
                if let item = try? await provider.loadItem(forTypeIdentifier: type),
                   let url = SharedLinkExtractor.webURL(fromSharedItem: item) {
                    return SharedPage(url: url.absoluteString, title: nil, html: nil)
                }
            }
        }
        return nil
    }
}

/// Estado da folha: gravando, salvo ou erro.
@MainActor
@Observable
final class ShareState {
    /// Etapa da folha.
    enum Status { case saving, saved, failed }
    var status: Status = .saving
}

/// Folha pequena da extensão (T22) com a copy SH1/SH2 (seção 15).
struct ShareSheetView: View {
    let state: ShareState
    let onDone: () -> Void

    /// Ícone, mensagem e botão OK; indicador enquanto grava.
    var body: some View {
        VStack(spacing: 16) {
            switch state.status {
            case .saving:
                ProgressView()
            case .saved:
                Image(systemName: "checkmark.circle.fill")
                    .font(.largeTitle)
                    .foregroundStyle(.primary)
                    .accessibilityHidden(true)
                Text("Salvo no Lê pra Mim")
                    .font(.headline)
            case .failed:
                Image(systemName: "exclamationmark.circle")
                    .font(.largeTitle)
                    .foregroundStyle(.red)
                    .accessibilityHidden(true)
                Text("Não foi possível salvar. Abra o Lê pra Mim e cole o link.")
                    .font(.body)
                    .multilineTextAlignment(.center)
            }
            if state.status != .saving {
                Button(action: onDone) {
                    Text("OK").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .controlSize(.large)
                // Mesma regra da seção 16: pílula na cor do texto, sem segundo acento.
                .tint(Color(uiColor: .label))
                .foregroundStyle(Color(uiColor: .systemBackground))
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(uiColor: .systemBackground))
    }
}
