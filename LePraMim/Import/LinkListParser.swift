import Foundation

/// Lista de links pronta para importar (T23, R24).
struct LinkList: Sendable, Equatable {
    /// Links a importar, na ordem do arquivo (no máximo 20).
    let links: [URL]
    /// Links diferentes encontrados no arquivo (B1).
    let found: Int
    /// Quantos já estavam na biblioteca e serão pulados (B3).
    let alreadyInLibrary: Int
    /// Havia mais de 20 links novos (B2).
    let truncated: Bool
}

/// Reconhece e lê arquivos com um link por linha (regra R24, `Import/LinkListParser`).
enum LinkListParser {
    /// Máximo de links por arquivo (R24, decisão de 28/11/2026).
    static let limit = 20

    /// Diz se o texto é uma lista de links: todas as linhas não vazias são um
    /// link `http(s)`. Em `.csv`, vale a primeira coluna e uma linha de
    /// cabeçalho no topo é aceita; em `.txt`, a linha inteira.
    static func isLinkList(_ text: String, isCSV: Bool) -> Bool {
        let lines = nonEmptyLines(text)
        guard !lines.isEmpty else { return false }
        let hasHeader = isCSV && lines.count > 1 && link(in: lines[0], isCSV: true) == nil
        let body = hasHeader ? Array(lines.dropFirst()) : lines
        return !body.isEmpty && body.allSatisfy { link(in: $0, isCSV: isCSV) != nil }
    }

    /// Lê a lista: limpa cada link (R1), tira repetidos, pula os que já estão
    /// na biblioteca (`urlOrigem`) e fica com os primeiros 20 novos.
    static func parse(_ text: String, existing: Set<String>, isCSV: Bool) -> LinkList {
        var seen = Set<String>()
        var unique: [URL] = []
        for line in nonEmptyLines(text) {
            guard let url = link(in: line, isCSV: isCSV) else { continue }
            let clean = URLCleaner.clean(url)
            if seen.insert(clean.absoluteString).inserted { unique.append(clean) }
        }
        let new = unique.filter { !existing.contains($0.absoluteString) }
        return LinkList(links: Array(new.prefix(limit)), found: unique.count,
                        alreadyInLibrary: unique.count - new.count, truncated: new.count > limit)
    }

    /// Link `http(s)` da linha: em `.txt`, a linha inteira (vírgula e ponto e
    /// vírgula fazem parte do endereço); em `.csv`, a primeira coluna — entre
    /// aspas, tudo até a aspa que fecha; sem aspas, até a primeira `,` ou `;`.
    static func link(in line: String, isCSV: Bool) -> URL? {
        let candidate = isCSV ? firstCSVCell(line) : line.trimmingCharacters(in: .whitespaces)
        guard !candidate.contains(" "), let url = URL(string: candidate),
              let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https",
              let host = url.host(), host.contains(".") else { return nil }
        return url
    }

    /// Primeira coluna de uma linha CSV, respeitando aspas.
    private static func firstCSVCell(_ line: String) -> String {
        let trimmed = line.trimmingCharacters(in: .whitespaces)
        if let quote = trimmed.first, quote == "\"" || quote == "'" {
            let rest = trimmed.dropFirst()
            return String(rest.prefix { $0 != quote })
        }
        let cell = trimmed.split(whereSeparator: { $0 == "," || $0 == ";" }).first.map(String.init) ?? trimmed
        return cell.trimmingCharacters(in: .whitespaces)
    }

    /// Linhas com conteúdo, sem espaços nas pontas (aceita fim de linha do Windows).
    private static func nonEmptyLines(_ text: String) -> [String] {
        text.replacingOccurrences(of: "\r\n", with: "\n").components(separatedBy: "\n")
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
    }
}

/// Copy da T23 (seção 15, B1–B6), no singular e no plural.
enum BatchCopy {
    /// B1 — "<n> links encontrados".
    static func found(_ count: Int) -> String {
        count == 1 ? "1 link encontrado" : "\(count) links encontrados"
    }

    /// B2 — limite de 20.
    static let limit = "Só os primeiros 20 serão importados."

    /// B3 — já na biblioteca.
    static func alreadyInLibrary(_ count: Int) -> String {
        count == 1 ? "1 já está na biblioteca e será pulado." : "\(count) já estão na biblioteca e serão pulados."
    }

    /// B4 — botão.
    static let importButton = "Importar"

    /// B5 — progresso.
    static func progress(_ current: Int, of total: Int) -> String {
        "Importando \(current) de \(total)…"
    }

    /// B6 — resultado; a segunda frase só aparece com falhas.
    static func result(imported: Int, failed: Int) -> String {
        let first = imported == 1 ? "1 item importado." : "\(imported) itens importados."
        guard failed > 0 else { return first }
        return first + " " + (failed == 1 ? "1 link não abriu." : "\(failed) links não abriram.")
    }
}
