package com.dablab.lepramim.generation

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.data.StatusTrecho
import com.dablab.lepramim.providers.ProviderError
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Testes do motor de geração (épico 8.7, R7, R8, R10, R11, R14) sobre Room em memória. */
@RunWith(AndroidJUnit4::class)
class GenerationQueueInstrumentedTest {
    private fun queue(env: GenerationTestEnv, provider: FakeSpeechProvider, sleeper: RecordingSleeper = RecordingSleeper(),
                      store: GenerationStore = env.store) =
        GenerationQueue(store, makeProvider = { provider }, retry = RetryPolicy(sleeper))

    private fun test(block: suspend () -> Unit) = runBlocking { withTimeout(30_000) { block() } }

    private suspend fun waitFor(condition: suspend () -> Boolean) { while (!condition()) delay(10) }

    /** R7: 20 trechos, no máximo 2 em paralelo; todos prontos com arquivo e um gasto por trecho (R10); R19. */
    @Test fun runsTwentyChunksWithAtMostTwoInParallel() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(20)
        val provider = FakeSpeechProvider()
        val q = queue(env, provider)
        q.enqueue(id).join()
        q.waitUntilIdle()
        val g = env.generation(id)!!
        assertEquals(StatusGeracao.CONCLUIDA, g.status)
        assertEquals(20, g.trechosProntos)
        assertEquals(2, provider.maxInFlight.get())
        assertTrue(env.db.chunks().forGeneration(id).all { c -> c.arquivoAudio?.let { env.audio.file(it).exists() } == true })
        assertEquals(20, env.db.spends().all().size)
        assertEquals("Parágrafo 4 de teste com algumas palavras.", provider.contexts[5]?.previousText)
        assertEquals("Parágrafo 6 de teste com algumas palavras.", provider.contexts[5]?.nextText)
        assertNull(provider.contexts[0]?.previousText)
    }

    /** R7: uma geração ativa por vez; a segunda espera `pendente`. */
    @Test fun oneActiveGenerationAtATime() = test {
        val env = GenerationTestEnv()
        val first = env.makeGeneration(4, title = "Primeiro")
        val second = env.makeGeneration(4, title = "Segundo")
        val provider = FakeSpeechProvider()
        val q = queue(env, provider)
        q.enqueue(first).join()
        q.enqueue(second).join()
        assertEquals(first, q.activeId)
        assertEquals(StatusGeracao.PENDENTE, env.generation(second)?.status)
        q.waitUntilIdle()
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(first)?.status)
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(second)?.status)
        assertEquals(2, provider.maxInFlight.get())
    }

    /** R11: interromper no meio e reabrir retoma sem gerar de novo os prontos. */
    @Test fun killAndRelaunchResumesWithoutRegeneratingReadyChunks() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(20)
        val q = queue(env, FakeSpeechProvider { order, _ -> if (order < 7) FakeSpeechProvider.Behavior.Audio else FakeSpeechProvider.Behavior.Hang })
        q.enqueue(id).join()
        waitFor { (env.generation(id)?.trechosProntos ?: 0) >= 7 }
        q.suspendForBackgroundExpiry().join()
        // Simula o processo morto: trechos em requisição ficam `gerando`.
        env.db.chunks().forGeneration(id).filter { it.status == StatusTrecho.PENDENTE && it.ordem < 9 }
            .forEach { env.db.chunks().update(it.copy(status = StatusTrecho.GERANDO)) }
        assertEquals(StatusGeracao.GERANDO, env.generation(id)?.status)

        val relaunched = GenerationStore(env.db, env.audio, env.library, env.registry) { env.now }
        val second = FakeSpeechProvider()
        val q2 = queue(env, second, store = relaunched)
        q2.resumeOnLaunch().join()
        q2.waitUntilIdle()
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(id)?.status)
        assertEquals(20, env.generation(id)?.trechosProntos)
        assertTrue("regerou trecho pronto: ${second.callsByOrder}", second.callsByOrder.keys.all { it >= 7 })
        assertEquals(13, second.callsByOrder.size)
    }

    /** R8: 401 falha a geração inteira com E7, sem novas tentativas. */
    @Test fun rejectedKeyFailsWholeGeneration() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(6)
        val sleeper = RecordingSleeper()
        val provider = FakeSpeechProvider { _, _ -> FakeSpeechProvider.Behavior.Fail(ProviderError.ChaveRecusada(Provedor.GEMINI)) }
        val q = queue(env, provider, sleeper)
        q.enqueue(id).join()
        q.waitUntilIdle()
        val g = env.generation(id)!!
        assertEquals(StatusGeracao.FALHOU, g.status)
        assertEquals("chave_recusada", g.erroCodigo)
        assertEquals("A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini.", g.erroMensagem)
        assertTrue(sleeper.delays.isEmpty())
        assertTrue(provider.callsByOrder.values.sum() <= 2)
    }

    /** Provedor pago sem chave: mesma reação do 401 (E7). */
    @Test fun missingKeyFailsLike401() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(2)
        val q = GenerationQueue(env.store, makeProvider = { throw ProviderError.ChaveRecusada(Provedor.GEMINI) })
        q.enqueue(id).join()
        q.waitUntilIdle()
        assertEquals(StatusGeracao.FALHOU, env.generation(id)?.status)
        assertEquals("chave_recusada", env.generation(id)?.erroCodigo)
    }

    /** R8: tentativas esgotadas pausam com E8; "Tentar de novo" retoma e conclui. */
    @Test fun exhaustedRetriesPauseWithE8AndResume() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(4)
        val sleeper = RecordingSleeper()
        val q = queue(env, FakeSpeechProvider { order, attempt ->
            if (order == 2 && attempt <= 4) FakeSpeechProvider.Behavior.Fail(ProviderError.Instavel) else FakeSpeechProvider.Behavior.Audio
        }, sleeper)
        q.enqueue(id).join()
        q.waitUntilIdle()
        var g = env.generation(id)!!
        assertEquals(StatusGeracao.PAUSADA, g.status)
        assertEquals("A Google Gemini não respondeu depois de 3 tentativas. A geração foi pausada e nada do que já ficou pronto foi perdido.", g.erroMensagem)
        assertEquals(listOf(2.0, 6.0, 18.0), sleeper.delays)
        val failed = env.db.chunks().forGeneration(id).first { it.ordem == 2 }
        assertEquals(StatusTrecho.FALHOU, failed.status)
        assertEquals(3, failed.tentativas)
        q.resume(id).join()
        q.waitUntilIdle()
        g = env.generation(id)!!
        assertEquals(StatusGeracao.CONCLUIDA, g.status)
    }

    /** E9: texto recusado pausa; "Pular trecho" grava 0,5 s de silêncio, marca pulado e conclui sem gasto dele. */
    @Test fun rejectedTextPausesAndSkipChunkContinues() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(3)
        val q = queue(env, FakeSpeechProvider { order, _ ->
            if (order == 1) FakeSpeechProvider.Behavior.Fail(ProviderError.TextoRecusado) else FakeSpeechProvider.Behavior.Audio
        })
        q.enqueue(id).join()
        q.waitUntilIdle()
        assertEquals(StatusGeracao.PAUSADA, env.generation(id)?.status)
        assertEquals("A Google Gemini recusou um trecho deste texto.", env.generation(id)?.erroMensagem)
        val rejected = env.db.chunks().forGeneration(id).first { it.ordem == 1 }
        assertEquals(rejected.texto, env.store.playerSnapshot(env.generation(id)!!.itemId!!)?.failedChunk?.text)
        q.skipChunk(rejected.id, id)
        q.waitUntilIdle()
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(id)?.status)
        val skipped = env.db.chunks().forGeneration(id).first { it.ordem == 1 }
        assertEquals("pulado", skipped.erroCodigo)
        assertEquals(0.5, skipped.duracaoSegundos ?: 0.0, 0.1)
        assertEquals(2, env.db.spends().all().size)
    }

    /** Pausar e retomar pela pessoa; o que estava em andamento é salvo e nada é gerado duas vezes. */
    @Test fun userPauseAndResume() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(10)
        val provider = FakeSpeechProvider()
        val q = queue(env, provider)
        q.enqueue(id).join()
        waitFor { (env.generation(id)?.trechosProntos ?: 0) >= 2 }
        q.pause(id).join()
        q.waitUntilIdle()
        var g = env.generation(id)!!
        assertEquals(StatusGeracao.PAUSADA, g.status)
        assertNull(g.erroCodigo)
        assertTrue(g.trechosProntos < 10)
        assertFalse(env.db.chunks().forGeneration(id).any { it.status == StatusTrecho.GERANDO })
        q.resume(id).join()
        q.waitUntilIdle()
        g = env.generation(id)!!
        assertEquals(StatusGeracao.CONCLUIDA, g.status)
        assertTrue(provider.callsByOrder.values.all { it == 1 })
    }

    /** "Retomar" logo depois de "Pausar" não se perde. */
    @Test fun resumeRightAfterPauseKeepsGoing() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(8)
        val q = queue(env, FakeSpeechProvider())
        q.enqueue(id).join()
        waitFor { (env.generation(id)?.trechosProntos ?: 0) >= 1 }
        q.pause(id).join()
        q.resume(id).join()
        q.waitUntilIdle()
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(id)?.status)
    }

    /** C3: cancelar apaga trechos e arquivos já gerados; o item fica só com texto. */
    @Test fun cancelDeletesChunksAndFiles() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(8)
        val itemId = env.generation(id)!!.itemId!!
        val q = queue(env, FakeSpeechProvider { order, _ -> if (order < 3) FakeSpeechProvider.Behavior.Audio else FakeSpeechProvider.Behavior.Hang })
        q.enqueue(id).join()
        waitFor { (env.generation(id)?.trechosProntos ?: 0) >= 3 }
        q.cancel(id).join()
        assertNull(env.generation(id))
        assertTrue(env.db.chunks().forGeneration(id).isEmpty())
        assertTrue(env.audio.allRelativeFiles().isEmpty())
        assertNull(env.db.generations().forItem(itemId))
        assertTrue(env.db.items().get(itemId) != null)
    }

    /** R14: a antiga continua até o trecho 0 da nova; então ela e os arquivos somem e a posição volta a 0. */
    @Test fun replacementKeepsOldUntilFirstChunkOfNew() = test {
        val env = GenerationTestEnv()
        val old = env.makeGeneration(2)
        val q = queue(env, FakeSpeechProvider())
        q.enqueue(old).join()
        q.waitUntilIdle()
        val itemId = env.generation(old)!!.itemId!!
        val oldFiles = env.audio.allRelativeFiles()
        assertEquals(2, oldFiles.size)
        env.library.updatePlayback(itemId, 12.0)
        val item = env.db.items().get(itemId)!!
        val request = GenerationRequest(Provedor.ELEVENLABS, "eleven_multilingual_v2", "v1", "Bento", creditosEstimados = 10)
        val drafts = Chunker.chunk(item.texto, 50, null)
        val new = env.store.createReplacementGeneration(itemId, request, drafts)
        assertEquals(old, env.db.generations().forItem(itemId)?.id)
        assertTrue(env.store.isBeingReplaced(itemId))
        assertEquals(listOf(new), env.store.unfinishedGenerations(itemId))

        q.enqueue(new).join()
        q.waitUntilIdle()
        assertEquals(new, env.db.generations().forItem(itemId)?.id)
        assertEquals(0.0, env.db.items().get(itemId)!!.posicaoSegundos, 0.0)
        assertNull(env.generation(old))
        assertTrue(oldFiles.none { it in env.audio.allRelativeFiles() })
        assertNull(env.registry.itemFor(new))
        assertFalse(env.store.isBeingReplaced(itemId))
    }

    /** R11: na abertura, `pendente` também volta para a fila; `pausada` não. */
    @Test fun launchResumesPendingButNotPaused() = test {
        val env = GenerationTestEnv()
        val pending = env.makeGeneration(2, title = "Pendente")
        val paused = env.makeGeneration(2, title = "Pausado")
        env.store.pause(paused)
        val q = queue(env, FakeSpeechProvider())
        q.resumeOnLaunch().join()
        q.waitUntilIdle()
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(pending)?.status)
        assertEquals(StatusGeracao.PAUSADA, env.generation(paused)?.status)
    }

    /** Princípio 4: áudio que chega depois do pedido de parar fica pronto e não é gerado de novo. */
    @Test fun audioArrivingAfterCancellationIsKept() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(4)
        val provider = FakeSpeechProvider { order, _ -> if (order < 2) FakeSpeechProvider.Behavior.SlowAudio else FakeSpeechProvider.Behavior.Audio }
        val q = queue(env, provider)
        q.enqueue(id).join()
        delay(100)
        q.suspendForBackgroundExpiry().join()
        val ready = env.db.chunks().forGeneration(id).filter { it.status == StatusTrecho.PRONTO }.map { it.ordem }.sorted()
        assertEquals(listOf(0, 1), ready)
        assertEquals(StatusGeracao.GERANDO, env.generation(id)?.status)
        q.resumeOnLaunch().join()
        q.waitUntilIdle()
        assertEquals(StatusGeracao.CONCLUIDA, env.generation(id)?.status)
        assertEquals(1, provider.callsByOrder[0])
        assertEquals(1, provider.callsByOrder[1])
    }

    /** 12.2: dois trechos que falham na mesma rodada — nenhum fica `gerando` numa geração pausada. */
    @Test fun twoFailuresLeaveNoChunkGenerating() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(4)
        val q = queue(env, FakeSpeechProvider { order, _ ->
            if (order < 2) FakeSpeechProvider.Behavior.Fail(ProviderError.TextoRecusado) else FakeSpeechProvider.Behavior.Audio
        })
        q.enqueue(id).join()
        q.waitUntilIdle()
        assertEquals(StatusGeracao.PAUSADA, env.generation(id)?.status)
        assertFalse(env.db.chunks().forGeneration(id).any { it.status == StatusTrecho.GERANDO })
    }

    /** 12.1: pausar uma geração que falhou (E7) não existe — o status e o código ficam. */
    @Test fun pauseDoesNotTurnFailedIntoPaused() = test {
        val env = GenerationTestEnv()
        val id = env.makeGeneration(2)
        env.store.fail(id, "chave_recusada", "E7")
        queue(env, FakeSpeechProvider()).pause(id).join()
        assertEquals(StatusGeracao.FALHOU, env.generation(id)?.status)
        assertEquals("chave_recusada", env.generation(id)?.erroCodigo)
    }
}
