package com.dablab.lepramim.generation

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.data.StatusTrecho
import com.dablab.lepramim.domain.ChunkCost
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Testes do GenerationStore (seção 7.5, R10, R11) e do AudioJanitor (3.4). */
@RunWith(AndroidJUnit4::class)
class GenerationStoreInstrumentedTest {
    private val sample = "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central " +
        "um rapaz aqui do bairro, que eu conheço de vista e de chapéu."
    private val gemini = GenerationRequest(Provedor.GEMINI, "modelo-tts-de-teste", "Kore", "Kore", 0.01, 0.02)
    private val device = GenerationRequest(Provedor.VOZ_APARELHO, null, "pt-BR.voz", "Voz do aparelho")

    private fun drafts(text: String, count: Int): List<Chunker.Draft> {
        val size = text.length / count
        return (0 until count).map { i ->
            val start = i * size
            val end = if (i == count - 1) text.length else start + size
            Chunker.Draft(text.substring(start, end), start, end)
        }
    }

    private suspend fun item(env: GenerationTestEnv, title: String = "Dom Casmurro") =
        env.library.save(env.library.newItem(title, sample, OrigemItem.DOCUMENTO))

    /** Trechos pendentes com `ordem` 0..n-1. */
    @Test fun createGenerationNumbersChunksUniquely() = runBlocking {
        val env = GenerationTestEnv()
        val it = item(env)
        val id = env.store.createGeneration(it.id, gemini, drafts(sample, 3))
        val chunks = env.db.chunks().forGeneration(id)
        assertEquals(listOf(0, 1, 2), chunks.map { c -> c.ordem })
        assertTrue(chunks.all { c -> c.status == StatusTrecho.PENDENTE })
        val g = env.generation(id)!!
        assertEquals(StatusGeracao.PENDENTE, g.status)
        assertEquals(3, g.totalTrechos)
        assertEquals(it.id, g.itemId)
    }

    /** R10: campos desnormalizados, um gasto por trecho pago, conclui no último; repetir não conta duas vezes. */
    @Test fun markChunkReadyUpdatesFieldsAndCreatesSpend() = runBlocking {
        val env = GenerationTestEnv()
        val it = item(env)
        val id = env.store.createGeneration(it.id, gemini, drafts(sample, 2))
        val chunks = env.db.chunks().forGeneration(id)
        env.store.markChunkReady(chunks[0].id, "$id/0.m4a", FormatoAudio.M4A, 4.5, ChunkCost(0.01, null))
        var g = env.generation(id)!!
        assertEquals(1, g.trechosProntos)
        assertEquals(chunks[0].texto.length, g.caracteresEnviados)
        assertEquals(4.5, g.duracaoTotalSegundos, 0.0001)
        assertEquals(StatusGeracao.PENDENTE, g.status)
        env.store.markChunkReady(chunks[0].id, "$id/0.m4a", FormatoAudio.M4A, 4.5, ChunkCost(0.01, null))
        env.store.markChunkReady(chunks[1].id, "$id/1.m4a", FormatoAudio.M4A, 5.0, ChunkCost(0.02, null))
        g = env.generation(id)!!
        assertEquals(2, g.trechosProntos)
        assertEquals(sample.length, g.caracteresEnviados)
        assertEquals(9.5, g.duracaoTotalSegundos, 0.0001)
        assertEquals(StatusGeracao.CONCLUIDA, g.status)
        assertEquals(env.now, g.concluidaEm)
        val spends = env.db.spends().all()
        assertEquals(2, spends.size)
        assertTrue(spends.all { s -> s.provedor == Provedor.GEMINI && s.modelo == "modelo-tts-de-teste" })
        assertEquals(sample.length, spends.sumOf { s -> s.caracteres })
        assertEquals(0.03, spends.sumOf { s -> s.custoEstimadoUsd ?: 0.0 }, 0.0001)
    }

