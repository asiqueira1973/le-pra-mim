import AVFoundation
import SwiftData
import XCTest
@testable import LePraMim

/// Testes da voz do iPhone (critérios do épico 8.4). A síntese roda de verdade
/// no simulador, sem rede.
@MainActor
final class IphoneSpeechProviderTests: XCTestCase {
    /// Critério 8.4 / PV3 / R17: um artigo de 3.000 caracteres vira trechos
    /// `.m4a` AAC mono tocáveis, com a duração lida do arquivo, e a geração
    /// conclui pelo `markChunkReady`.
    func testThreeThousandCharacterArticleBecomesPlayableChunks() async throws {
        let base = DemoContent.domCasmurro.texto
        var text = base
        while text.count < 3_000 { text += "\n\n" + base }
        text = String(text.prefix(3_000))

        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: text)
        try env.library.save(item)
        let voice = VoiceSelection.iphoneDefault(language: "pt")
        let request = GenerationRequest(provedor: .vozIphone, modelo: nil, vozId: voice.vozId, vozNome: voice.vozNome,
                                        custoEstimadoMin: nil, custoEstimadoMax: nil, creditosEstimados: nil)
        let chunks = Chunker.chunk(item.texto, limit: Provedor.vozIphone.chunkLimit)
        XCTAssertGreaterThan(chunks.count, 1)
        let store = env.generations
        let generationID = try await store.createGeneration(itemID: item.id, request: request, chunks: chunks)

        let provider = IphoneSpeechProvider()
        let stored = try ModelContext(env.container).fetch(FetchDescriptor<Trecho>(sortBy: [SortDescriptor(\.ordem)]))
        for chunk in stored {
            let relative = AudioStorage.relativePath(generationID: generationID, order: chunk.ordem, format: .m4a)
            let target = env.audio.url(for: relative).deletingPathExtension()
            let audio = try await provider.synthesize(chunk.texto, context: SynthesisContext(
                voiceID: voice.vozId, model: nil, language: "pt", previousText: nil, nextText: nil,
                outputURLWithoutExtension: target
            ))

            XCTAssertEqual(audio.format, .m4a)
            XCTAssertEqual(audio.fileURL.pathExtension, "m4a")
            let file = try AVAudioFile(forReading: audio.fileURL)
            XCTAssertEqual(file.fileFormat.streamDescription.pointee.mFormatID, kAudioFormatMPEG4AAC)
            XCTAssertEqual(file.fileFormat.channelCount, 1)
            XCTAssertGreaterThan(audio.durationSeconds, 1)
            // R17: AAC a 64 kbps — taxa média do arquivo entre 48 e 80 kbps.
            let bytes = try XCTUnwrap(try FileManager.default.attributesOfItem(atPath: audio.fileURL.path)[.size] as? Int)
            let bitsPerSecond = Double(bytes * 8) / audio.durationSeconds
            XCTAssertTrue((48_000...80_000).contains(bitsPerSecond), "taxa de \(Int(bitsPerSecond)) bps")

            try await store.markChunkReady(trechoID: chunk.id, arquivoAudio: relative, formato: .m4a,
                                           duracaoSegundos: audio.durationSeconds, cost: .free)
        }

        let generation = try XCTUnwrap(try ModelContext(env.container).fetch(FetchDescriptor<GeracaoAudio>()).first)
        XCTAssertEqual(generation.status, .concluida)
        XCTAssertGreaterThan(generation.duracaoTotalSegundos, 2)
        XCTAssertEqual(try ModelContext(env.container).fetchCount(FetchDescriptor<RegistroGasto>()), 0)

        // Tocável: o AVPlayer carrega o primeiro trecho e lê a duração.
        let first = env.audio.url(for: AudioStorage.relativePath(generationID: generationID, order: 0, format: .m4a))
        let duration = try await AVURLAsset(url: first).load(.duration)
        XCTAssertGreaterThan(duration.seconds, 1)
    }

    /// Texto vazio não gera arquivo: erro em vez de um áudio mudo.
    func testEmptyTextFails() async throws {
        let target = FileManager.default.temporaryDirectory.appending(path: "vazio-\(UUID().uuidString)")
        do {
            _ = try await IphoneSpeechProvider().synthesize(" ", context: SynthesisContext(
                voiceID: VoiceSelection.iphoneDefault().vozId, model: nil, language: nil,
                previousText: nil, nextText: nil, outputURLWithoutExtension: target
            ))
            XCTFail("Deveria falhar")
        } catch {
            XCTAssertNotNil(error)
        }
    }

    /// Voz do iPhone é grátis e não tem modelo.
    func testProviderContract() async throws {
        let provider = IphoneSpeechProvider()
        XCTAssertEqual(provider.id, .vozIphone)
        XCTAssertEqual(provider.chunkLimit, 2_000)
        XCTAssertTrue(provider.estimateCost(characters: 100_000, model: nil).isFree)
        let models = try await provider.listModels()
        XCTAssertTrue(models.isEmpty)
    }

    /// Uma síntese pedida por uma tarefa já cancelada termina logo com
    /// cancelamento, sem esperar o fim natural nem o timeout.
    func testAlreadyCancelledTaskStopsImmediately() async throws {
        let target = FileManager.default.temporaryDirectory.appending(path: "cancelado-\(UUID().uuidString)")
        let text = String(repeating: DemoContent.domCasmurro.texto + " ", count: 2)
        let task = Task {
            try await IphoneSpeechProvider().synthesize(text, context: SynthesisContext(
                voiceID: VoiceSelection.iphoneDefault().vozId, model: nil, language: nil,
                previousText: nil, nextText: nil, outputURLWithoutExtension: target
            ))
        }
        task.cancel()
        let start = Date()
        let result = await task.result
        XCTAssertLessThan(Date().timeIntervalSince(start), 2)
        XCTAssertThrowsError(try result.get())
        XCTAssertFalse(FileManager.default.fileExists(atPath: target.appendingPathExtension("m4a").path),
                       "arquivo parcial não deve ficar no disco")
    }

    /// A amostra volta ao estado "parada" quando a frase termina sozinha.
    func testSampleResetsWhenFinished() async throws {
        let sampler = VoiceSampler()
        let voice = VoiceSelection.iphoneDefault().vozId
        sampler.toggleSample(voiceID: voice)
        XCTAssertEqual(sampler.playingVoiceID, voice)
        let deadline = Date().addingTimeInterval(20)
        while sampler.playingVoiceID != nil, Date() < deadline {
            try await Task.sleep(for: .milliseconds(200))
        }
        XCTAssertNil(sampler.playingVoiceID)
    }
}
