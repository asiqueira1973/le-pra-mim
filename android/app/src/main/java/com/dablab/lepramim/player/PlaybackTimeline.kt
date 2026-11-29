package com.dablab.lepramim.player

import com.dablab.lepramim.domain.Estimates
import java.io.File

/** Um trecho na linha do tempo do player (sem entidades do Room). */
data class TimelineChunk(
    val id: String,
    val order: Int,
    val text: String,
    /** Duração real, nula enquanto o trecho não está pronto. */
    val duration: Double?,
    /** Arquivo do trecho pronto. */
    val file: File?,
    /** Trecho pulado (E9): cinza na transcrição. */
    val skipped: Boolean = false,
) {
    /** Pronto para tocar. */
    val isReady: Boolean get() = duration != null && file != null

    /** Duração usada na linha do tempo: a real, ou a estimada pela R6. */
    val timelineDuration: Double get() = duration ?: Estimates.segundos(text.length)
}

/**
 * Linha do tempo global sobre os trechos (R21): cada trecho começa onde o anterior termina; o player só
 * avança em ordem (R7).
 */
data class PlaybackTimeline(
    val chunks: List<TimelineChunk>,
    /** A geração terminou (todos os trechos prontos). */
    val isComplete: Boolean,
    /** Caracteres do item, para a duração estimada total (R6). */
    val totalCharacters: Int,
) {
    /**
     * Duração da barra de progresso: a estimada pela R6 até a geração concluir; a real (soma dos trechos)
     * depois. Se o áudio passar da estimativa, a barra acompanha (seção 5, T10).
     */
    val displayDuration: Double
        get() = if (isComplete) chunks.sumOf { it.duration ?: 0.0 }
        else maxOf(Estimates.segundos(totalCharacters), endTime)

    /** Fim da linha do tempo (soma das durações reais ou estimadas). */
    val endTime: Double get() = chunks.sumOf { it.timelineDuration }

    /** Instante global em que o trecho de índice `index` começa. */
    fun start(ofChunkAt: Int): Double = chunks.take(ofChunkAt).sumOf { it.timelineDuration }

    /** Trecho e deslocamento dentro dele para um instante global. */
    fun locate(time: Double): Pair<Int, Double> {
        var remaining = maxOf(0.0, time)
        chunks.forEachIndexed { index, chunk ->
            if (remaining < chunk.timelineDuration || index == chunks.size - 1) {
                return index to minOf(remaining, chunk.timelineDuration)
            }
            remaining -= chunk.timelineDuration
        }
        return 0 to 0.0
    }

    /** Instante global depois de pular `delta` segundos (±15 s, R21), atravessando trechos, entre 0 e o fim. */
    fun skip(from: Double, by: Double): Double = minOf(maxOf(0.0, from + by), endTime)

    /** Fração da barra de progresso (0…1) para um instante global. */
    fun progress(at: Double): Double {
        val total = displayDuration
        return if (total > 0) minOf(1.0, maxOf(0.0, at / total)) else 0.0
    }

    companion object {
        val EMPTY = PlaybackTimeline(emptyList(), isComplete = false, totalCharacters = 0)
    }
}
