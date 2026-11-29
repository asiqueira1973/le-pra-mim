package com.dablab.lepramim.providers

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.generation.chunkLimit
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Corpos e respostas dos provedores pagos (épico 8.6): R17, R18, R19, T15. A conversão para
 * `.m4a` usa `MediaCodec` (só no aparelho); aqui se confere o que é puro e as requisições.
 */
class PaidProvidersTest {
    private val testSecret = "chave-de-teste-9999"
    private val liteModel = "gemini-3.8-flash-lite-tts"

    private fun context(model: String?, voice: String = "Kore", style: String = "") = SynthesisContext(
        voiceId = voice, model = model, language = null, previousText = null, nextText = null,
        outputWithoutExtension = File(Files.createTempDirectory("lepramim").toFile(), "trecho"), styleInstructions = style,
    )

    /** R18: modelo anterior ao 3.8 recebe o preâmbulo literal, com a voz e a modalidade de áudio. */
    @Test fun geminiPreambleForOlderModels() {
        val json = GeminiProvider.requestBody("Uma noite destas.", "Kore", null, "", "gemini-3.1-flash-tts-preview")
        val text = json.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertEquals(
            "Leia em voz alta, em português do Brasil, com ritmo natural de narração, exatamente o texto após a linha TEXTO:. " +
                "Não acrescente nada.\nTEXTO:\nUma noite destas.",
            text,
        )
        val config = json.getJSONObject("generationConfig")
        assertEquals("AUDIO", config.getJSONArray("responseModalities").getString(0))
        assertEquals("Kore", config.getJSONObject("speechConfig").getJSONObject("voiceConfig")
            .getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
    }

    /** R18 revisada: no 3.8 em diante vai só o texto do trecho, mesmo com estilo. */
    @Test fun gemini38SendsOnlyTheText() {
        val json = GeminiProvider.requestBody("Uma noite destas.", "Kore", null, "tom calmo", liteModel)
        val text = json.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertEquals("Uma noite destas.", text)
        assertTrue(GeminiProvider.readsTextVerbatim("gemini-3.8-flash-tts"))
        assertTrue(GeminiProvider.readsTextVerbatim("gemini-4-flash-tts"))
        assertFalse(GeminiProvider.readsTextVerbatim("gemini-2.5-flash-preview-tts"))
    }

    /** R18: idioma não pt troca o nome no preâmbulo; estilo entra antes de TEXTO:. */
    @Test fun geminiPreambleLanguageAndStyle() {
        assertTrue(GeminiProvider.prompt("Hi.", "en", "").startsWith("Leia em voz alta, em inglês,"))
        assertTrue(GeminiProvider.prompt("Hola.", "es-ES", "").startsWith("Leia em voz alta, em espanhol,"))
        assertTrue(GeminiProvider.prompt("Oi.", "pt-PT", "").startsWith("Leia em voz alta, em português do Brasil,"))
        val styled = GeminiProvider.prompt("Oi.", null, "tom calmo")
        assertTrue(styled.contains("Não acrescente nada. Estilo: tom calmo.\nTEXTO:\nOi."))
    }

    /** O áudio sai de `inlineData.data` (base64); resposta só com texto é instável (RK3, R8). */
    @Test fun geminiAudioExtraction() {
        val audio = byteArrayOf(1, 2, 3, 4)
        val response = JSONObject().put("candidates", org.json.JSONArray().put(JSONObject().put("content", JSONObject().put(
            "parts", org.json.JSONArray()
                .put(JSONObject().put("text", "x"))
                .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "audio/L16").put("data", Base64.getEncoder().encodeToString(audio)))),
        )))).toString().toByteArray()
        assertArrayEquals(audio, GeminiProvider.audioData(response))
        val textOnly = """{"candidates":[{"content":{"parts":[{"text":"Não posso ler isso."}]}}]}""".toByteArray()
        for (body in listOf(textOnly, "nada".toByteArray(), "{}".toByteArray())) {
            try {
                GeminiProvider.audioData(body)
                fail("Deveria falhar")
            } catch (e: ProviderError) {
                assertEquals(ProviderError.Instavel, e)
            }
        }
    }

    /** A requisição de síntese vai ao host oficial com a chave só no header; 401/403/400/404 sem áudio. */
    @Test fun geminiSynthesisRequestAndErrors() = runBlocking {
        for ((status, expected) in listOf(401 to ProviderError.ChaveRecusada(Provedor.GEMINI), 403 to ProviderError.ChaveRecusada(Provedor.GEMINI),
            400 to ProviderError.TextoRecusado, 404 to ProviderError.ModeloIndisponivel)) {
            val fake = FakeTransport { FakeTransport.response(status) }
            try {
                GeminiProvider(GeminiClient(fake), testSecret).synthesize("Texto.", context(liteModel))
                fail("Deveria falhar com $status")
            } catch (e: ProviderError) {
                assertEquals(expected, e)
            }
            val request = fake.requests.single()
            assertEquals("POST", request.method)
            assertEquals("https://generativelanguage.googleapis.com/v1beta/models/$liteModel:generateContent", request.url)
            assertEquals(testSecret, request.headers["x-goog-api-key"])
            assertFalse(request.url.contains(testSecret))
        }
    }

    /** Sem modelo, o Gemini responde como modelo indisponível (E11), sem ir à rede. */
    @Test fun geminiWithoutModel() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(200) }
        try {
            GeminiProvider(GeminiClient(fake), testSecret).synthesize("Texto.", context(null))
            fail("Deveria falhar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.ModeloIndisponivel, e)
        }
        assertTrue(fake.requests.isEmpty())
    }

    /** R19: até 500 caracteres do trecho anterior (finais) e do seguinte (iniciais), e os ajustes da T15. */
    @Test fun elevenLabsContinuityAndSettings() {
        val previous = "a".repeat(700) + "FIM"
        val next = "INICIO" + "b".repeat(700)
        val json = ElevenLabsProvider.requestBody("Trecho do meio.", "eleven_multilingual_v2", previous, next, 0.4, 0.8)
        assertEquals("eleven_multilingual_v2", json.getString("model_id"))
        assertEquals("Trecho do meio.", json.getString("text"))
        assertEquals(500, json.getString("previous_text").length)
        assertTrue(json.getString("previous_text").endsWith("FIM"))
        assertEquals(500, json.getString("next_text").length)
        assertTrue(json.getString("next_text").startsWith("INICIO"))
        assertEquals(0.4, json.getJSONObject("voice_settings").getDouble("stability"), 0.0)
        assertEquals(0.8, json.getJSONObject("voice_settings").getDouble("similarity_boost"), 0.0)
    }

    /** R19 "quando o modelo aceitar": a família v3 não recebe continuidade; vazio não vai. */
    @Test fun elevenLabsV3HasNoContinuity() {
        val v3 = ElevenLabsProvider.requestBody("x", "eleven_v3", "antes", "depois", 0.5, 0.75)
        assertFalse(v3.has("previous_text"))
        assertFalse(v3.has("next_text"))
        val empty = ElevenLabsProvider.requestBody("x", "eleven_multilingual_v2", "", null, 0.5, 0.75)
        assertFalse(empty.has("previous_text"))
        assertFalse(empty.has("next_text"))
    }

    /** A URL de síntese da ElevenLabs leva o id de voz e o formato MP3 (R17), com `xi-api-key`. */
    @Test fun elevenLabsSynthesisRequest() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(400) }
        try {
            ElevenLabsProvider(ElevenLabsClient(fake), testSecret).synthesize("Texto.", context("eleven_multilingual_v2", voice = "voz-1"))
            fail("Deveria falhar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.TextoRecusado, e)
        }
        val request = fake.requests.single()
        assertEquals("https://api.elevenlabs.io/v1/text-to-speech/voz-1?output_format=mp3_44100_128", request.url)
        assertEquals(testSecret, request.headers["xi-api-key"])
    }

    /** Contexto não corta emoji ao meio. */
    @Test fun elevenLabsContextKeepsSurrogates() {
        val s = "😀".repeat(300) // 600 unidades UTF-16
        val suffix = ElevenLabsProvider.safeSuffix(s, 501)
        assertFalse(Character.isLowSurrogate(suffix.first()))
        val prefix = ElevenLabsProvider.safePrefix(s, 501)
        assertFalse(Character.isHighSurrogate(prefix.last()))
    }

    /** OpenAI (P1): `response_format: aac`, `instructions` só com estilo (T15). */
    @Test fun openAIRequestBody() {
        val json = OpenAIProvider.requestBody("Texto.", "gpt-4o-mini-tts", "marin", "calmo")
        assertEquals("gpt-4o-mini-tts", json.getString("model"))
        assertEquals("Texto.", json.getString("input"))
        assertEquals("marin", json.getString("voice"))
        assertEquals("aac", json.getString("response_format"))
        assertEquals("calmo", json.getString("instructions"))
        assertFalse(OpenAIProvider.requestBody("x", "m", "v", "  ").has("instructions"))
    }

    /** OpenAI: `/v1/audio/speech` com Bearer; corpo vazio é instável (R8). */
    @Test fun openAISpeechRequest() = runBlocking {
        val fake = FakeTransport { FakeTransport.bytes(ByteArray(0)) }
        try {
            OpenAIProvider(OpenAIClient(fake), testSecret).synthesize("Texto.", context("gpt-4o-mini-tts", voice = "marin", style = "calmo"))
            fail("Deveria falhar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.Instavel, e)
        }
        val request = fake.requests.single()
        assertEquals("https://api.openai.com/v1/audio/speech", request.url)
        assertEquals("Bearer $testSecret", request.headers["Authorization"])
        assertEquals("application/json", request.headers["Content-Type"])
        val body = JSONObject(String(request.body!!))
        assertEquals("calmo", body.getString("instructions"))
    }

    /** Limites por provedor (R5) chegam aos provedores. */
    @Test fun chunkLimits() {
        assertEquals(1_500, GeminiProvider(GeminiClient(), testSecret).chunkLimit)
        assertEquals(2_500, ElevenLabsProvider(ElevenLabsClient(), testSecret).chunkLimit)
        assertEquals(1_500, OpenAIProvider(OpenAIClient(), testSecret).chunkLimit)
        assertEquals(2_000, Provedor.VOZ_APARELHO.chunkLimit)
    }
}
