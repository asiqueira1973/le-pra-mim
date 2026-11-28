import Foundation

/// Acesso aos arquivos de áudio da pasta `Audio/` (spec, seção 4). Os trechos
/// guardam só o caminho relativo (`Trecho.arquivoAudio`); esta estrutura
/// converte para URL e apaga do disco.
struct AudioStorage: Sendable {
    /// Pasta `Audio/` (no App Group no app; temporária nos testes).
    let baseURL: URL

    /// Cria o acesso sobre a pasta informada (padrão: `Audio/` do App Group).
    init(baseURL: URL = LocalStore.audioFolderURL()) {
        self.baseURL = baseURL
    }

    /// Caminho relativo padrão do arquivo de um trecho:
    /// `<id da geração>/<ordem>.<formato>`.
    static func relativePath(generationID: UUID, order: Int, format: FormatoAudio) -> String {
        "\(generationID.uuidString)/\(order).\(format.rawValue)"
    }

    /// URL absoluta de um caminho relativo à pasta `Audio/`.
    func url(for relativePath: String) -> URL {
        baseURL.appending(path: relativePath)
    }

    /// Apaga os arquivos informados (caminhos relativos). Arquivo que já não
    /// existe é ignorado; depois remove pastas de geração que ficaram vazias.
    func deleteFiles(_ relativePaths: [String]) {
        let manager = FileManager.default
        var folders = Set<URL>()
        for path in relativePaths {
            let url = url(for: path)
            try? manager.removeItem(at: url)
            folders.insert(url.deletingLastPathComponent())
        }
        for folder in folders where folder != baseURL {
            if let contents = try? manager.contentsOfDirectory(atPath: folder.path), contents.isEmpty {
                try? manager.removeItem(at: folder)
            }
        }
    }

    /// Lista todos os arquivos dentro de `Audio/`, como caminhos relativos.
    func allRelativePaths() -> [String] {
        let manager = FileManager.default
        guard let enumerator = manager.enumerator(at: baseURL, includingPropertiesForKeys: [.isRegularFileKey]) else {
            return []
        }
        let basePath = baseURL.standardizedFileURL.path
        var paths: [String] = []
        for case let url as URL in enumerator {
            let isFile = (try? url.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) ?? false
            guard isFile else { continue }
            let full = url.standardizedFileURL.path
            paths.append(String(full.dropFirst(basePath.count + 1)))
        }
        return paths
    }

    /// Espaço ocupado pela pasta `Audio/`, em bytes (T18).
    func totalBytes() -> Int64 {
        allRelativePaths().reduce(Int64(0)) { total, path in
            let size = (try? url(for: path).resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            return total + Int64(size)
        }
    }
}
