package com.dablab.lepramim.importing

import java.nio.charset.Charset

/**
 * Conversor RTF → texto simples (no lugar do `NSAttributedString` do iOS, seção 4): lê palavras
 * de controle e grupos, `\par` vira quebra de linha, `\'hh` usa a página de código do documento
 * (`\ansicpg`, padrão 1252), `\uN` vira o caractere Unicode (pulando `\ucN` substitutos) e os
 * grupos que não são texto (`fonttbl`, `colortbl`, `stylesheet`, `info`, `pict`, `\*`…) saem.
 */
object RtfText {
    /** Destinos cujo conteúdo não é texto do documento. */
    private val skippedDestinations = setOf(
        "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "themedata", "colorschememapping",
        "latentstyles", "datastore", "xmlnstbl", "listtable", "listoverridetable", "rsidtbl", "generator",
        "mmathPr", "header", "headerl", "headerr", "headerf", "footer", "footerl", "footerr", "footerf",
        "fldinst", "filetbl", "revtbl", "pgdsctbl", "bkmkstart", "bkmkend", "nonshppict", "expandedcolortbl",
    )

    /** Estado de um grupo `{…}`: se está pulando o conteúdo e quantos substitutos seguem um `\u`. */
    private data class GroupState(val skip: Boolean, val unicodeSkip: Int)

    /** Converte os bytes do RTF em texto, com `\n` em cada parágrafo. Não é RTF → E6. */
    fun toPlainText(data: ByteArray): String {
        val source = String(data, Charsets.ISO_8859_1) // RTF é ASCII de 7 bits; bytes altos viram \'hh
        if (!source.trimStart().startsWith("{\\rtf")) throw ImportException.FormatoNaoAceito
        return convert(source)
    }

    /** Faz a conversão de uma string RTF já lida. */
    fun convert(rtf: String): String {
        val out = StringBuilder()
        val pendingBytes = java.io.ByteArrayOutputStream()
        var charset: Charset = Charset.forName("windows-1252")
        val stack = ArrayDeque<GroupState>()
        var state = GroupState(skip = false, unicodeSkip = 1)
        var skipChars = 0 // substitutos ainda a pular depois de um \uN
        var i = 0

        fun flushBytes() {
            if (pendingBytes.size() > 0) {
                if (!state.skip) out.append(String(pendingBytes.toByteArray(), charset))
                pendingBytes.reset()
            }
        }

        fun emit(text: String) {
            flushBytes()
            if (!state.skip) out.append(text)
        }

        while (i < rtf.length) {
            val c = rtf[i]
            when (c) {
                '{' -> {
                    flushBytes(); stack.addLast(state); i++
                    // `{\*\destino …}`: destino opcional desconhecido, pula o grupo inteiro.
                    if (rtf.startsWith("\\*", i)) state = state.copy(skip = true)
                }
                '}' -> { flushBytes(); state = stack.removeLastOrNull() ?: state; skipChars = 0; i++ }
                '\\' -> {
                    i++
                    if (i >= rtf.length) break
                    val next = rtf[i]
                    when {
                        next == '\'' -> {
                            val hex = rtf.substring(i + 1, minOf(i + 3, rtf.length))
                            i += 1 + hex.length
                            if (skipChars > 0) { skipChars--; continue }
                            hex.toIntOrNull(16)?.let { if (!state.skip) pendingBytes.write(it) }
                        }
                        next.isLetter() -> {
                            val start = i
                            while (i < rtf.length && rtf[i].isLetter()) i++
                            val word = rtf.substring(start, i)
                            val paramStart = i
                            if (i < rtf.length && (rtf[i] == '-' || rtf[i].isDigit())) {
                                i++
                                while (i < rtf.length && rtf[i].isDigit()) i++
                            }
                            val param = rtf.substring(paramStart, i).toIntOrNull()
                            if (i < rtf.length && rtf[i] == ' ') i++ // espaço delimitador faz parte da palavra
                            when (word) {
                                "par", "sect", "page", "row" -> emit("\n")
                                "line" -> emit(" ")
                                "tab", "cell" -> emit("\t")
                                "emdash" -> emit("—")
                                "endash" -> emit("–")
                                "bullet" -> emit("•")
                                "lquote" -> emit("‘")
                                "rquote" -> emit("’")
                                "ldblquote" -> emit("“")
                                "rdblquote" -> emit("”")
                                "ansicpg" -> param?.let { cp ->
                                    runCatching { Charset.forName("windows-$cp") }.getOrNull()?.let { charset = it }
                                }
                                "uc" -> state = state.copy(unicodeSkip = param ?: 1)
                                "u" -> if (param != null) {
                                    val code = if (param < 0) param + 65536 else param
                                    emit(code.toChar().toString())
                                    skipChars = state.unicodeSkip
                                }
                                else -> if (word in skippedDestinations) {
                                    flushBytes(); state = state.copy(skip = true)
                                }
                            }
                        }
                        else -> {
                            i++
                            when (next) {
                                '\\', '{', '}' -> emit(next.toString())
                                '~' -> emit(" ")
                                '_' -> emit("-")
                                '\n', '\r' -> emit("\n") // `\` + quebra = \par
                                else -> Unit // `\-` (hífen opcional), `\*` já tratado, etc.
                            }
                        }
                    }
                }
                '\r', '\n' -> i++ // quebras do código-fonte não são texto
                else -> {
                    if (skipChars > 0) skipChars-- else emit(c.toString())
                    i++
                }
            }
        }
        flushBytes()
        // Pares substitutos UTF-16 vindos de dois \u seguidos já formam o caractere na StringBuilder.
        return out.toString()
    }
}
