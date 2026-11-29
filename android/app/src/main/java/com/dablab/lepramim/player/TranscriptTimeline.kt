package com.dablab.lepramim.player

import java.text.BreakIterator
import java.util.Locale

/** Uma frase da transcrição com o tempo dela na linha do tempo global. */
data class TranscriptSentence(
    val id: Int,
    val chunkOrder: Int,
    val text: String,
    val start: Double,
    val end: Double,
    /** Frase de trecho pulado (E9): cinza. */
    val skipped: Boolean,
)

/**
 * Sincronia da transcrição (R20): dentro de cada trecho, o tempo de cada frase é proporcional ao número de
 * caracteres dela sobre o total do trecho, aplicado à duração real do trecho (estimada, enquanto não está
 * pronto). Destaque por frase; não é exato por palavra.
 */
class TranscriptTimeline(timeline: PlaybackTimeline, language: String? = null) {
    val sentences: List<TranscriptSentence>

    init {
        val result = mutableListOf<TranscriptSentence>()
        timeline.chunks.forEachIndexed { index, chunk ->
            val pieces = sentences(chunk.text, language)
            val total = maxOf(1, pieces.sumOf { it.length })
            var cursor = timeline.start(index)
            for (piece in pieces) {
                val length = chunk.timelineDuration * piece.length / total
                result += TranscriptSentence(result.size, chunk.order, piece, cursor, cursor + length, chunk.skipped)
                cursor += length
            }
        }
        sentences = result
    }

    /** Índice da frase tocando no instante global, ou nulo antes do início. */
    fun index(at: Double): Int? {
        if (sentences.isEmpty()) return null
        val found = sentences.indexOfFirst { at >= it.start && at < it.end }
        if (found >= 0) return found
        return if (at >= sentences.last().end) sentences.size - 1 else null
    }

    companion object {
        /**
         * Frases do trecho (BreakIterator de frases, o equivalente do `NLTokenizer(.sentence)`), sem espaços
         * nas pontas; texto sem frase detectada vira uma frase só.
         */
        fun sentences(text: String, language: String? = null): List<String> {
            val locale = language?.let { Locale.forLanguageTag(it) } ?: Locale.forLanguageTag("pt-BR")
            val it = BreakIterator.getSentenceInstance(locale)
            it.setText(text)
            val pieces = mutableListOf<String>()
            var start = it.first()
            var end = it.next()
            while (end != BreakIterator.DONE) {
                val piece = text.substring(start, end).trim()
                if (piece.isNotEmpty()) pieces += piece
                start = end
                end = it.next()
            }
            val trimmed = text.trim()
            return if (pieces.isEmpty() && trimmed.isNotEmpty()) listOf(trimmed) else pieces
        }
    }
}
