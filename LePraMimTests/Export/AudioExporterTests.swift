@preconcurrency import AVFoundation
import XCTest
@testable import LePraMim

/// Testes da exportação (R15, seção 14, critério 8.10).
final class AudioExporterTests: XCTestCase {
    /// Retrato com trechos de silêncio reais.
    private func snapshot(provedor: Provedor, status: StatusGeracao, title: String = "Dom Casmurro") throws -> PlayerSnapshot {
        let folder = try ImportFixtures.temporaryFolder()
        let chunks = try (0..<3).map { order -> TimelineChunk in
            let url = folder.appending(path: "\(order).m4a")
            let duration = try SilenceWriter.write(seconds: 0.5, to: url)
            return TimelineChunk(id: UUID(), order: order, text: "Trecho \(order).", duration: duration,
                                 fileURL: url, skipped: false)
        }
        let info = GenerationInfo(id: UUID(), itemID: UUID(), title: title, language: "pt", provedor: provedor,
                                  modelo: nil, vozId: "v", status: status, total: 3, ready: 3)
        return PlayerSnapshot(itemID: UUID(), title: title, source: "machado.example", urlOrigem: nil, cover: nil,
                              position: 0, state: .concluido, totalCharacters: 30, generation: info,
                              errorCode: nil, errorMessage: nil, failedChunk: nil, chunks: chunks)
    }

    /// Critério 8.10 / R15: um único `.m4a` AAC mono com o título como nome,
    /// duração somada dos trechos e metadados de título e artista.
    func testExportsSingleM4AWithTitleAndMetadata() async throws {
        let exported = try await AudioExporter.export(try snapshot(provedor: .gemini, status: .concluida))
        defer { AudioExporter.cleanUp(exported) }

        XCTAssertEqual(exported.lastPathComponent, "Dom Casmurro.m4a")
        let file = try AVAudioFile(forReading: exported)
        XCTAssertEqual(file.fileFormat.streamDescription.pointee.mFormatID, kAudioFormatMPEG4AAC)
        XCTAssertEqual(file.fileFormat.channelCount, 1)
        XCTAssertEqual(Double(file.length) / file.fileFormat.sampleRate, 1.5, accuracy: 0.15)
        let metadata = try await AVURLAsset(url: exported).load(.commonMetadata)
        let title = try await metadata.first { $0.commonKey == .commonKeyTitle }?.load(.stringValue)
        let artist = try await metadata.first { $0.commonKey == .commonKeyArtist }?.load(.stringValue)
        XCTAssertEqual(title, "Dom Casmurro")
        XCTAssertEqual(artist, "machado.example")

        // Fechar a folha apaga o temporário.
        AudioExporter.cleanUp(exported)
        XCTAssertFalse(FileManager.default.fileExists(atPath: exported.path))
    }

    /// R15 / critério 8.4: voz do iPhone e geração não concluída não exportam.
    func testExportNotAllowedForIphoneVoiceOrUnfinished() async throws {
        for (provedor, status) in [(Provedor.vozIphone, StatusGeracao.concluida), (.gemini, .gerando)] {
            do {
                _ = try await AudioExporter.export(try snapshot(provedor: provedor, status: status))
                XCTFail("Não deveria exportar \(provedor) \(status)")
            } catch {
                XCTAssertEqual(error as? ExportError, .naoPermitido)
            }
        }
    }

    /// Seção 14: nome sem `/ \ : * ? " < > |`, até 80 caracteres.
    func testFileNameSanitization() {
        XCTAssertEqual(AudioExporter.fileName(for: "A/B: \"C\" <D>?*|\\"), "AB C D.m4a")
        let long = String(repeating: "a", count: 120)
        XCTAssertEqual(AudioExporter.fileName(for: long), String(repeating: "a", count: 80) + ".m4a")
        XCTAssertEqual(AudioExporter.fileName(for: " /// "), "Lê pra Mim.m4a")
    }

    /// Critério 8.10: boas-vindas só no primeiro uso.
    func testWelcomeShownOnlyOnce() throws {
        let preferences = Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "t-\(UUID())")))
        XCTAssertFalse(preferences.onboardingSeen)
        preferences.onboardingSeen = true
        XCTAssertTrue(preferences.onboardingSeen)
    }

    /// Achado do verificador (R15, seção 20.1): se a exportação falhar no
    /// meio, a pasta temporária não fica no aparelho.
    func testFailedExportLeavesNoTemporaryFiles() async throws {
        var broken = try snapshot(provedor: .gemini, status: .concluida)
        let folder = try ImportFixtures.temporaryFolder()
        let bad = folder.appending(path: "quebrado.m4a")
        try Data("não é áudio".utf8).write(to: bad)
        broken = PlayerSnapshot(itemID: broken.itemID, title: broken.title, source: broken.source, urlOrigem: nil,
                                cover: nil, position: 0, state: .concluido, totalCharacters: 10,
                                generation: broken.generation, errorCode: nil, errorMessage: nil, failedChunk: nil,
                                chunks: [TimelineChunk(id: UUID(), order: 0, text: "x", duration: 1, fileURL: bad, skipped: false)])
        let output = try ImportFixtures.temporaryFolder()

        do {
            _ = try await AudioExporter.export(broken, to: output)
            XCTFail("Deveria falhar")
        } catch {}

        let leftovers = try FileManager.default.contentsOfDirectory(atPath: output.path)
        XCTAssertTrue(leftovers.isEmpty, "sobrou: \(leftovers)")
    }

    /// E12 (seção 15): copy da falha de exportação.
    @MainActor
    func testExportFailureCopy() {
        XCTAssertEqual(ExportAction.failureMessage, "Não foi possível exportar o áudio. Tente de novo.")
    }
}