    /** R10: a voz do aparelho não gera gasto. */
    @Test fun deviceVoiceCreatesNoSpend() = runBlocking {
        val env = GenerationTestEnv()
        val id = env.store.createGeneration(item(env).id, device, drafts(sample, 1))
        val c = env.db.chunks().forGeneration(id).first()
        env.store.markChunkReady(c.id, "x/0.m4a", FormatoAudio.M4A, 2.0, ChunkCost.FREE)
        assertTrue(env.db.spends().all().isEmpty())
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(id)?.status)
    }

    /** R11: `gerando` → `pendente`; `pausada` não volta sozinha. */
    @Test fun resumePendingResetsChunksAndSkipsPaused() = runBlocking {
        val env = GenerationTestEnv()
        val running = env.store.createGeneration(item(env, "Em geração").id, gemini, drafts(sample, 2))
        val paused = env.store.createGeneration(item(env, "Pausado").id, gemini, drafts(sample, 2))
        env.store.setGenerating(running)
        env.store.setGenerating(paused)
        env.store.pause(paused)
        for (gid in listOf(running, paused)) env.store.markChunkGenerating(env.db.chunks().forGeneration(gid).first().id)
        assertEquals(listOf(running), env.store.resumePending())
        assertTrue((env.db.chunks().forGeneration(running) + env.db.chunks().forGeneration(paused)).all { it.status == StatusTrecho.PENDENTE })
    }

    /** "Remover áudio" apaga arquivos e geração; o texto fica. */
    @Test fun removeAudioKeepsItemText() = runBlocking {
        val env = GenerationTestEnv()
        val it = item(env)
        val id = env.store.createGeneration(it.id, device, drafts(sample, 1))
        val c = env.db.chunks().forGeneration(id).first()
        val path = env.audio.relativePath(id, 0, FormatoAudio.M4A)
        env.audio.generationDir(id)
        env.audio.file(path).writeBytes(byteArrayOf(0, 1))
        env.store.markChunkReady(c.id, path, FormatoAudio.M4A, 2.0, ChunkCost.FREE)
        env.store.removeAudio(it.id)
        assertFalse(env.audio.file(path).exists())
        assertTrue(env.db.generations().all().isEmpty())
        assertTrue(env.db.chunks().forGeneration(id).isEmpty())
        assertEquals(sample, env.db.items().get(it.id)?.texto)
    }

    /** 0..1 geração por item: criar outra é recusado. */
    @Test fun createGenerationRejectsItemThatAlreadyHasOne() = runBlocking {
        val env = GenerationTestEnv()
        val it = item(env)
        env.store.createGeneration(it.id, device, drafts(sample, 1))
        try {
            env.store.createGeneration(it.id, gemini, drafts(sample, 1))
            fail("deveria recusar")
        } catch (e: GenerationStoreException) {
            assertEquals(GenerationStoreException.ItemJaTemGeracao, e)
        }
    }

    /** Órfã sem registro é apagada; troca registrada com item vivo fica. */
    @Test fun removeOrphanGenerationsKeepsRegisteredReplacement() = runBlocking {
        val env = GenerationTestEnv()
        val it = item(env)
        env.store.createGeneration(it.id, device, drafts(sample, 1))
        val replacement = env.store.createReplacementGeneration(it.id, gemini, drafts(sample, 1))
        env.registry.register("x", it.id) // registro sem geração: ignorado
        val orphan = env.store.createReplacementGeneration(it.id, gemini, drafts(sample, 1))
        env.registry.remove(orphan)
        assertEquals(1, env.store.removeOrphanGenerations())
        assertTrue(env.generation(replacement) != null)
        assertNull(env.generation(orphan))
    }

    /** AudioJanitor: só o arquivo sem trecho correspondente sai. */
    @Test fun janitorRemovesOnlyOrphans() = runBlocking {
        val env = GenerationTestEnv()
        val id = env.store.createGeneration(item(env).id, device, drafts(sample, 1))
        val c = env.db.chunks().forGeneration(id).first()
        val kept = env.audio.relativePath(id, 0, FormatoAudio.M4A)
        env.audio.generationDir(id)
        env.audio.file(kept).writeBytes(byteArrayOf(1))
        env.store.markChunkReady(c.id, kept, FormatoAudio.M4A, 1.0, ChunkCost.FREE)
        env.audio.generationDir("sobra")
        env.audio.file("sobra/3.m4a").writeBytes(byteArrayOf(1))
        assertEquals(1, AudioJanitor.sweep(env.db, env.audio))
        assertEquals(listOf(kept), env.audio.allRelativeFiles())
    }
}
