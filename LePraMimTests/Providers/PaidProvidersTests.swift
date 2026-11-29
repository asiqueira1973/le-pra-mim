@preconcurrency import AVFoundation
import SwiftData
import XCTest
@testable import LePraMim

/// Testes dos provedores pagos com `URLProtocol` falso (critérios do épico 8.6).
/// Nenhuma chave real: a "chave" é um texto de teste.
final class PaidProvidersTests: XCTestCase {
    private let testSecret = "chave-de-teste-9999"
    private let liteModel = "gemini-3.8-flash-lite-tts"

    /// Contexto de síntese gravando numa pasta temporária.
    private func context(model: String?, voice: String = "Kore", previous: String? = nil, next: String? = nil) throws -> SynthesisContext {
        SynthesisContext(voiceID: voice, model: model, language: nil, previousText: previous, nextText: next,
                         outputURLWithoutExtension: try ImportFixtures.temporaryFolder().appending(path: "trecho"))
    }

    /// Gemini com o handler informado.
    private func gemini(style: String = "", _ handler: @escaping @Sendable (URLRequest) -> FakeURLProtocol.Stub) -> GeminiProvider {
        GeminiProvider(client: GeminiClient(configuration: FakeURLProtocol.configuration(handler)), secret: testSecret,
                       styleInstructions: style)
    }

