import Foundation

/// O que a Share Extension grava na caixa de entrada do App Group (regra R4):
/// `{url, html?, titulo?, recebidoEm}` em JSON, um arquivo por compartilhamento.
/// Só Foundation: compila no app e na extensão.
struct InboxEntry: Codable, Sendable, Equatable {
    /// HTML acima disto é cortado (RK10), para a extensão não estourar memória.
    static let maximumHTMLBytes = 5 * 1024 * 1024

    let url: String
    let html: String?
    let titulo: String?
    let recebidoEm: Date

    /// Cria a entrada, cortando o HTML em 5 MB (R4, RK10).
    init(url: String, html: String?, titulo: String?, recebidoEm: Date) {
        self.url = url
        self.html = html.map(Self.truncate)
        self.titulo = titulo
        self.recebidoEm = recebidoEm
    }

    /// Corta o texto em até 5 MB de UTF-8 sem partir um caractere no meio.
    static func truncate(_ html: String) -> String {
        guard html.utf8.count > maximumHTMLBytes else { return html }
        var bytes = Array(html.utf8.prefix(maximumHTMLBytes))
        while !bytes.isEmpty, String(bytes: bytes, encoding: .utf8) == nil { bytes.removeLast() }
        return String(bytes: bytes, encoding: .utf8) ?? ""
    }
}

/// Gravação e leitura dos arquivos da caixa de entrada (`Inbox/`).
struct InboxFolder: Sendable {
    let url: URL

    /// Cria o acesso sobre a pasta informada (padrão: `Inbox/` do App Group).
    init(url: URL = AppGroup.inboxFolderURL()) {
        self.url = url
    }

    /// Grava uma entrada como `<recebidoEm em ms>-<uuid>.json` (R4). O nome
    /// começa pelo instante para a ordem de chegada sobreviver a empates.
    /// - Returns: a URL do arquivo gravado.
    @discardableResult
    func write(_ entry: InboxEntry) throws -> URL {
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        let millis = Int(entry.recebidoEm.timeIntervalSince1970 * 1000)
        let file = url.appending(path: "\(millis)-\(UUID().uuidString).json")
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        try encoder.encode(entry).write(to: file, options: .atomic)
        return file
    }

    /// Lê as entradas em ordem de chegada (`recebidoEm`, depois nome do arquivo).
    /// Arquivo ilegível volta com `entry` nulo, para ser descartado.
    func pending() -> [(file: URL, entry: InboxEntry?)] {
        let files = (try? FileManager.default.contentsOfDirectory(at: url, includingPropertiesForKeys: nil)) ?? []
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return files
            .filter { $0.pathExtension == "json" }
            .map { file in (file, (try? Data(contentsOf: file)).flatMap { try? decoder.decode(InboxEntry.self, from: $0) }) }
            .sorted { lhs, rhs in
                let left = lhs.entry?.recebidoEm ?? .distantPast
                let right = rhs.entry?.recebidoEm ?? .distantPast
                return left == right ? lhs.file.lastPathComponent < rhs.file.lastPathComponent : left < right
            }
    }

    /// Apaga um arquivo já processado (seção 20.1: `Inbox/` é limpo após processar).
    func remove(_ file: URL) {
        try? FileManager.default.removeItem(at: file)
    }
}
