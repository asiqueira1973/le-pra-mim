import Foundation

/// Limpeza de URL antes de salvar `urlOrigem` (regra R1).
enum URLCleaner {
    /// Parâmetros de rastreamento removidos pela R1 (além de todo `utm_*`).
    static let trackingParameters: Set<String> = ["r", "ref", "fbclid", "gclid", "mc_cid", "mc_eid"]

    /// Remove da URL os parâmetros `utm_*`, `r`, `ref`, `fbclid`, `gclid`,
    /// `mc_cid` e `mc_eid`, mantendo todo o resto (R1). Sem parâmetro restante,
    /// a URL fica sem `?`.
    /// - Parameter url: URL recebida (colada ou compartilhada).
    /// - Returns: a URL limpa.
    static func clean(_ url: URL) -> URL {
        guard var components = URLComponents(url: url, resolvingAgainstBaseURL: false),
              let items = components.queryItems else { return url }
        let kept = items.filter { item in
            let name = item.name.lowercased()
            return !name.hasPrefix("utm_") && !trackingParameters.contains(name)
        }
        components.queryItems = kept.isEmpty ? nil : kept
        return components.url ?? url
    }

    /// Lê o texto colado na tela Adicionar como URL http(s). Aceita endereço
    /// sem esquema (`exemplo.com/artigo`), completando com `https://`.
    /// - Returns: a URL, ou nulo se o texto não for um endereço web.
    static func parse(_ text: String) -> URL? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !trimmed.contains(" ") else { return nil }
        let withScheme = trimmed.contains("://") ? trimmed : "https://" + trimmed
        guard let url = URL(string: withScheme),
              let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https",
              let host = url.host(), host.contains(".") else { return nil }
        return url
    }

    /// Domínio exibido na biblioteca (ex.: `alexandresiqueira.substack.com`),
    /// sem o `www.` inicial.
    static func domain(of url: URL) -> String? {
        guard let host = url.host()?.lowercased() else { return nil }
        return host.hasPrefix("www.") ? String(host.dropFirst(4)) : host
    }
}
