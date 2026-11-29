package com.dablab.lepramim.providers

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.generation.GenerationMessages
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Clientes do Gemini, ElevenLabs e OpenAI com transporte falso (seções 13.1–13.4, R16, 20.2). */
class ProviderClientsTest {
    private val testSecret = "chave-de-teste-1234"

    /** Gemini: validação com `GET /v1beta/models?pageSize=1`, chave só no header `x-goog-api-key`. */
    @Test fun geminiValidationSendsKeyOnlyInHeader() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(body = """{"models":[]}""") }
        GeminiClient(fake).validateKey(testSecret)
        val request = fake.requests.single()
        assertEquals("generativelanguage.googleapis.com", java.net.URL(request.url).host)
        assertEquals("/v1beta/models", request.path)
        assertEquals("pageSize=1", request.query)
        assertEquals(testSecret, request.headers["x-goog-api-key"])
        assertFalse(request.url.contains(testSecret))
    }

    /** Critério 8.5 / R8: 401 e 403 viram E7 com o nome do provedor. */
    @Test fun rejectedKeyMapsToE7() = runBlocking {
        for (status in listOf(401, 403)) {
            try {
                GeminiClient(FakeTransport { FakeTransport.response(status) }).validateKey(testSecret)
                fail("Deveria recusar")
            } catch (e: ProviderError) {
                assertEquals(ProviderError.ChaveRecusada(Provedor.GEMINI), e)
                assertEquals(
                    "A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini.",
                    GenerationMessages.messageOutsideGeneration(e, Provedor.GEMINI),
                )
            }
        }
    }

    /** E10 para instabilidade fora da geração; E1 sem conexão. */
    @Test fun unavailableMessage() {
        assertEquals(
            "A ElevenLabs não respondeu. Tente de novo em instantes.",
            GenerationMessages.messageOutsideGeneration(ProviderError.Instavel, Provedor.ELEVENLABS),
        )
        assertEquals(
            "Sem conexão. Verifique a internet e tente de novo.",
            GenerationMessages.messageOutsideGeneration(ProviderError.SemConexao, Provedor.GEMINI),
        )
    }

    /** Sem internet (erro do transporte) chega como E1. */
    @Test fun offlineMapsToE1() = runBlocking {
        try {
            GeminiClient { throw ProviderError.SemConexao }.validateKey(testSecret)
            fail("Deveria falhar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.SemConexao, e)
        }
    }

    /** R16 / PV2: modelos paginados, só os com `tts`, sem o prefixo `models/`. */
    @Test fun geminiListsTTSModelsAcrossPages() = runBlocking {
        val fake = FakeTransport { request ->
            if (request.query?.contains("pageToken") == true) {
                FakeTransport.response(body = """{"models":[{"name":"models/gemini-3.8-flash-lite-tts","displayName":"Flash-Lite TTS"}]}""")
            } else {
                FakeTransport.response(
                    body = """{"models":[{"name":"models/gemini-3.8-flash-tts","displayName":"Gemini 3.8 Flash TTS"},
                       {"name":"models/gemini-3.8-flash","displayName":"Gemini 3.8 Flash"}],"nextPageToken":"pagina2"}""",
                )
            }
        }
        val models = GeminiClient(fake).listModels(testSecret)
        assertEquals(listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts"), models.map { it.id })
        assertEquals("Gemini 3.8 Flash TTS", models.first().name)
        assertEquals(2, fake.requests.size)
        assertTrue(fake.requests[1].query!!.contains("pageToken=pagina2"))
    }

    /** R16: padrão = flash-lite de versão mais alta; sem ele, o flash mais alto; estável vence prévia. */
    @Test fun geminiDefaultModelPrefersNewestFlashLite() {
        val models = listOf("gemini-2.5-flash-preview-tts", "gemini-3.8-flash-tts", "gemini-3.1-flash-lite-tts",
            "gemini-3.8-flash-lite-tts", "gemini-3.8-pro-tts").map { VoiceModel(it, it) }
        assertEquals("gemini-3.8-flash-lite-tts", GeminiClient.defaultModel(models)?.id)
        assertEquals("gemini-3.8-flash-tts", GeminiClient.defaultModel(models.filter { !it.id.contains("lite") })?.id)
        val previews = listOf("gemini-3.1-flash-tts-preview", "gemini-3.1-flash-tts").map { VoiceModel(it, it) }
        assertEquals("gemini-3.1-flash-tts", GeminiClient.defaultModel(previews)?.id)
        assertEquals("gemini-3.8-flash-lite-tts", ProviderDirectory.defaultModel(Provedor.GEMINI, models))
        assertNull(GeminiClient.defaultModel(emptyList()))
    }

    /** Gemini: 30 vozes fixas e voz padrão Kore (R16, seção 13.2). */
    @Test fun geminiVoices() {
        assertEquals(30, GeminiVoices.all.size)
        assertEquals(30, GeminiVoices.all.toSet().size)
        assertEquals("Kore", ProviderDirectory.defaultVoice(Provedor.GEMINI, GeminiVoices.voices)?.id)
    }

    /** ElevenLabs mostra o saldo da conta (13.4) com a chave no header `xi-api-key`. */
    @Test fun elevenLabsCredits() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(body = """{"character_count":58800,"character_limit":100000,"tier":"creator"}""") }
        val credits = ElevenLabsClient(fake).credits(testSecret)
        assertEquals(41_200, credits.remaining)
        assertEquals("Créditos: 41.200 de 100.000", credits.displayText)
        val request = fake.requests.single()
        assertEquals("https://api.elevenlabs.io/v1/user/subscription", request.url)
        assertEquals(testSecret, request.headers["xi-api-key"])
    }

    /** R16: modelos com `can_do_text_to_speech`, padrão `eleven_multilingual_v2`; vozes paginadas, padrão a primeira. */
    @Test fun elevenLabsModelsAndVoices() = runBlocking {
        val fake = FakeTransport { request ->
            when {
                request.path == "/v1/models" -> FakeTransport.response(
                    body = """[{"model_id":"eleven_flash_v2_5","name":"Flash v2.5","can_do_text_to_speech":true},
                 {"model_id":"eleven_multilingual_v2","name":"Multilingual v2","can_do_text_to_speech":true},
                 {"model_id":"eleven_english_sts_v2","name":"STS","can_do_text_to_speech":false}]""",
                )
                request.query?.contains("next_page_token") == true ->
                    FakeTransport.response(body = """{"voices":[{"voice_id":"v2","name":"Clara"}],"has_more":false}""")
                else -> FakeTransport.response(body = """{"voices":[{"voice_id":"v1","name":"Bento"}],"has_more":true,"next_page_token":"p2"}""")
            }
        }
        val client = ElevenLabsClient(fake)
        val models = client.listModels(testSecret)
        assertEquals(listOf("eleven_flash_v2_5", "eleven_multilingual_v2"), models.map { it.id })
        assertEquals("eleven_multilingual_v2", ElevenLabsClient.defaultModel(models)?.id)
        val voices = client.listVoices(testSecret)
        assertEquals(listOf("Bento", "Clara"), voices.map { it.name })
        assertEquals("v1", ProviderDirectory.defaultVoice(Provedor.ELEVENLABS, voices)?.id)
    }

    /** Status do 429 com Retry-After, 5xx, 400 chegam como erro de provedor (R8). */
    @Test fun statusMappingThroughClient() = runBlocking {
        val cases = listOf(
            Triple(429, mapOf("Retry-After" to "7"), ProviderError.Limite(7.0)),
            Triple(500, emptyMap(), ProviderError.Instavel),
            Triple(503, emptyMap(), ProviderError.Instavel),
            Triple(400, emptyMap(), ProviderError.TextoRecusado),
        )
        for ((status, headers, expected) in cases) {
            try {
                GeminiClient(FakeTransport { FakeTransport.response(status, headers = headers) }).validateKey(testSecret)
                fail("Deveria falhar com $status")
            } catch (e: ProviderError) {
                assertEquals(expected, e)
            }
        }
    }

    /** Redirecionamento devolvido pelo transporte (não seguido) é recusado como resposta inválida. */
    @Test fun redirectIsRefused() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(302, headers = mapOf("Location" to "https://outro-host.example/roubar")) }
        try {
            GeminiClient(fake).validateKey(testSecret)
            fail("Redirecionamento deveria ser recusado")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.RespostaInvalida, e)
        }
        assertEquals(1, fake.requests.size)
        assertFalse(fake.requests.any { it.url.contains("outro-host") })
    }

    /** OpenAI: validação com `GET /v1/models` e `Authorization: Bearer`; 401 vira E7. */
    @Test fun openAIValidationUsesBearerAndMapsE7() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(401) }
        val previous = ProviderDirectory.transport
        ProviderDirectory.transport = fake
        try {
            ProviderDirectory.validate(Provedor.OPENAI, testSecret)
            fail("Deveria recusar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.ChaveRecusada(Provedor.OPENAI), e)
        } finally {
            ProviderDirectory.transport = previous
        }
        val request = fake.requests.single()
        assertEquals("https://api.openai.com/v1/models", request.url)
        assertEquals("Bearer $testSecret", request.headers["Authorization"])
    }

    /** OpenAI (P1): só modelos com `tts`, em ordem; padrão `gpt-4o-mini-tts`; 13 vozes com `marin`. */
    @Test fun openAIModelsAndVoices() = runBlocking {
        val fake = FakeTransport {
            FakeTransport.response(body = """{"data":[{"id":"gpt-4o"},{"id":"tts-1"},{"id":"gpt-4o-mini-tts"},{"id":"tts-1-hd"},{"id":"whisper-1"}]}""")
        }
        val models = OpenAIClient(fake).listModels(testSecret)
        assertEquals(listOf("gpt-4o-mini-tts", "tts-1", "tts-1-hd"), models.map { it.id })
        assertEquals("gpt-4o-mini-tts", OpenAIClient.defaultModel(models)?.id)
        assertEquals(13, OpenAIVoices.all.size)
        assertEquals("marin", ProviderDirectory.defaultVoice(Provedor.OPENAI, OpenAIVoices.voices)?.id)
        assertEquals("Marin", OpenAIVoices.voices.first { it.id == "marin" }.name)
    }

    /** Chave da ElevenLabs sem "User → Read": 401 `missing_permissions` é aceito, sem saldo. */
    @Test fun elevenLabsKeyWithoutUserReadIsAccepted() = runBlocking {
        val fake = FakeTransport {
            FakeTransport.response(401, """{"detail":{"status":"missing_permissions","message":"The API key you used is missing the permission user_read."}}""")
        }
        assertNull(ElevenLabsClient(fake).checkKey(testSecret))
    }

    /** Chave inválida da ElevenLabs continua recusada (E7). */
    @Test fun elevenLabsInvalidKeyStillRejected() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(401, """{"detail":{"status":"invalid_api_key","message":"Invalid API key"}}""") }
        try {
            ElevenLabsClient(fake).checkKey(testSecret)
            fail("Deveria recusar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.ChaveRecusada(Provedor.ELEVENLABS), e)
        }
    }

    /** Catálogo da ElevenLabs: modelos, vozes e saldo numa busca (T13). */
    @Test fun elevenLabsCatalogHasCredits() = runBlocking {
        val fake = FakeTransport { request ->
            when (request.path) {
                "/v1/user/subscription" -> FakeTransport.response(body = """{"character_count":58800,"character_limit":100000}""")
                "/v1/models" -> FakeTransport.response(body = """[{"model_id":"eleven_multilingual_v2","name":"Multilingual v2","can_do_text_to_speech":true}]""")
                else -> FakeTransport.response(body = """{"voices":[{"voice_id":"v1","name":"Bento"}],"has_more":false}""")
            }
        }
        val previous = ProviderDirectory.transport
        ProviderDirectory.transport = fake
        try {
            val data = ProviderDirectory.fetchCatalog(Provedor.ELEVENLABS, testSecret, at = 1_000L)
            assertEquals("Créditos: 41.200 de 100.000", data.credits?.displayText)
            assertEquals("eleven_multilingual_v2", ProviderDirectory.defaultModel(Provedor.ELEVENLABS, data.models))
            assertEquals("Bento", ProviderDirectory.defaultVoice(Provedor.ELEVENLABS, data.voices)?.name)
            assertEquals(1_000L, data.savedAt)
        } finally {
            ProviderDirectory.transport = previous
        }
    }

    /** Páginas "Obter uma chave" (T13). */
    @Test fun keyPages() {
        assertEquals("https://aistudio.google.com/apikey", ProviderDirectory.keyPageUrl(Provedor.GEMINI))
        assertEquals("https://elevenlabs.io/app/settings/api-keys", ProviderDirectory.keyPageUrl(Provedor.ELEVENLABS))
        assertEquals("https://platform.openai.com/api-keys", ProviderDirectory.keyPageUrl(Provedor.OPENAI))
    }
}
