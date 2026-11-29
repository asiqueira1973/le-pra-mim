package com.dablab.lepramim.importing

import com.dablab.lepramim.data.TipoDocumento
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Extração de RTF e HTML (conversores próprios, no lugar do `NSAttributedString` do iOS) e de MD
 * e TXT (leitura direta; MD sem marcação) — seção 4.
 */
object PlainExtractor {
    /**
     * Lê o arquivo conforme o tipo e devolve título e texto limpo (R3). HTML com `<title>` usa esse
     * título; os demais usam o nome do arquivo.
     * @throws ImportException.FormatoNaoAceito (E6) se não conseguir ler.
     */
    fun extract(data: ByteArray, fileName: String, type: TipoDocumento): Extracted {
        val fileTitle = ImportValidation.titleFromFileName(fileName)
        return when (type) {
            TipoDocumento.TXT -> Extracted(fileTitle, TextCleaner.cleanPlain(decode(data)))
            TipoDocumento.MD -> Extracted(fileTitle, TextCleaner.clean(markdownBlocks(decode(data))))
            TipoDocumento.RTF -> Extracted(fileTitle, TextCleaner.cleanPlain(doubleNewlines(RtfText.toPlainText(data))))
            TipoDocumento.HTML -> {
                val html = decode(data)
                val title = htmlTitle(html) ?: fileTitle
                Extracted(title, TextCleaner.cleanPlain(doubleNewlines(HtmlText.toPlainText(html))))
            }
            TipoDocumento.PDF, TipoDocumento.DOCX -> throw ImportException.FormatoNaoAceito
        }
    }

    /** Decodifica texto em UTF-8 (sem BOM); se não for UTF-8 válido, em Latin-1. */
    fun decode(data: ByteArray): String {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return try {
            decoder.decode(ByteBuffer.wrap(data)).toString().removePrefix("﻿")
        } catch (_: CharacterCodingException) {
            String(data, Charsets.ISO_8859_1)
        }
    }

    private val listMarker = Regex("^\\s*([-*+]|\\d+[.)])\\s+")
    private val markdownReplacements: List<Pair<Regex, String>> = listOf(
        Regex("!\\[[^\\]]*\\]\\([^)]*\\)") to "",            // imagens
        Regex("\\[([^\\]]+)\\]\\([^)]*\\)") to "$1",         // links → texto
        Regex("(?m)^\\s{0,3}#{1,6}\\s*") to "",              // títulos
        Regex("(?m)^\\s*>\\s?") to "",                       // citação
        Regex("(?m)^\\s*([-*+]|\\d+[.)])\\s+") to "",        // marcadores de lista
        Regex("(\\*\\*|__|\\*|_|`|~~)") to "",               // ênfase e código
    )

    /**
     * Converte Markdown em blocos sem marcação: `#` vira título; ênfase, imagens e marcadores de
     * citação somem; link fica só com o texto; cada item de lista vira parágrafo próprio; bloco de
     * código cercado (```) sai (R3, T3).
     */
    fun markdownBlocks(markdown: String): List<TextBlock> {
        val lines = mutableListOf<String>()
        var insideFence = false
        for (raw in markdown.replace("\r\n", "\n").split("\n")) {
            if (TextCleaner.trimSpaces(raw).startsWith("```")) {
                insideFence = !insideFence
                lines += ""
                continue
            }
            if (insideFence) continue
            // Item de lista começa parágrafo novo, para a voz não emendar os itens.
            if (listMarker.containsMatchIn(raw)) lines += ""
            lines += raw
        }
        return TextCleaner.paragraphs(lines.joinToString("\n")).map { paragraph ->
            val isHeading = TextCleaner.trimSpaces(paragraph).startsWith("#")
            TextBlock(stripMarkdown(paragraph), isHeading)
        }
    }

    /** Remove a sintaxe Markdown de um parágrafo. */
    private fun stripMarkdown(text: String): String =
        markdownReplacements.fold(text) { acc, (pattern, template) -> pattern.replace(acc, template) }

    /**
     * Como o iOS, que troca cada quebra do texto convertido por linha em branco: no RTF/HTML
     * convertido, cada quebra é um parágrafo.
     */
    private fun doubleNewlines(text: String) = text.replace("\n", "\n\n")

    private val titleRegex = Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE)

    /** Conteúdo de `<title>` de um HTML, se houver. */
    fun htmlTitle(html: String): String? =
        titleRegex.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
}

/**
 * Conversor HTML → texto simples para arquivos `.html` (no lugar do importador HTML do
 * `NSAttributedString`): tira `head`, `script`, `style` e comentários, junta espaços como o
 * navegador, põe uma quebra em cada bloco (`p`, `div`, `li`, `h1`…, `br`) e decodifica entidades.
 */
object HtmlText {
    private val removedBlocks = Regex(
        "(?is)<!--.*?-->|<(head|script|style|noscript|template|svg)\\b[^>]*>.*?</\\1\\s*>",
    )
    private val whitespace = Regex("[ \\t\\r\\n\\f]+")
    private val blockTag = Regex(
        "(?i)</?(p|div|br|li|ul|ol|h[1-6]|tr|table|blockquote|pre|section|article|header|footer|" +
            "aside|nav|main|figure|figcaption|dl|dt|dd|hr|address|form|fieldset)\\b[^>]*>",
    )
    private val anyTag = Regex("(?s)<[^>]*>")
    private val spacesAroundNewline = Regex(" *\n *")
    private val entity = Regex("&(#[0-9]+|#[xX][0-9a-fA-F]+|[A-Za-z][A-Za-z0-9]*);")

    /** Devolve o texto visível do HTML, com uma quebra de linha por bloco. */
    fun toPlainText(html: String): String {
        var text = removedBlocks.replace(html, " ")
        text = whitespace.replace(text, " ")
        text = blockTag.replace(text, "\n")
        text = anyTag.replace(text, "")
        text = decodeEntities(text)
        return spacesAroundNewline.replace(text, "\n").trim()
    }

    /** Decodifica entidades numéricas e as nomeadas mais comuns (Latin-1 e tipográficas). */
    fun decodeEntities(text: String): String = entity.replace(text) { m ->
        val body = m.groupValues[1]
        val codePoint = when {
            body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)
            body.startsWith("#") -> body.substring(1).toIntOrNull()
            else -> named[body]
        }
        if (codePoint == null || !Character.isValidCodePoint(codePoint)) m.value
        else if (codePoint == 0xA0) " " else String(Character.toChars(codePoint))
    }

    private val latin1Names = (
        "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 " +
            "sup3 acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc " +
            "Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve " +
            "Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute " +
            "acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde " +
            "ograve oacute ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
        ).split(" ")

    private val named: Map<String, Int> = buildMap {
        latin1Names.forEachIndexed { i, name -> put(name, 160 + i) }
        putAll(
            mapOf(
                "amp" to 38, "lt" to 60, "gt" to 62, "quot" to 34, "apos" to 39, "ndash" to 0x2013,
                "mdash" to 0x2014, "hellip" to 0x2026, "lsquo" to 0x2018, "rsquo" to 0x2019, "sbquo" to 0x201A,
                "ldquo" to 0x201C, "rdquo" to 0x201D, "bdquo" to 0x201E, "bull" to 0x2022, "euro" to 0x20AC,
                "trade" to 0x2122, "OElig" to 0x152, "oelig" to 0x153, "thinsp" to 0x2009, "ensp" to 0x2002,
                "emsp" to 0x2003, "zwj" to 0x200D, "zwnj" to 0x200C, "lrm" to 0x200E, "rlm" to 0x200F,
            ),
        )
    }
}
