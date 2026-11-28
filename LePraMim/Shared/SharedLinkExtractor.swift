import Foundation

/// Tira o link de um texto compartilhado (regra R23). Só Foundation: compila
/// no app e na Share Extension.
enum SharedLinkExtractor {
    /// Primeiro link `http`/`https` do texto, ou nulo. Usa o detector de links
    /// do sistema e tira pontuação que ficou grudada no fim.
    static func firstWebURL(in text: String) -> URL? {
        guard let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) else { return nil }
        let range = NSRange(text.startIndex..., in: text)
        for match in detector.matches(in: text, options: [], range: range) {
            guard let url = match.url, let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https",
                  url.host() != nil else { continue }
            return trimmed(url)
        }
        return nil
    }

    /// Link web de um item vindo do Compartilhar, que cada app entrega de um
    /// jeito: `URL`, texto (`String`/`NSString`) ou bytes de texto (`Data`).
    /// Arquivo local (`file://`) não conta.
    static func webURL(fromSharedItem item: Any) -> URL? {
        if let url = item as? URL {
            return url.scheme?.lowercased().hasPrefix("http") == true ? url : nil
        }
        if let text = item as? String { return firstWebURL(in: text) }
        if let text = item as? NSString { return firstWebURL(in: text as String) }
        if let data = item as? Data, let text = String(data: data, encoding: .utf8) { return firstWebURL(in: text) }
        return nil
    }

    /// Remove `.`, `,`, `;`, `:`, `!`, `?`, `)` e aspas do fim do endereço.
    private static func trimmed(_ url: URL) -> URL {
        var address = url.absoluteString
        while let last = address.last, ".,;:!?)\"'”»".contains(last) { address.removeLast() }
        return URL(string: address) ?? url
    }
}
