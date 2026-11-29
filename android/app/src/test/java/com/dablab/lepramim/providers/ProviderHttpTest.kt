package com.dablab.lepramim.providers

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.generation.GenerationMessages
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Mapeamento de status e transporte (R8, E7, E9, E13, seção 20.2). A "chave" é um texto de teste. */
class ProviderHttpTest {
    private val testSecret = "chave-de-teste-1234"

    private fun err(status: Int, body: String = "", retryAfter: String? = null, p: Provedor = Provedor.GEMINI) =
        ProviderHttp.errorFor(status, retryAfter, body.toByteArray(), p)

    /** R8: 2xx sem erro; 401/403 E7; 429 com Retry-After; 5xx instável; 400 texto recusado; 404 modelo; 402 sem saldo. */
    @Test fun statusMapping() {
        assertNull(err(200))
        assertNull(err(204))
        assertEquals(ProviderError.ChaveRecusada(Provedor.GEMINI), err(401))
        assertEquals(ProviderError.ChaveRecusada(Provedor.GEMINI), err(403))
        assertEquals(ProviderError.Limite(7.0), err(429, retryAfter = "7"))
        assertEquals(ProviderError.Limite(null), err(429))
        assertEquals(ProviderError.Instavel, err(500))
        assertEquals(ProviderError.Instavel, err(503))
        assertEquals(ProviderError.TextoRecusado, err(400))
        assertEquals(ProviderError.ModeloIndisponivel, err(404))
        assertEquals(ProviderError.SemSaldo(Provedor.GEMINI), err(402))
        assertEquals(ProviderError.RespostaInvalida, err(418))
    }

    /** Seção 20.2: redirecionamento (3xx não seguido) vira resposta inválida. */
    @Test fun redirectIsInvalidResponse() {
        for (status in listOf(301, 302, 307, 308)) assertEquals(ProviderError.RespostaInvalida, err(status))
    }

    /** E13: conta sem saldo ou sem cota não é "não respondeu" nem "chave recusada". */
    @Test fun outOfCreditMapsToE13() {
        val openai = """{"error":{"message":"You exceeded your current quota.","type":"insufficient_quota","code":"insufficient_quota"}}"""
        val gemini = """{"error":{"code":429,"message":"Quota exceeded for metric: generate_requests, limit: 0, model: tts","status":"RESOURCE_EXHAUSTED"}}"""
        val geminiQuota = """{"error":{"details":[{"quotaValue": "0"}]}}"""
        val eleven = """{"detail":{"status":"quota_exceeded","message":"This request exceeds your quota."}}"""
        assertEquals(ProviderError.SemSaldo(Provedor.OPENAI), err(429, openai, p = Provedor.OPENAI))
        assertEquals(ProviderError.SemSaldo(Provedor.GEMINI), err(429, gemini))
        assertEquals(ProviderError.SemSaldo(Provedor.GEMINI), err(429, geminiQuota))
        assertEquals(ProviderError.SemSaldo(Provedor.ELEVENLABS), err(401, eleven, p = Provedor.ELEVENLABS))
        assertEquals(
            "Sua conta na OpenAI está sem saldo ou sem cota para gerar voz. Confira o faturamento na sua conta.",
            GenerationMessages.messageOutsideGeneration(ProviderError.SemSaldo(Provedor.OPENAI), Provedor.OPENAI),
        )
    }

    /** 429 comum (limite por minuto, "limit: 10") continua sendo limite, com nova tentativa (R8). */
    @Test fun rateLimitStaysRetryable() {
        val body = """{"error":{"code":429,"message":"Quota exceeded for metric: requests_per_minute, limit: 10","status":"RESOURCE_EXHAUSTED"}}"""
        val error = err(429, body)
        assertEquals(ProviderError.Limite(null), error)
        assertTrue(error!!.isRetryable)
    }

    /** Retry-After em segundos (R8). */
    @Test fun retryAfterParsing() {
        assertEquals(30.0, ProviderHttp.retryAfter("30")!!, 0.0)
        assertEquals(1.5, ProviderHttp.retryAfter(" 1.5 ")!!, 0.0)
        assertNull(ProviderHttp.retryAfter("Wed, 21 Oct 2026 07:28:00 GMT"))
        assertNull(ProviderHttp.retryAfter(null))
    }

    /** Sem internet vira E1; timeout e demais, instável. */
    @Test fun transportMapping() {
        assertEquals(ProviderError.SemConexao, ProviderHttp.mapTransport(UnknownHostException("x"), null))
        assertEquals(ProviderError.SemConexao, ProviderHttp.mapTransport(IOException("x"), false))
        assertEquals(ProviderError.Instavel, ProviderHttp.mapTransport(SocketTimeoutException("x"), true))
        assertEquals(ProviderError.Instavel, ProviderHttp.mapTransport(IOException("reset"), null))
    }

    /** A chave vai só no header, nunca na URL; o erro não cita a chave. */
    @Test fun keyOnlyInHeader() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(401) }
        val http = ProviderHttp(Provedor.GEMINI, "generativelanguage.googleapis.com", fake)
        try {
            http.send(path = "/v1beta/models?pageSize=1", authHeader = "x-goog-api-key", secret = testSecret)
            fail("Deveria recusar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.ChaveRecusada(Provedor.GEMINI), e)
            assertFalse(e.message.orEmpty().contains(testSecret))
            assertFalse(GenerationMessages.messageOutsideGeneration(e, Provedor.GEMINI).contains(testSecret))
        }
        val request = fake.requests.single()
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1", request.url)
        assertEquals(testSecret, request.headers["x-goog-api-key"])
        assertFalse(request.url.contains(testSecret))
        assertFalse(request.toString().contains(testSecret))
    }

    /** Caminho que mudaria o host é recusado antes de sair qualquer requisição. */
    @Test fun refusesOtherHost() = runBlocking {
        val fake = FakeTransport { FakeTransport.response(200) }
        val http = ProviderHttp(Provedor.GEMINI, "generativelanguage.googleapis.com", fake)
        try {
            http.send(path = "@outro-host.example/roubar", authHeader = "h", secret = testSecret)
            fail("Deveria recusar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.RespostaInvalida, e)
        }
        assertTrue(fake.requests.isEmpty())
    }

    /** Id de voz da ElevenLabs: `-` não é codificado; `/` e `?` são. */
    @Test fun pathSegmentEncoding() {
        assertEquals("voz-1", ProviderHttp.encodePathSegment("voz-1"))
        assertEquals("a%2Fb%3Fc", ProviderHttp.encodePathSegment("a/b?c"))
        assertEquals("p%C3%A1gina", ProviderHttp.encodeQueryToken("página"))
        assertEquals("abc%3D%3D", ProviderHttp.encodeQueryToken("abc=="))
    }
}
