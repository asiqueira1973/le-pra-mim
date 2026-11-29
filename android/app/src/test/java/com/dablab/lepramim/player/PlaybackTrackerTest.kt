package com.dablab.lepramim.player

import com.dablab.lepramim.data.EstadoLeitura
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Testes do acompanhamento da escuta (R13, salvamento a cada 5 s, tempo de relógio). */
class PlaybackTrackerTest {
    /** R13: `em_andamento` só depois de 10 s tocados; `concluido` a 95%; posição salva a cada 5 s. */
    @Test fun trackerRules() {
        val tracker = PlaybackTracker(EstadoLeitura.NAO_OUVIDO)
        var saves = 0
        val states = mutableListOf<EstadoLeitura>()
        for (second in 1..12) {
            val u = tracker.advance(1.0, second.toDouble(), 100.0)
            if (u.savePosition) saves++
            u.state?.let { states += it }
        }
        assertEquals(listOf(EstadoLeitura.EM_ANDAMENTO), states)
        assertEquals(2, saves)
        assertEquals(EstadoLeitura.CONCLUIDO, tracker.advance(1.0, 95.0, 100.0).state)
        // Voltar ao início não desmarca.
        assertNull(tracker.advance(1.0, 0.0, 100.0).state)
        assertEquals(EstadoLeitura.CONCLUIDO, tracker.state)
        assertNull(tracker.reachedEnd())
    }

    /** R13: chegar ao fim conclui. */
    @Test fun reachingEndCompletes() {
        assertEquals(EstadoLeitura.CONCLUIDO, PlaybackTracker(EstadoLeitura.EM_ANDAMENTO).reachedEnd())
    }

    /** R13: enquanto a geração não terminou, 95% da duração estimada não conclui. */
    @Test fun doesNotCompleteWhileGenerating() {
        val tracker = PlaybackTracker(EstadoLeitura.EM_ANDAMENTO)
        assertNull(tracker.advance(1.0, 99.0, 100.0, isComplete = false).state)
        assertEquals(EstadoLeitura.CONCLUIDO, tracker.advance(1.0, 99.0, 100.0, isComplete = true).state)
    }

    /** Tempo ouvido conta o tique tocado; delta zero não conta. */
    @Test fun listenedIsTheDelta() {
        val tracker = PlaybackTracker(EstadoLeitura.NAO_OUVIDO)
        assertEquals(0.5, tracker.advance(0.5, 1.0, 100.0).listened, 0.0)
        assertEquals(TrackerUpdate(), tracker.advance(0.0, 1.0, 100.0))
    }

    /** Tempo de relógio, com teto de 1 s por tique; recomeça ao pausar. */
    @Test fun listeningClockUsesWallTime() {
        val clock = ListeningClock()
        val start = 1_000_000L
        assertEquals(0.0, clock.delta(start), 0.0)
        assertEquals(0.5, clock.delta(start + 500), 0.001)
        assertEquals(0.001, clock.delta(start + 501), 0.0001)
        assertEquals(ListeningClock.MAX_DELTA, clock.delta(start + 60_000), 0.001)
        clock.reset()
        assertEquals(0.0, clock.delta(start + 61_000), 0.0)
    }
}
