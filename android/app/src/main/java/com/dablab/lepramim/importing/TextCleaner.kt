package com.dablab.lepramim.importing

/** Um bloco de texto extraído (parágrafo ou título), antes da limpeza (R3). */
data class TextBlock(val text: String, val isHeading: Boolean = false)

/** Origem do texto corrido passado a [TextCleaner.clean] (decide como dividir em blocos). */
enum class TextKind { PLAIN, MARKDOWN, PDF, HTML }

/** Limpeza do texto antes da voz (regra R3). */
object TextCleaner {
    /** Flag de classes Unicode: só na JVM (o ICU do Android já é Unicode e recusa "(?U)"). */
    private val U = if (System.getProperty("java.vm.vendor").orEmpty().contains("Android", true) ||
        System.getProperty("java.vendor").orEmpty().contains("Android", true)) "" else "(?U)"
    private val urlPattern = Regex("(?i)(https?://|www\\.)\\S+")

    // `[1]` em qualquer lugar; sobrescrito só depois de letra ou pontuação e nunca depois de
    // unidade de medida (m², km²) nem de número (10³). No Android (ICU) as classes já são Unicode e o
    // ICU recusa a flag (?U); na JVM dos testes ela é necessária.
    private val footnotePattern = Regex(
        U + "\\[\\d{1,3}\\]|(?<=[\\p{L}.,;:!?\"”)\\]])(?<!\\b(?:m|cm|mm|km|dm))[¹²³⁰⁴⁵⁶⁷⁸⁹]+",
    )
    private val whitespaceRun = Regex(U + "\\s+")
    private val spaceBeforePunctuation = Regex(" ([.,;:!?])")
    private val newlines = Regex("\r\n|[\n\r\u000B\u000C\u0085  ]")
    private val sentenceEnd = setOf('.', '!', '?', ':', ';', '…')

    /**
     * Limpa uma lista de blocos e junta em texto único, um parágrafo por bloco separado por linha
     * em branco (R3): remove URLs soltas e marcas de nota (`[1]`, `¹`), descarta linhas só com
     * símbolos, normaliza espaços e quebras, e termina títulos em ponto para virarem parágrafo próprio.
     * @return o texto limpo que vai para `ItemBiblioteca.texto`.
     */
    fun clean(blocks: List<TextBlock>): String = blocks.mapNotNull { block ->
        val lines = block.text.split(newlines).map(::removeNoise).filter(::hasLetterOrDigit)
        var paragraph = normalizeSpaces(lines.joinToString(" "))
        if (paragraph.isEmpty()) return@mapNotNull null
        if (block.isHeading && paragraph.last() !in sentenceEnd) paragraph += "."
        paragraph
    }.joinToString("\n\n")

    /**
     * Limpa texto corrido (TXT, RTF, HTML convertido): cada sequência de linha em branco separa
     * parágrafos; quebras simples viram espaço (R3).
     */
    fun cleanPlain(plainText: String): String = clean(paragraphs(plainText).map { TextBlock(it) })

    /**
     * Ponto único do contrato: limpa `text` conforme o tipo (R3). `MARKDOWN` tira a marcação;
     * `PDF` usa `pages` (se vier) para tirar cabeçalho/rodapé repetido e juntar parágrafos
     * partidos; `PLAIN` e `HTML` (já convertido em texto) usam [cleanPlain].
     */
    fun clean(text: String, kind: TextKind = TextKind.PLAIN, pages: List<String>? = null): String = when (kind) {
        TextKind.PLAIN, TextKind.HTML -> cleanPlain(text)
        TextKind.MARKDOWN -> clean(PlainExtractor.markdownBlocks(text))
        TextKind.PDF -> PDFExtractor.cleanPages(pages ?: listOf(text))
    }

    /** Divide texto corrido em parágrafos pelas linhas em branco. */
    fun paragraphs(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = mutableListOf<String>()
        for (line in text.replace("\r\n", "\n").split("\n")) {
            if (isBlankLine(line)) {
                if (current.isNotEmpty()) { result += current.joinToString("\n"); current.clear() }
            } else {
                current += line
            }
        }
        if (current.isNotEmpty()) result += current.joinToString("\n")
        return result
    }

    /**
     * Remove de páginas de PDF as linhas de cabeçalho ou rodapé repetidas: uma linha idêntica entre
     * as duas primeiras ou duas últimas de cada página que aparece em pelo menos 50% das páginas
     * (R3). Com menos de 2 páginas não há repetição a detectar.
     * @return as páginas sem essas linhas.
     */
    fun removeRepeatedPageLines(pages: List<String>): List<String> {
        if (pages.size < 2) return pages
        val pageLines = pages.map { it.split(newlines) }
        val counts = HashMap<String, Int>()
        for (lines in pageLines) {
            val nonEmpty = lines.map(::trimSpaces).filter { it.isNotEmpty() }
            val edges = (nonEmpty.take(2) + nonEmpty.takeLast(2)).toSet()
            for (line in edges) counts[line] = (counts[line] ?: 0) + 1
        }
        val threshold = pages.size * 0.5
        val repeated = counts.filter { it.value >= threshold }.keys
        if (repeated.isEmpty()) return pages
        return pageLines.map { lines -> lines.filter { trimSpaces(it) !in repeated }.joinToString("\n") }
    }

    /** Tira URLs soltas e marcas de nota de uma linha. */
    private fun removeNoise(line: String): String =
        footnotePattern.replace(urlPattern.replace(line, ""), "")

    /** Linha que tem ao menos uma letra, marca ou número (linhas só com símbolos saem). */
    internal fun hasLetterOrDigit(line: String): Boolean {
        var i = 0
        while (i < line.length) {
            val cp = line.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) return true
            when (Character.getType(cp).toByte()) {
                Character.OTHER_NUMBER, Character.LETTER_NUMBER, Character.NON_SPACING_MARK,
                Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    /**
     * Junta espaços, tabs e quebras repetidos num só espaço e apara as pontas. Também tira o espaço
     * que sobra antes de pontuação ao remover uma nota.
     */
    private fun normalizeSpaces(text: String): String =
        spaceBeforePunctuation.replace(whitespaceRun.replace(text, " ").trim(), "$1")

    /** Linha vazia ou só com espaços/tabs (o `.whitespaces` do iOS, sem quebras). */
    private fun isBlankLine(line: String) = trimSpaces(line).isEmpty()

    /** Apara espaços e tabs (inclusive espaços Unicode como o NBSP) das pontas. */
    internal fun trimSpaces(s: String): String = s.trim { it == '\t' || Character.isSpaceChar(it) }
}
