package com.dablab.lepramim.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Testes da linha do tempo (R6, R21) e da transcrição (R20). */
class PlaybackTimelineTest {
    /** Trecho de teste; `duration` nula = ainda não pronto. */
    private fun chunk(order: Int, text: String, duration: Double?, skipped: Boolean = false) = TimelineChunk(
        id = "c$order", order = order, text = text, duration = duration,
        file = if (duration == null) null else File("/tmp/$order.m4a"), skipped = skipped,
    )

    /** Critério 8.8: a barra usa a duração estimada (R6) até concluir e a real depois. */
    @Test fun displayDurationEstimatedUntilComplete() {
        val text = "a".repeat(900)
        val partial = PlaybackTimeline(listOf(chunk(0, text, 50.0), chunk(1, text, null)), false, 1_800)
        assertEquals(120.0, partial.displayDuration, 0.001)
        val done = PlaybackTimeline(listOf(chunk(0, text, 50.0), chunk(1, text, 55.0)), true, 1_800)
        assertEquals(105.0, done.displayDuration, 0.001)
    }

    /** T10: se o áudio passar da estimativa, a barra acompanha. */
    @Test fun displayDurationGrowsPastEstimate() {
        val text = "a".repeat(900)
        val partial = PlaybackTimeline(listOf(chunk(0, text, 100.0), chunk(1, text, null)), false, 1_800)
        assertEquals(160.0, partial.displayDuration, 0.001)
    }

    /** R21: ±15 s atravessa limites de trecho e fica entre 0 e o fim. */
    @Test fun skipCrossesChunks() {
        val t = PlaybackTimeline(listOf(chunk(0, "a", 10.0), chunk(1, "b", 10.0), chunk(2, "c", 10.0)), true, 3)
        val forward = t.skip(8.0, 15.0)
        assertEquals(23.0, forward, 0.0)
        assertEquals(2, t.locate(forward).first)
        assertEquals(3.0, t.locate(forward).second, 0.001)
        assertEquals(0.0, t.skip(12.0, -15.0), 0.0)
        assertEquals(30.0, t.skip(25.0, 15.0), 0.0)
        assertEquals(20.0, t.start(2), 0.0)
        assertEquals(0.5, t.progress(15.0), 0.001)
    }

    /** R20: tempo de cada frase proporcional aos caracteres dentro do trecho; a frase atual muda com o tempo. */
    @Test fun transcriptSentenceTimingIsProportional() {
        val first = "Uma frase curta."
        val second = "Outra frase que é bem mais comprida que a primeira."
        val t = PlaybackTimeline(listOf(chunk(0, "$first $second", 20.0), chunk(1, "Fim do texto.", 5.0)), true, 80)
        val transcript = TranscriptTimeline(t)
        assertEquals(listOf(first, second, "Fim do texto."), transcript.sentences.map { it.text })
        val total = (first.length + second.length).toDouble()
        assertEquals(20 * first.length / total, transcript.sentences[0].end, 0.001)
        assertEquals(20.0, transcript.sentences[1].end, 0.001)
        assertEquals(20.0, transcript.sentences[2].start, 0.001)
        assertEquals(0, transcript.index(1.0))
        assertEquals(1, transcript.index(19.0))
        assertEquals(2, transcript.index(21.0))
        assertEquals(2, transcript.index(99.0))
        assertNull(TranscriptTimeline(PlaybackTimeline.EMPTY).index(1.0))
    }

    /** E9: frases de trecho pulado ficam marcadas (cinza). */
    @Test fun skippedChunkSentencesAreMarked() {
        val t = PlaybackTimeline(listOf(chunk(0, "Normal.", 3.0), chunk(1, "Recusado.", 0.5, skipped = true)), true, 16)
        assertEquals(listOf(false, true), TranscriptTimeline(t).sentences.map { it.skipped })
    }

    /** Texto sem pontuação vira uma frase só. */
    @Test fun textWithoutSentenceIsOnePiece() {
        assertEquals(listOf("sem ponto final"), TranscriptTimeline.sentences("  sem ponto final  "))
        assertEquals(emptyList<String>(), TranscriptTimeline.sentences("   "))
    }
}
