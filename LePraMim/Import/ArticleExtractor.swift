import Foundation
import UIKit
import WebKit

/// Extração de artigo da web: `WKWebView` fora da tela, sem cookies
/// persistentes (seção 20.3), com o Mozilla Readability.js embarcado (seção 4).
@MainActor
final class ArticleExtractor: NSObject {
    /// Timeout para carregar a página (seção 17.2).
    static let timeout: Duration = .seconds(20)

    private var webView: WKWebView?
    private var navigationContinuation: CheckedContinuation<Void, any Error>?

    /// Baixa a página e extrai o artigo.
    /// - Parameter url: link colado (já passa pela R1 aqui).
    /// - Returns: documento com título, autor, texto limpo (R3), domínio,
    ///   idioma (R22) e capa (`og:image` a 300 px).
    /// - Throws: `ImportError` E1 (sem internet), E2 (não carregou ou timeout),
    ///   E5 (texto grande demais).
    func extract(from url: URL) async throws -> ImportedDocument {
        let cleanURL = URLCleaner.clean(url)
        try await load { $0.load(URLRequest(url: cleanURL, timeoutInterval: 20)) }
        return try await readArticle(url: cleanURL, origem: .link)
    }

    /// Extrai o artigo de um HTML já baixado (o que a Share Extension recebeu
    /// do Safari, com o login da pessoa — RK7), sem ir à rede para o texto.
    func extract(html: String, url: URL, origem: OrigemItem = .compartilhamento) async throws -> ImportedDocument {
        let cleanURL = URLCleaner.clean(url)
        try await load { $0.loadHTMLString(html, baseURL: cleanURL) }
        return try await readArticle(url: cleanURL, origem: origem)
    }

    /// Cria a web view fora da tela, roda o carregamento e espera o fim da
    /// navegação ou o timeout de 20 s.
    private func load(_ start: (WKWebView) -> Void) async throws {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        configuration.mediaTypesRequiringUserActionForPlayback = .all
        let view = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 844), configuration: configuration)
        view.navigationDelegate = self
        webView = view
        let timeoutTask = Task { [weak self] in
            try await Task.sleep(for: Self.timeout)
            self?.finishNavigation(with: ImportError.paginaNaoCarregou)
        }
        defer { timeoutTask.cancel() }
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                navigationContinuation = continuation
                start(view)
            }
        } onCancel: {
            Task { @MainActor [weak self] in self?.finishNavigation(with: CancellationError()) }
        }
    }

    /// Injeta o Readability.js, lê o resultado e monta o documento.
    private func readArticle(url: URL, origem: OrigemItem) async throws -> ImportedDocument {
        defer { webView = nil }
        guard let webView else { throw ImportError.paginaNaoCarregou }
        let raw = try await webView.evaluateJavaScript(Self.readabilityScript + Self.extractionScript)
        guard let json = raw as? String,
              let payload = try? JSONDecoder().decode(ReadabilityPayload.self, from: Data(json.utf8)) else {
            throw ImportError.paginaNaoCarregou
        }
        let blocks = payload.blocks.map { TextBlock($0.text, isHeading: $0.heading) }
        let text = TextCleaner.clean(blocks: blocks)
        try ImportValidation.checkSize(text)
        let title = [payload.title, payload.documentTitle]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .first { !$0.isEmpty } ?? URLCleaner.domain(of: url) ?? url.absoluteString
        let cover = await Self.downloadCover(payload.image, relativeTo: url)
        return ImportedDocument(
            titulo: title,
            autor: payload.byline?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
            texto: text,
            origem: origem,
            urlOrigem: url.absoluteString,
            dominio: URLCleaner.domain(of: url),
            idioma: LanguageDetector.detect(text),
            imagemCapa: cover
        )
    }

    /// Encerra a espera da navegação uma única vez (sucesso, erro ou timeout).
    private func finishNavigation(with error: (any Error)?) {
        guard let continuation = navigationContinuation else { return }
        navigationContinuation = nil
        if let error {
            webView?.stopLoading()
            continuation.resume(throwing: error)
        } else {
            continuation.resume()
        }
    }

    /// Baixa a `og:image` e reduz para 300 px de largura (seção 7.2). Falha
    /// silenciosa: sem capa o item usa o ícone do tipo.
    private static func downloadCover(_ address: String?, relativeTo base: URL) async -> Data? {
        guard let address, let url = URL(string: address, relativeTo: base), url.scheme?.hasPrefix("http") == true else {
            return nil
        }
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 10
        guard let (data, _) = try? await URLSession(configuration: configuration).data(from: url),
              let image = UIImage(data: data) else { return nil }
        let width: CGFloat = 300
        let scale = min(1, width / max(image.size.width, 1))
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let resized = UIGraphicsImageRenderer(size: size, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }
        return resized.jpegData(compressionQuality: 0.8)
    }

    /// Conteúdo do Readability.js embarcado em `Resources/Readability/`.
    private static let readabilityScript: String = {
        guard let url = Bundle.main.url(forResource: "Readability", withExtension: "js"),
              let source = try? String(contentsOf: url, encoding: .utf8) else { return "" }
        return source + "\n"
    }()

    /// Roda o Readability sobre uma cópia do documento e devolve, em JSON,
    /// título, autor, `og:image` e os blocos (parágrafos e títulos) do artigo,
    /// na ordem. Sem artigo detectado, cai no texto do `<body>`.
    private static let extractionScript = """
    (function() {
      var og = document.querySelector('meta[property="og:image"], meta[name="og:image"]');
      var article = null;
      try { article = new Readability(document.cloneNode(true)).parse(); } catch (e) {}
      var root = document.createElement('div');
      if (article && article.content) { root.innerHTML = article.content; } else if (document.body) {
        root.innerHTML = document.body.innerHTML;
      }
      var blocks = [];
      root.querySelectorAll('h1,h2,h3,h4,h5,h6,p,li,blockquote,pre').forEach(function(el) {
        if (el.querySelector('p,li,blockquote,pre')) { return; }
        var text = (el.innerText || el.textContent || '').trim();
        if (text) { blocks.push({ text: text, heading: /^H[1-6]$/.test(el.tagName) }); }
      });
      if (blocks.length === 0) {
        (root.innerText || root.textContent || '').split(/\\n\\s*\\n/).forEach(function(t) {
          t = t.trim(); if (t) { blocks.push({ text: t, heading: false }); }
        });
      }
      return JSON.stringify({
        title: article ? article.title : null,
        documentTitle: document.title || null,
        byline: article ? article.byline : null,
        image: og ? og.content : null,
        blocks: blocks
      });
    })();
    """
}

