@preconcurrency import AVFoundation

/// Erros da exportação.
enum ExportError: Error, Equatable {
    /// R15: geração não concluída ou voz do iPhone.
    case naoPermitido
    /// Nenhum trecho com áudio.
    case semAudio
}

/// Exportar áudio (regra R15, seção 14, `Export/AudioExporter`): junta os
/// trechos num único `.m4a` AAC 64 kbps mono no diretório temporário, com o
/// título como nome e metadados de título e artista (domínio ou nome do arquivo).
enum AudioExporter {
    /// Tamanho máximo do nome do arquivo (R15).
    static let maxNameLength = 80

    /// Nome do arquivo: título sem `/ \ : * ? " < > |`, espaços aparados, até
    /// 80 caracteres, com `.m4a` (R15, seção 14).
    static func fileName(for title: String) -> String {
        let forbidden = CharacterSet(charactersIn: "/\\:*?\"<>|").union(.newlines)
        let cleaned = title.unicodeScalars.filter { !forbidden.contains($0) }.map(String.init).joined()
            .trimmingCharacters(in: .whitespaces)
        let base = String(cleaned.prefix(maxNameLength)).trimmingCharacters(in: .whitespaces)
        return (base.isEmpty ? "Lê pra Mim" : base) + ".m4a"
    }

    /// Exporta a geração do item.
    /// - Parameters:
    ///   - snapshot: retrato do item (título, fonte, trechos prontos em ordem).
    ///   - folder: pasta temporária onde o arquivo fica até fechar a folha.
    /// - Returns: o arquivo `.m4a` pronto para compartilhar.
    /// - Throws: `ExportError.naoPermitido` (R15) ou `.semAudio`.
    static func export(_ snapshot: PlayerSnapshot, to folder: URL = FileManager.default.temporaryDirectory) async throws -> URL {
        guard AudioExportPolicy.canExport(status: snapshot.generation?.status, provedor: snapshot.generation?.provedor) else {
            throw ExportError.naoPermitido
        }
        let files = snapshot.chunks.compactMap(\.fileURL)
        guard !files.isEmpty else { throw ExportError.semAudio }
        let work = folder.appending(path: "exportacao-\(UUID().uuidString)", directoryHint: .isDirectory)
        try FileManager.default.createDirectory(at: work, withIntermediateDirectories: true)
        do {
            let joined = work.appending(path: "juntos.m4a")
            try concatenate(files, into: joined)
            let destination = work.appending(path: fileName(for: snapshot.title))
            try await addMetadata(from: joined, to: destination, title: snapshot.title, artist: snapshot.source)
            try? FileManager.default.removeItem(at: joined)
            return destination
        } catch {
            // Falhou no meio: nada do documento fica no aparelho (seção 20.1).
            try? FileManager.default.removeItem(at: work)
            throw error
        }
    }

    /// Apaga o temporário da exportação ("ao fechar a folha", R15).
    static func cleanUp(_ exported: URL) {
        try? FileManager.default.removeItem(at: exported.deletingLastPathComponent())
    }

    /// Lê cada trecho em ordem e grava tudo num único `.m4a` AAC 64 kbps mono.
    private static func concatenate(_ files: [URL], into destination: URL) throws {
        let writer = AudioFileWriter(url: destination)
        for file in files {
            let input = try AVAudioFile(forReading: file)
            while input.framePosition < input.length {
                guard let buffer = AVAudioPCMBuffer(pcmFormat: input.processingFormat, frameCapacity: 16_384) else { break }
                try input.read(into: buffer)
                if buffer.frameLength == 0 { break }
                try writer.append(buffer)
            }
        }
        _ = try writer.finish()
    }

    /// Copia o áudio sem recodificar e grava título e artista (seção 14).
    private static func addMetadata(from source: URL, to destination: URL, title: String, artist: String?) async throws {
        let asset = AVURLAsset(url: source)
        guard let session = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetPassthrough) else {
            try FileManager.default.moveItem(at: source, to: destination)
            return
        }
        session.metadata = [metadataItem(.commonIdentifierTitle, title)]
            + (artist.map { [metadataItem(.commonIdentifierArtist, $0)] } ?? [])
        try? FileManager.default.removeItem(at: destination)
        try await session.export(to: destination, as: .m4a)
    }

    /// Item de metadado de texto.
    private static func metadataItem(_ identifier: AVMetadataIdentifier, _ value: String) -> AVMetadataItem {
        let item = AVMutableMetadataItem()
        item.identifier = identifier
        item.value = value as NSString
        item.extendedLanguageTag = "und"
        return item
    }
}