    /// Corpo JSON da requisição registrada.
    private func body(_ request: URLRequest) throws -> [String: Any] {
        let data = try XCTUnwrap(request.httpBody ?? request.httpBodyStream.map(Self.read))
        return try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    /// Lê o corpo enviado como stream (o URLSession troca `httpBody` por stream).
    static func read(_ stream: InputStream) -> Data {
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4_096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count <= 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }

    /// Critério 8.6 / R17: PCM 24 kHz/16 bit/mono puro vira `.m4a` AAC mono.
    /// A requisição vai ao host oficial com a chave só no header e o texto
    /// com o preâmbulo da R18 — que, desde a revisão de 28/11/2026, só vale
    /// para modelos anteriores ao 3.8 (aqui, a prévia 3.1).
    func testGeminiRawPCMBecomesM4AWithPreamble() async throws {
        let olderModel = "gemini-3.1-flash-tts-preview"
        let provider = gemini { _ in .init(body: AudioFixtures.geminiResponse(audio: AudioFixtures.pcm(seconds: 0.5))) }
        let audio = try await provider.synthesize("Uma noite destas.", context: try context(model: olderModel))

        XCTAssertEqual(audio.format, .m4a)
        XCTAssertEqual(audio.durationSeconds, 0.5, accuracy: 0.1)
        let file = try AVAudioFile(forReading: audio.fileURL)
        XCTAssertEqual(file.fileFormat.streamDescription.pointee.mFormatID, kAudioFormatMPEG4AAC)
        XCTAssertEqual(file.fileFormat.channelCount, 1)

        let request = try XCTUnwrap(FakeURLProtocol.requests.first)
        XCTAssertEqual(request.httpMethod, "POST")
        XCTAssertEqual(request.url?.absoluteString,
                       "https://generativelanguage.googleapis.com/v1beta/models/\(olderModel):generateContent")
        XCTAssertEqual(request.value(forHTTPHeaderField: "x-goog-api-key"), testSecret)
        let json = try body(request)
        let contents = try XCTUnwrap(json["contents"] as? [[String: Any]])
        let parts = try XCTUnwrap(contents.first?["parts"] as? [[String: Any]])
        XCTAssertEqual(parts.first?["text"] as? String, """
        Leia em voz alta, em português do Brasil, com ritmo natural de narração, exatamente o texto após a linha TEXTO:. \
        Não acrescente nada.
        TEXTO:
        Uma noite destas.
        """)
        let config = try XCTUnwrap(json["generationConfig"] as? [String: Any])
        XCTAssertEqual(config["responseModalities"] as? [String], ["AUDIO"])
        XCTAssertTrue(String(describing: config).contains("Kore"))
    }

    /// Gemini 3.8 sem streaming devolve WAV com cabeçalho RIFF: também vira `.m4a`
    /// sem tocar o cabeçalho como som.
    func testGeminiWAVWithHeaderBecomesM4A() async throws {
        let provider = gemini { _ in .init(body: AudioFixtures.geminiResponse(audio: AudioFixtures.wav(seconds: 0.5))) }
        let audio = try await provider.synthesize("Texto.", context: try context(model: liteModel))
        XCTAssertEqual(audio.durationSeconds, 0.5, accuracy: 0.1)
        let samples = try PCMAudio.parse(AudioFixtures.wav(seconds: 0.5))
        XCTAssertEqual(samples.pcm, AudioFixtures.pcm(seconds: 0.5))
        XCTAssertEqual(samples.sampleRate, 24_000)
    }

    /// R18: idioma não pt troca o nome no preâmbulo; instruções de estilo entram antes de TEXTO:.
    func testGeminiPreambleLanguageAndStyle() {
        XCTAssertTrue(GeminiProvider.prompt(text: "Hi.", language: "en", style: "").hasPrefix("Leia em voz alta, em inglês,"))
        let styled = GeminiProvider.prompt(text: "Oi.", language: nil, style: "tom calmo")
        XCTAssertTrue(styled.contains("Não acrescente nada. Estilo: tom calmo.\nTEXTO:\nOi."))
    }

    /// Bug de 28/11/2026 (visto no aparelho): o Gemini 3.8 lê o campo de texto
    /// ao pé da letra (doc da Google: "strictly as a verbatim transcript"), e
    /// o preâmbulo da R18 era lido em voz alta — e o destaque da transcrição
    /// ficava adiantado. No 3.8 em diante vai só o texto do trecho.
    func testGemini38SendsOnlyTheText() async throws {
        let provider = gemini(style: "tom calmo") { _ in
            .init(body: AudioFixtures.geminiResponse(audio: AudioFixtures.pcm(seconds: 0.5)))
        }
        _ = try await provider.synthesize("Uma noite destas.", context: try context(model: liteModel))
        let json = try body(try XCTUnwrap(FakeURLProtocol.requests.first))
        let contents = try XCTUnwrap(json["contents"] as? [[String: Any]])
        let parts = try XCTUnwrap(contents.first?["parts"] as? [[String: Any]])
        XCTAssertEqual(parts.first?["text"] as? String, "Uma noite destas.")
    }

    /// Critério 8.6 / R8 / RK3: Gemini devolvendo texto em vez de áudio conta
    /// como 5xx — 3 novas tentativas (2 s, 6 s, 18 s) e então falha.
    func testGeminiTextInsteadOfAudioRetriesThenFails() async throws {
        let textOnly = Data(#"{"candidates":[{"content":{"parts":[{"text":"Não posso ler isso."}]}}]}"#.utf8)
        let provider = gemini { _ in .init(body: textOnly) }
        let sleeper = RecordingSleeper()
        let ctx = try context(model: liteModel)
        do {
            _ = try await RetryPolicy(sleeper: sleeper).run { try await provider.synthesize("Texto.", context: ctx) }
            XCTFail("Deveria falhar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .instavel)
        }
        XCTAssertEqual(sleeper.delays, [2, 6, 18])
        XCTAssertEqual(FakeURLProtocol.requests.count, 4)
    }

    /// Critério 8.6 / R8: 429 é repetido e, na segunda, sai o áudio; o
    /// `Retry-After` maior que a espera padrão manda.
    func testRateLimitRetriesWithRetryAfter() async throws {
        let counter = AttemptCounter()
        let provider = gemini { _ in
            counter.next() == 1
                ? .init(status: 429, headers: ["Retry-After": "30"])
                : .init(body: AudioFixtures.geminiResponse(audio: AudioFixtures.pcm(seconds: 0.3)))
        }
        let sleeper = RecordingSleeper()
        let ctx = try context(model: liteModel)
        let audio = try await RetryPolicy(sleeper: sleeper).run { try await provider.synthesize("Texto.", context: ctx) }
        XCTAssertGreaterThan(audio.durationSeconds, 0)
        XCTAssertEqual(sleeper.delays, [30])
    }

    /// Critério 8.6 / R8: 500 é repetido com espera de 2 s.
    func testServerErrorRetries() async throws {
        let counter = AttemptCounter()
        let provider = gemini { _ in
            counter.next() == 1 ? .init(status: 500) : .init(body: AudioFixtures.geminiResponse(audio: AudioFixtures.pcm(seconds: 0.3)))
        }
        let sleeper = RecordingSleeper()
        let ctx = try context(model: liteModel)
        _ = try await RetryPolicy(sleeper: sleeper).run { try await provider.synthesize("Texto.", context: ctx) }
        XCTAssertEqual(sleeper.delays, [2])
        XCTAssertEqual(FakeURLProtocol.requests.count, 2)
    }

    /// Critério 8.6 / R8: 401 interrompe com E7, sem novas tentativas; 400 é
    /// texto recusado (E9), também sem repetir.
    func testRejectedKeyAndRejectedTextDoNotRetry() async throws {
        for (status, expected) in [(401, ProviderError.chaveRecusada(.gemini)), (403, .chaveRecusada(.gemini)), (400, .textoRecusado)] {
            let provider = gemini { _ in .init(status: status) }
            let sleeper = RecordingSleeper()
            let ctx = try context(model: liteModel)
            do {
                _ = try await RetryPolicy(sleeper: sleeper).run { try await provider.synthesize("Texto.", context: ctx) }
                XCTFail("Deveria falhar com \(status)")
            } catch {
                XCTAssertEqual(error as? ProviderError, expected)
            }
            XCTAssertTrue(sleeper.delays.isEmpty)
            XCTAssertEqual(FakeURLProtocol.requests.count, 1)
        }
    }

    /// Critério 8.6 / R19: a ElevenLabs recebe até 500 caracteres do trecho
    /// anterior e do seguinte, e os ajustes da T15; o MP3 é gravado.
    func testElevenLabsSendsContinuityAndSavesMP3() async throws {
        let config = FakeURLProtocol.configuration { _ in .init(body: AudioFixtures.silentMP3()) }
        let provider = ElevenLabsProvider(client: ElevenLabsClient(configuration: config), secret: testSecret,
                                          stability: 0.4, similarity: 0.8)
        let previous = String(repeating: "a", count: 700) + "FIM"
        let next = "INICIO" + String(repeating: "b", count: 700)
        let audio = try await provider.synthesize("Trecho do meio.", context: try context(
            model: "eleven_multilingual_v2", voice: "voz-1", previous: previous, next: next
        ))

        XCTAssertEqual(audio.format, .mp3)
        XCTAssertEqual(audio.fileURL.pathExtension, "mp3")
        XCTAssertGreaterThan(audio.durationSeconds, 0.5)
        let request = try XCTUnwrap(FakeURLProtocol.requests.first)
        XCTAssertEqual(request.url?.absoluteString, "https://api.elevenlabs.io/v1/text-to-speech/voz-1?output_format=mp3_44100_128")
        XCTAssertEqual(request.value(forHTTPHeaderField: "xi-api-key"), testSecret)
        let json = try body(request)
        XCTAssertEqual(json["model_id"] as? String, "eleven_multilingual_v2")
        XCTAssertEqual((json["previous_text"] as? String)?.count, 500)
        XCTAssertTrue((json["previous_text"] as? String)?.hasSuffix("FIM") ?? false)
        XCTAssertEqual((json["next_text"] as? String)?.count, 500)
        XCTAssertTrue((json["next_text"] as? String)?.hasPrefix("INICIO") ?? false)
        let settings = try XCTUnwrap(json["voice_settings"] as? [String: Double])
        XCTAssertEqual(settings["stability"], 0.4)
        XCTAssertEqual(settings["similarity_boost"], 0.8)
    }

    /// R19 "quando o modelo aceitar": a família v3 não recebe continuidade.
    func testElevenLabsV3HasNoContinuity() {
        let body = ElevenLabsProvider.requestBody(text: "x", model: "eleven_v3", previous: "antes", next: "depois",
                                                  settings: (0.5, 0.75))
        XCTAssertNil(body["previous_text"])
        XCTAssertNil(body["next_text"])
    }

    /// OpenAI (P1): `/v1/audio/speech` com Bearer, `response_format: aac` e
    /// `instructions` só com estilo; o AAC vira `.m4a`.
    func testOpenAISpeechRequestAndRemux() async throws {
        let aac = try AudioFixtures.adtsAAC(seconds: 0.6)
        let config = FakeURLProtocol.configuration { _ in .init(body: aac) }
        let provider = OpenAIProvider(client: OpenAIClient(configuration: config), secret: testSecret, styleInstructions: "calmo")
        let audio = try await provider.synthesize("Texto.", context: try context(model: "gpt-4o-mini-tts", voice: "marin"))

        XCTAssertEqual(audio.format, .m4a)
        XCTAssertEqual(audio.durationSeconds, 0.6, accuracy: 0.15)
        XCTAssertFalse(FileManager.default.fileExists(atPath: audio.fileURL.deletingPathExtension().appendingPathExtension("aac").path))
        let request = try XCTUnwrap(FakeURLProtocol.requests.first)
        XCTAssertEqual(request.url?.absoluteString, "https://api.openai.com/v1/audio/speech")
        XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer " + testSecret)
        let json = try body(request)
        XCTAssertEqual(json["model"] as? String, "gpt-4o-mini-tts")
        XCTAssertEqual(json["voice"] as? String, "marin")
        XCTAssertEqual(json["response_format"] as? String, "aac")
        XCTAssertEqual(json["instructions"] as? String, "calmo")
        XCTAssertNil(OpenAIProvider.requestBody(text: "x", model: "m", voice: "v", style: "  ")["instructions"])
    }

    /// OpenAI (P1): só modelos com `tts` na lista; padrão `gpt-4o-mini-tts`;
    /// 13 vozes com `marin` como padrão.
    func testOpenAIModelsAndVoices() async throws {
        let config = FakeURLProtocol.configuration { _ in
            .init(body: json(#"{"data":[{"id":"gpt-4o"},{"id":"tts-1"},{"id":"gpt-4o-mini-tts"},{"id":"tts-1-hd"},{"id":"whisper-1"}]}"#))
        }
        let models = try await OpenAIClient(configuration: config).listModels(secret: testSecret)
        XCTAssertEqual(models.map(\.id), ["gpt-4o-mini-tts", "tts-1", "tts-1-hd"])
        XCTAssertEqual(OpenAIClient.defaultModel(from: models)?.id, "gpt-4o-mini-tts")
        XCTAssertEqual(OpenAIVoices.all.count, 13)
        XCTAssertEqual(ProviderDirectory.defaultVoice(.openai, from: OpenAIVoices.voices)?.id, "marin")
    }

    /// RK2: 404 do modelo vira erro próprio, sem novas tentativas.
    func testMissingModelDoesNotRetry() async throws {
        let provider = gemini { _ in .init(status: 404) }
        let sleeper = RecordingSleeper()
        let ctx = try context(model: "gemini-antigo-tts")
        do {
            _ = try await RetryPolicy(sleeper: sleeper).run { try await provider.synthesize("Texto.", context: ctx) }
            XCTFail("Deveria falhar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .modeloIndisponivel)
        }
        XCTAssertTrue(sleeper.delays.isEmpty)
    }
}

/// "Gerar amostra" (critério 8.5, verificado no 8.6).
@MainActor
final class ProviderSampleTests: XCTestCase {
    /// Limpa o Keychain do Gemini.
    override func tearDown() async throws {
        KeychainStore().delete(for: .gemini)
    }

    /// Sintetiza a S1 com a voz escolhida e registra o gasto em `RegistroGasto`.
    func testSampleSynthesizesS1AndRecordsSpend() async throws {
        let env = try DataTestEnvironment()
        let models = #"{"models":[{"name":"models/gemini-3.8-flash-lite-tts","displayName":"Flash-Lite"}]}"#
        let config = FakeURLProtocol.configuration { request in
            request.httpMethod == "POST"
                ? .init(body: AudioFixtures.geminiResponse(audio: AudioFixtures.pcm(seconds: 0.4)))
                : .init(body: json(models))
        }
        let store = env.generations
        let model = ProviderSettingsModel(
            provedor: .gemini, keychain: KeychainStore(),
            catalog: ProviderCatalog(folder: try ImportFixtures.temporaryFolder()),
            directory: ProviderDirectory(configuration: config),
            preferences: Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "teste-\(UUID().uuidString)"))),
            recordSpend: { provedor, modelo, caracteres, cost in
                try await store.recordSpend(provedor: provedor, modelo: modelo, caracteres: caracteres, cost: cost)
            }
        )
        _ = await model.connect(secret: "chave-de-teste-sample")
        let file = await model.generateSample(play: false)

        XCTAssertNotNil(file)
        XCTAssertNil(model.errorMessage)
        let records = try ModelContext(env.container).fetch(FetchDescriptor<RegistroGasto>())
        XCTAssertEqual(records.count, 1)
        XCTAssertEqual(records.first?.provedor, .gemini)
        XCTAssertEqual(records.first?.modelo, "gemini-3.8-flash-lite-tts")
        XCTAssertEqual(records.first?.caracteres, VoiceSampler.sampleText.count)
        XCTAssertNotNil(records.first?.custoEstimadoUsd)
        let post = try XCTUnwrap(FakeURLProtocol.requests.last { $0.httpMethod == "POST" })
        let data = try XCTUnwrap(post.httpBody ?? post.httpBodyStream.map(PaidProvidersTests.read))
        let body = try XCTUnwrap(String(data: data, encoding: .utf8))
        XCTAssertTrue(body.contains("Olá. Esta é a voz que vai ler seus artigos e documentos."))
    }
}