extension ArticleExtractor: WKNavigationDelegate {
    /// Página carregou: libera a leitura do artigo.
    nonisolated func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        MainActor.assumeIsolated { finishNavigation(with: nil) }
    }

    /// Falha ao começar a carregar (sem rede, DNS, TLS): E1 ou E2.
    nonisolated func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: any Error) {
        MainActor.assumeIsolated { finishNavigation(with: ImportError.from(error)) }
    }

    /// Falha no meio do carregamento: E1 ou E2.
    nonisolated func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: any Error) {
        MainActor.assumeIsolated { finishNavigation(with: ImportError.from(error)) }
    }

    /// Resposta HTTP de erro (4xx/5xx) na página principal: E2.
    nonisolated func webView(
        _ webView: WKWebView, decidePolicyFor navigationResponse: WKNavigationResponse,
        decisionHandler: @escaping @MainActor @Sendable (WKNavigationResponsePolicy) -> Void
    ) {
        MainActor.assumeIsolated {
            if navigationResponse.isForMainFrame, let http = navigationResponse.response as? HTTPURLResponse,
               http.statusCode >= 400 {
                decisionHandler(.cancel)
                finishNavigation(with: ImportError.paginaNaoCarregou)
            } else {
                decisionHandler(.allow)
            }
        }
    }
}

/// Formato do JSON devolvido pelo script de extração.
private struct ReadabilityPayload: Decodable {
    struct Block: Decodable {
        let text: String
        let heading: Bool
    }

    let title: String?
    let documentTitle: String?
    let byline: String?
    let image: String?
    let blocks: [Block]
}

private extension String {
    /// Nulo quando a string é vazia.
    var nilIfEmpty: String? { isEmpty ? nil : self }
}
