package com.dablab.lepramim.providers

import com.dablab.lepramim.providers.DeviceVoices.Info
import com.dablab.lepramim.providers.DeviceVoices.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lista de vozes do aparelho (critérios do épico 8.4, T16) e a frase S1. */
class DeviceVoicesTest {
    private val sample = listOf(
        Info("br.luciana", "Luciana", "pt-BR", Quality.PADRAO),
        Info("br.felipe", "Felipe", "pt-BR", Quality.APRIMORADA),
        Info("br.fernanda", "Fernanda", "pt-BR", Quality.PREMIUM),
        Info("pt.joana", "Joana", "pt-PT", Quality.APRIMORADA),
        Info("en.samantha", "Samantha", "en-US", Quality.APRIMORADA),
    )

    /** Critério 8.4: só vozes do idioma do item; nulo vira pt-BR (R22). */
    @Test fun filtersByItemLanguage() {
        assertEquals(listOf("br.felipe", "br.fernanda", "br.luciana"), DeviceVoices.filter(sample, null).map { it.id }.sorted())
        assertEquals(listOf("pt-BR", "pt-BR", "pt-BR"), DeviceVoices.filter(sample, "pt").map { it.language })
        assertEquals(listOf("pt.joana"), DeviceVoices.filter(sample, "pt-PT").map { it.id })
        assertEquals(listOf("en.samantha"), DeviceVoices.filter(sample, "en").map { it.id })
        assertTrue(DeviceVoices.filter(sample, "ja").isEmpty())
    }

    /** Critério 8.4: grupos Premium, Aprimorada, Padrão; melhor voz primeiro. */
    @Test fun groupsByQualityBestFirst() {
        val groups = DeviceVoices.grouped(DeviceVoices.filter(sample, null))
        assertEquals(listOf("Premium", "Aprimorada", "Padrão"), groups.map { it.first.title })
        assertEquals(listOf(listOf("Fernanda"), listOf("Felipe"), listOf("Luciana")), groups.map { g -> g.second.map { it.name } })
        assertEquals("br.fernanda", DeviceVoices.best(DeviceVoices.filter(sample, null))?.id)
    }

    /** Critério 8.4: dica D1 só quando só há voz padrão (e o item é em português). */
    @Test fun downloadTipOnlyWithStandardVoices() {
        assertTrue(DeviceVoices.needsDownloadTip(listOf(sample[0]), null))
        assertTrue(DeviceVoices.needsDownloadTip(emptyList(), null))
        assertFalse(DeviceVoices.needsDownloadTip(sample.take(2), null))
        assertFalse(DeviceVoices.needsDownloadTip(emptyList(), "ja"))
        assertTrue(DeviceVoices.needsDownloadTip(listOf(sample[0]), "pt-BR"))
        assertEquals(
            "Para vozes mais naturais, instale ou atualize as vozes em Configurações > Acessibilidade > " +
                "Saída de conversão de texto em voz > Português (Brasil).",
            DeviceVoices.DOWNLOAD_TIP,
        )
    }

    /** Qualidade do `TextToSpeech`: muito alta → Premium, alta → Aprimorada, resto → Padrão. */
    @Test fun qualityMapping() {
        assertEquals(Quality.PREMIUM, DeviceVoices.quality(500))
        assertEquals(Quality.APRIMORADA, DeviceVoices.quality(400))
        assertEquals(Quality.PADRAO, DeviceVoices.quality(300))
        assertEquals(Quality.PADRAO, DeviceVoices.quality(100))
    }

    /** Nomes técnicos viram nomes amigáveis numerados por idioma; o id continua o nome técnico. */
    @Test fun friendlyNames() {
        val infos = DeviceVoices.friendlyNames(listOf(
            Triple("pt-br-x-pte-local", "pt-BR", Quality.APRIMORADA),
            Triple("pt-br-x-afs-local", "pt-BR", Quality.PADRAO),
            Triple("en-us-x-sfg-local", "en-US", Quality.PADRAO),
        ))
        val br = infos.filter { it.language == "pt-BR" }
        assertEquals(listOf("pt-br-x-afs-local", "pt-br-x-pte-local"), br.map { it.id })
        assertEquals(listOf("Voz 1", "Voz 2"), br.map { it.name })
        assertTrue(infos.first { it.language == "en-US" }.name.startsWith("Inglês"))
    }

    /** A amostra usa a frase S1 (seção 15). */
    @Test fun samplePhrase() {
        assertEquals("Olá. Esta é a voz que vai ler seus artigos e documentos.", VoiceSampler.SAMPLE_TEXT)
    }
}
