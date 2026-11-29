package com.dablab.lepramim.providers

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.FeatureFlags
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Catálogo com cache de 24 h, máscara da chave e disponibilidade (critérios 8.3 e 8.5, R16). */
class ProviderSettingsTest {
    private val testSecret = "chave-de-teste-a1B2"
    private val start = 1_795_000_000_000L
    private val hour = 3_600_000L

    /** R16: catálogo em cache por 24 h; sem rede usa o cache marcado como offline; chave recusada não cai no cache. */
    @Test fun catalogCacheAndOffline() = runBlocking {
        val dir = Files.createTempDirectory("catalog").toFile()
        val fresh = ProviderCatalogData(listOf(VoiceModel("m", "m")), emptyList(), start)

        val first = ProviderCatalog(dir) { start }.resolve(Provedor.GEMINI) { fresh }
        assertFalse(first.isOffline)

        val cached = ProviderCatalog(dir) { start + 23 * hour }.resolve(Provedor.GEMINI) { fail("Não deveria buscar"); throw ProviderError.Instavel }
        assertEquals(fresh, cached.data)

        val later = ProviderCatalog(dir) { start + 25 * hour }
        assertFalse(later.isFresh(later.load(Provedor.GEMINI)!!))
        val offline = later.resolve(Provedor.GEMINI) { throw ProviderError.SemConexao }
        assertTrue(offline.isOffline)
        assertEquals(start, offline.data.savedAt)

        try {
            later.resolve(Provedor.GEMINI) { throw ProviderError.ChaveRecusada(Provedor.GEMINI) }
            fail("Deveria lançar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.ChaveRecusada(Provedor.GEMINI), e)
        }

        // Atualizar força a busca, mesmo com cache válido.
        val refreshed = ProviderCatalog(dir) { start + hour }.resolve(Provedor.GEMINI, forceRefresh = true) {
            ProviderCatalogData(emptyList(), GeminiVoices.voices, it)
        }
        assertEquals(start + hour, refreshed.data.savedAt)
    }

    /** O arquivo do cache fica em `<pasta>/<provedor>.json` e nunca contém a chave (seção 20.2). */
    @Test fun cacheFileNeverHasKey() = runBlocking {
        val dir = Files.createTempDirectory("catalog").toFile()
        val fake = FakeTransport { FakeTransport.response(body = """{"models":[{"name":"models/gemini-3.8-flash-lite-tts","displayName":"Flash-Lite"}]}""") }
        val previous = ProviderDirectory.transport
        ProviderDirectory.transport = fake
        try {
            val catalog = ProviderCatalog(dir) { start }
            catalog.resolve(Provedor.GEMINI) { at -> ProviderDirectory.fetchCatalog(Provedor.GEMINI, testSecret, at) }
            val files = dir.listFiles()!!.toList()
            assertEquals(listOf("gemini.json"), files.map { it.name })
            assertFalse(files.single().readText().contains(testSecret))
            assertEquals("gemini-3.8-flash-lite-tts", catalog.load(Provedor.GEMINI)?.models?.single()?.id)
            catalog.clear(Provedor.GEMINI)
            assertNull(catalog.load(Provedor.GEMINI))
        } finally {
            ProviderDirectory.transport = previous
        }
    }

    /** Saldo da ElevenLabs guardado no catálogo. */
    @Test fun catalogCredits() {
        val data = ProviderCatalogData(emptyList(), emptyList(), start, creditsRemaining = 41_200, creditsLimit = 100_000)
        assertEquals("Créditos: 41.200 de 100.000", data.credits?.displayText)
        assertNull(ProviderCatalogData(emptyList(), emptyList(), start).credits)
    }

    /** Máscara: "••••" + 4 últimos caracteres (T13). */
    @Test fun mask() {
        assertEquals("••••XyZ9", KeyStore.mask("qualquer-coisa-XyZ9"))
        assertEquals("••••a1B2", KeyStore.mask(testSecret))
    }

    /** Critério 8.3: voz do aparelho sempre; pago só com chave; OpenAI conforme a flag (P1). */
    @Test fun availability() {
        val none = KeyAvailability { false }
        val gemini = KeyAvailability { it == Provedor.GEMINI }
        assertTrue(ProviderAvailability.isUsable(Provedor.VOZ_APARELHO, none))
        assertFalse(ProviderAvailability.isUsable(Provedor.GEMINI, none))
        assertTrue(ProviderAvailability.isUsable(Provedor.GEMINI, gemini))
        assertFalse(ProviderAvailability.isUsable(Provedor.ELEVENLABS, gemini))
        assertEquals(Provedor.VOZ_APARELHO, ProviderAvailability.listed().first())
        assertEquals(FeatureFlags.OPENAI_ENABLED, Provedor.OPENAI in ProviderAvailability.listed())
        assertNotNull(ProviderAvailability.listed().firstOrNull { it == Provedor.ELEVENLABS })
    }
}
