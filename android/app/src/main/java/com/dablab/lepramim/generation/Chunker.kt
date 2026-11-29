package com.dablab.lepramim.generation

import com.dablab.lepramim.data.Provedor
import java.text.BreakIterator
import java.util.Locale

/** Limite de caracteres por trecho (R5). */
val Provedor.chunkLimit: Int
    get() = when (this) {
        Provedor.VOZ_APARELHO -> 2_000
        Provedor.OPENAI -> 1_500
        Provedor.GEMINI -> 1_500
        Provedor.ELEVENLABS -> 2_500
    }

/**
 * Fatiamento do texto em trechos (R5). Mesmo algoritmo do `Chunker.swift`; os offsets são
 * índices de `String` do Kotlin (UTF-16, `fim` exclusivo), e cada trecho é exatamente
 * `text.substring(inicio, fim)`, sem espaços nas pontas.
 */
object Chunker {
    /** Um trecho ainda não gravado: texto e faixa no texto do item. */
    data class Draft(val texto: String, val inicio: Int, val fim: Int)

    /**
     * Divide o texto em trechos de até [limit] caracteres (R5):
     * 1. junta parágrafos inteiros até o limite;
     * 2. parágrafo maior que o limite é dividido em frases (`BreakIterator` do idioma; nulo = pt-BR, R22);
     * 3. frase maior que o limite é cortada logo depois do último `,`/`;`/`:` antes do limite e,
     *    na falta deles, no último espaço.
     * Nenhum trecho corta palavra (nem par substituto de emoji).
     */
    fun chunk(text: String, limit: Int, language: String? = null): List<Draft> {
        val locale = Locale.forLanguageTag(language ?: "pt-BR")
        val drafts = mutableListOf<Draft>()
        var curStart = 0
        var curEnd = 0
        var hasCurrent = false

        fun flush() {
            if (hasCurrent) draft(text, curStart, curEnd)?.let(drafts::add)
            hasCurrent = false
        }

        fun append(start: Int, end: Int) {
            if (hasCurrent && end - curStart <= limit) {
                curEnd = end
            } else {
                flush()
                curStart = start
                curEnd = end
                hasCurrent = true
            }
        }

        for ((pStart, pEnd) in paragraphRanges(text)) {
            if (pEnd - pStart <= limit) {
                append(pStart, pEnd)
                continue
            }
            for ((sStart, sEnd) in sentenceRanges(text, pStart, pEnd, locale)) {
                if (sEnd - sStart <= limit) {
                    append(sStart, sEnd)
                } else {
                    for ((a, b) in splitLongSentence(text, sStart, sEnd, limit)) append(a, b)
                }
            }
        }
        flush()
        return drafts
    }

    /** Faixas dos parágrafos (separados por linha em branco), sem espaços nas pontas. */
    private fun paragraphRanges(text: String): List<Pair<Int, Int>> {
        val ranges = mutableListOf<Pair<Int, Int>>()
        var start = 0
        var index = 0
        while (index < text.length) {
            if (text[index] == '\n' && index + 1 < text.length && isNewline(text[index + 1])) {
                trimmed(text, start, index)?.let(ranges::add)
                while (index < text.length && text[index].isWhitespace()) index++
                start = index
                continue
            }
            index++
        }
        trimmed(text, start, text.length)?.let(ranges::add)
        return ranges
    }

    /** Faixas das frases de um parágrafo, pelo `BreakIterator` de frases (R5). */
    private fun sentenceRanges(text: String, start: Int, end: Int, locale: Locale): List<Pair<Int, Int>> {
        val paragraph = text.substring(start, end)
        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(paragraph)
        val ranges = mutableListOf<Pair<Int, Int>>()
        var lower = iterator.first()
        var upper = iterator.next()
        while (upper != BreakIterator.DONE) {
            trimmed(text, start + lower, start + upper)?.let(ranges::add)
            lower = upper
            upper = iterator.next()
        }
        return ranges.ifEmpty { listOf(start to end) }
    }

    /**
     * Divide uma frase maior que o limite: corta logo depois do último `,`, `;` ou `:` antes do
     * limite; sem eles, no último espaço; sem espaço (palavra única gigante), no próprio limite
     * (recuando um se cair no meio de um par substituto).
     */
    private fun splitLongSentence(text: String, sStart: Int, sEnd: Int, limit: Int): List<Pair<Int, Int>> {
        val pieces = mutableListOf<Pair<Int, Int>>()
        var start = sStart
        while (sEnd - start > limit) {
            val windowEnd = start + limit
            var cut = -1
            for (i in windowEnd - 1 downTo start + 1) if (text[i] == ',' || text[i] == ';' || text[i] == ':') { cut = i + 1; break }
            if (cut < 0) for (i in windowEnd - 1 downTo start + 1) if (text[i].isWhitespace()) { cut = i; break }
            if (cut < 0) {
                cut = windowEnd
                if (cut - 1 > start && Character.isHighSurrogate(text[cut - 1]) && Character.isLowSurrogate(text[cut])) cut--
            }
            trimmed(text, start, cut)?.let(pieces::add)
            start = cut
            while (start < sEnd && text[start].isWhitespace()) start++
        }
        trimmed(text, start, sEnd)?.let(pieces::add)
        return pieces
    }

    /** Faixa sem espaços nas pontas; nula se só houver espaço. */
    private fun trimmed(text: String, from: Int, to: Int): Pair<Int, Int>? {
        var lower = from
        var upper = to
        while (lower < upper && text[lower].isWhitespace()) lower++
        while (upper > lower && text[upper - 1].isWhitespace()) upper--
        return if (lower < upper) lower to upper else null
    }

    /** Quebra de linha como no `Character.isNewline` do Swift. */
    private fun isNewline(c: Char): Boolean =
        c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C' || c == '\u0085' || c == ' ' || c == ' '

    /** Monta o rascunho de trecho a partir da faixa. */
    private fun draft(text: String, from: Int, to: Int): Draft? {
        val (a, b) = trimmed(text, from, to) ?: return null
        return Draft(text.substring(a, b), a, b)
    }
}
