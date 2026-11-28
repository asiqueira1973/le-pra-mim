import XCTest
@testable import LePraMim

/// Testes dos clientes do Gemini e da ElevenLabs com `URLProtocol` falso
/// (épico 8.5; seções 13.2–13.4 e 20.2). A "chave" é um texto de teste.
final class ProviderClientsTests: XCTestCase {
    private let testSecret = "chave-de-teste-1234"

    /// Gemini: validação com `GET /v1beta/models?pageSize=1`, chave só no
    /// header `x-goog-api-key`, nunca na URL, e só para o host oficial.
    func testGeminiValidationSendsKeyOnlyInHeader() async throws {
        let config = FakeURLProtocol.configuration { _ in .init(body: json(#"{"models":[]}"#)) }
        try await GeminiClient(configuration: config).validateKey(testSecret)
        let request = try XCTUnwrap(FakeURLProtocol.requests.first)
        XCTAssertEqual(request.url?.host(), "generativelanguage.googleapis.com")
        XCTAssertEqual(request.url?.path(), "/v1beta/models")
        XCTAssertEqual(request.url?.query(), "pageSize=1")
        XCTAssertEqual(request.value(forHTTPHeaderField: "x-goog-api-key"), testSecret)
        XCTAssertFalse(request.url?.absoluteString.contains(testSecret) ?? true)
    }

    /// Critério 8.5 / R8: 401 e 403 viram E7 com o nome do provedor.
    func testRejectedKeyMapsToE7() async throws {
        for status in [401, 403] {
            let config = FakeURLProtocol.configuration { _ in .init(status: status) }
            do {
                try await GeminiClient(configuration: config).validateKey(testSecret)
                XCTFail("Deveria recusar")
            } catch let error as ProviderError {
                XCTAssertEqual(error, .chaveRecusada(.gemini))
                XCTAssertEqual(error.message(provedor: .gemini),
                               "A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini.")
                XCTAssertFalse(error.message(provedor: .gemini).contains(testSecret))
            }
        }
    }

    /// E10 (provisória, seção 15) para instabilidade fora da geração.
    func testUnavailableMessage() {
        XCTAssertEqual(ProviderError.instavel.message(provedor: .elevenlabs),
                       "A ElevenLabs não respondeu. Tente de novo em instantes.")
        XCTAssertEqual(ProviderError.semConexao.message(provedor: .gemini), "Sem conexão. Verifique a internet e tente de novo.")
    }

    /// Sem internet vira E1.
    func testOfflineMapsToE1() async throws {
        let config = FakeURLProtocol.configuration { _ in .init(error: URLError(.notConnectedToInternet)) }
        do {
            try await GeminiClient(configuration: config).validateKey(testSecret)
            XCTFail("Deveria falhar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .semConexao)
        }
    }

    /// R16 / PV2: modelos paginados, só os com `tts`, sem o prefixo `models/`.
    func testGeminiListsTTSModelsAcrossPages() async throws {
        let config = FakeURLProtocol.configuration { request in
            if request.url?.query()?.contains("pageToken") == true {
                let page = #"{"models":[{"name":"models/gemini-3.8-flash-lite-tts","displayName":"Flash-Lite TTS"}]}"#
                return .init(body: json(page))
            }
            return .init(body: json(#"""
            {"models":[{"name":"models/gemini-3.8-flash-tts","displayName":"Gemini 3.8 Flash TTS"},
                       {"name":"models/gemini-3.8-flash","displayName":"Gemini 3.8 Flash"}],
             "nextPageToken":"pagina2"}
            """#))
        }
        let models = try await GeminiClient(configuration: config).listModels(secret: testSecret)
        XCTAssertEqual(models.map(\.id), ["gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts"])
        XCTAssertEqual(FakeURLProtocol.requests.count, 2)
    }

    /// R16 (decisão de 27/11/2026): padrão = flash-lite de versão mais alta;
    /// sem flash-lite, o flash mais alto; estável vence prévia.
    func testGeminiDefaultModelPrefersNewestFlashLite() {
        let models = ["gemini-2.5-flash-preview-tts", "gemini-3.8-flash-tts", "gemini-3.1-flash-lite-tts",
                      "gemini-3.8-flash-lite-tts", "gemini-3.8-pro-tts"].map { VoiceModel(id: $0, name: $0) }
        XCTAssertEqual(GeminiClient.defaultModel(from: models)?.id, "gemini-3.8-flash-lite-tts")
        let noLite = models.filter { !$0.id.contains("lite") }
        XCTAssertEqual(GeminiClient.defaultModel(from: noLite)?.id, "gemini-3.8-flash-tts")
        let previews = ["gemini-3.1-flash-tts-preview", "gemini-3.1-flash-tts"].map { VoiceModel(id: $0, name: $0) }
        XCTAssertEqual(GeminiClient.defaultModel(from: previews)?.id, "gemini-3.1-flash-tts")
    }

    /// Gemini: 30 vozes fixas e voz padrão Kore (R16, seção 13.2).
    func testGeminiVoices() {
        XCTAssertEqual(GeminiVoices.all.count, 30)
        XCTAssertEqual(Set(GeminiVoices.all).count, 30)
        XCTAssertEqual(ProviderDirectory.defaultVoice(.gemini, from: GeminiVoices.voices)?.id, "Kore")
    }

    /// Critério 8.5: ElevenLabs mostra o saldo da conta (13.4) com a chave no
    /// header `xi-api-key`.
    func testElevenLabsCredits() async throws {
        let config = FakeURLProtocol.configuration { _ in
            .init(body: json(#"{"character_count":58800,"character_limit":100000,"tier":"creator"}"#))
        }
        let credits = try await ElevenLabsClient(configuration: config).credits(secret: testSecret)
        XCTAssertEqual(credits.remaining, 41_200)
        XCTAssertEqual(credits.displayText, "Créditos: 41.200 de 100.000")
        let request = try XCTUnwrap(FakeURLProtocol.requests.first)
        XCTAssertEqual(request.url?.absoluteString, "https://api.elevenlabs.io/v1/user/subscription")
        XCTAssertEqual(request.value(forHTTPHeaderField: "xi-api-key"), testSecret)
    }

    /// R16: modelos com `can_do_text_to_speech`, padrão `eleven_multilingual_v2`;
    /// vozes da conta paginadas, padrão a primeira.
    func testElevenLabsModelsAndVoices() async throws {
        let config = FakeURLProtocol.configuration { request in
            switch request.url?.path() {
            case "/v1/models":
                return .init(body: json(#"""
                [{"model_id":"eleven_flash_v2_5","name":"Flash v2.5","can_do_text_to_speech":true},
                 {"model_id":"eleven_multilingual_v2","name":"Multilingual v2","can_do_text_to_speech":true},
                 {"model_id":"eleven_english_sts_v2","name":"STS","can_do_text_to_speech":false}]
                """#))
            default:
                if request.url?.query()?.contains("next_page_token") == true {
                    return .init(body: json(#"{"voices":[{"voice_id":"v2","name":"Clara"}],"has_more":false}"#))
                }
                return .init(body: json(#"{"voices":[{"voice_id":"v1","name":"Bento"}],"has_more":true,"next_page_token":"p2"}"#))
            }
        }
        let client = ElevenLabsClient(configuration: config)
        let models = try await client.listModels(secret: testSecret)
        XCTAssertEqual(models.map(\.id), ["eleven_flash_v2_5", "eleven_multilingual_v2"])
        XCTAssertEqual(ElevenLabsClient.defaultModel(from: models)?.id, "eleven_multilingual_v2")
        let voices = try await client.listVoices(secret: testSecret)
        XCTAssertEqual(voices.map(\.name), ["Bento", "Clara"])
        XCTAssertEqual(ProviderDirectory.defaultVoice(.elevenlabs, from: voices)?.id, "v1")
    }

    /// R8: 429 com `Retry-After`, 5xx instável, 400 texto recusado.
    func testStatusMapping() async throws {
        let cases: [(Int, [String: String], ProviderError)] = [
            (429, ["Retry-After": "7"], .limite(retryAfter: 7)),
            (500, [:], .instavel),
            (503, [:], .instavel),
            (400, [:], .textoRecusado)
        ]
        for (status, headers, expected) in cases {
            let config = FakeURLProtocol.configuration { _ in .init(status: status, headers: headers) }
            do {
                try await GeminiClient(configuration: config).validateKey(testSecret)
                XCTFail("Deveria falhar com \(status)")
            } catch {
                XCTAssertEqual(error as? ProviderError, expected)
            }
        }
    }

    /// Seção 20.2: um redirecionamento nunca leva a chave a outro host.
    func testRedirectToAnotherHostIsRefused() async throws {
        let config = FakeURLProtocol.configuration { request in
            if request.url?.host() == "generativelanguage.googleapis.com" {
                return .init(redirectTo: URL(string: "https://outro-host.example/roubar"))
            }
            return .init(body: json(#"{"models":[]}"#))
        }
        do {
            try await GeminiClient(configuration: config).validateKey(testSecret)
            XCTFail("Redirecionamento deveria ser recusado")
        } catch {
            XCTAssertEqual(error as? ProviderError, .respostaInvalida)
        }
        XCTAssertFalse(FakeURLProtocol.requests.contains { $0.url?.host() == "outro-host.example" },
                       "a requisição com a chave chegou a outro host")
    }

    /// OpenAI (P1 decidida): validação com `GET /v1/models`, chave no header
    /// `Authorization: Bearer`; 401 vira E7.
    func testOpenAIValidationUsesBearerAndMapsE7() async throws {
        let config = FakeURLProtocol.configuration { _ in .init(status: 401) }
        do {
            try await ProviderDirectory(configuration: config).validate(.openai, secret: testSecret)
            XCTFail("Deveria recusar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .chaveRecusada(.openai))
        }
        let request = try XCTUnwrap(FakeURLProtocol.requests.first)
        XCTAssertEqual(request.url?.absoluteString, "https://api.openai.com/v1/models")
        XCTAssertEqual(request.value(forHTTPHeaderField: "Authorization"), "Bearer " + testSecret)
    }

    /// Bug de 28/11/2026 (visto no aparelho): chave da ElevenLabs criada sem a
    /// permissão "User → Read" recebe 401 `missing_permissions` no saldo. A
    /// chave é válida; o app aceita e só não mostra o saldo.
    func testElevenLabsKeyWithoutUserReadIsAccepted() async throws {
        let config = FakeURLProtocol.configuration { _ in
            .init(status: 401, body: json(#"{"detail":{"status":"missing_permissions","#
                + #""message":"The API key you used is missing the permission user_read."}}"#))
        }
        let credits = try await ElevenLabsClient(configuration: config).checkKey(secret: testSecret)
        XCTAssertNil(credits)
    }

    /// Chave inválida continua sendo recusada (E7).
    func testElevenLabsInvalidKeyStillRejected() async throws {
        let config = FakeURLProtocol.configuration { _ in
            .init(status: 401, body: json(#"{"detail":{"status":"invalid_api_key","message":"Invalid API key"}}"#))
        }
        do {
            _ = try await ElevenLabsClient(configuration: config).checkKey(secret: testSecret)
            XCTFail("Deveria recusar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .chaveRecusada(.elevenlabs))
        }
    }

    /// E13 (28/11/2026, visto no aparelho com contas novas): conta sem saldo
    /// ou sem cota para voz não é "não respondeu" nem "chave recusada".
    func testOutOfCreditMapsToE13() async throws {
        let cases: [(Provedor, Int, String)] = [
            (.openai, 429, #"{"error":{"message":"You exceeded your current quota.","#
                + #""type":"insufficient_quota","code":"insufficient_quota"}}"#),
            (.gemini, 429, #"{"error":{"code":429,"message":"Quota exceeded for metric: generate_requests, "#
                + #"limit: 0, model: tts","status":"RESOURCE_EXHAUSTED"}}"#),
            (.elevenlabs, 401, #"{"detail":{"status":"quota_exceeded","message":"This request exceeds your quota."}}"#)
        ]
        for (provedor, status, body) in cases {
            let config = FakeURLProtocol.configuration { _ in .init(status: status, body: json(body)) }
            let http = ProviderHTTP(provedor: provedor, host: "api.exemplo.test", configuration: config)
            do {
                _ = try await http.send(path: "/x", authHeader: "h", secret: testSecret)
                XCTFail("Deveria falhar: \(provedor)")
            } catch {
                XCTAssertEqual(error as? ProviderError, .semSaldo(provedor), "\(provedor)")
            }
        }
        XCTAssertEqual(ProviderError.semSaldo(.openai).message(provedor: .openai),
                       "Sua conta na OpenAI está sem saldo ou sem cota para gerar voz. "
                           + "Confira o faturamento na sua conta.")
    }

    /// 429 comum (limite por minuto) continua sendo limite, com nova tentativa (R8).
    func testRateLimitStaysRetryable() async throws {
        let body = #"{"error":{"code":429,"message":"Quota exceeded for metric: requests_per_minute, limit: 10","#
            + #""status":"RESOURCE_EXHAUSTED"}}"#
        let config = FakeURLProtocol.configuration { _ in .init(status: 429, body: json(body)) }
        let http = ProviderHTTP(provedor: .gemini, host: "api.exemplo.test", configuration: config)
        do {
            _ = try await http.send(path: "/x", authHeader: "h", secret: testSecret)
            XCTFail("Deveria falhar")
        } catch {
            XCTAssertEqual(error as? ProviderError, .limite(retryAfter: nil))
        }
    }

    /// Sem saldo na geração: pausa (nada se perde) com a E13 e não repete.
    func testOutOfCreditPausesGeneration() {
        let outcome = GenerationMessages.outcome(for: .semSaldo(.gemini), provedor: .gemini)
        XCTAssertTrue(outcome.pause)
        XCTAssertEqual(outcome.code, "sem_saldo")
        XCTAssertFalse(RetryPolicy.isRetryable(ProviderError.semSaldo(.gemini)))
    }
}
