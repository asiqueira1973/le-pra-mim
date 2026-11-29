package com.dablab.lepramim.importing

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream

/** Extração de texto de PDF com pdfbox-android, página a página (seção 4; no iOS, PDFKit). */
object PDFExtractor {
    @Volatile private var resourcesReady = false

    /** Inicializa os recursos do pdfbox-android uma vez (fontes, glifos). */
    private fun ensureResources(context: Context?) {
        if (resourcesReady || context == null) return
        synchronized(this) {
            if (!resourcesReady) {
                PDFBoxResourceLoader.init(context.applicationContext)
                resourcesReady = true
            }
        }
    }

    /**
     * Lê o texto página a página, remove cabeçalho/rodapé repetido e limpa (R3). Bloqueante: chamar
     * em `Dispatchers.IO`.
     * @return título (metadado do PDF ou nome do arquivo) e texto limpo.
     * @throws ImportException.PdfSemTexto (E4) se nenhuma página tiver texto;
     *   [ImportException.FormatoNaoAceito] (E6) se o arquivo não abrir como PDF.
     */
    fun extract(context: Context?, data: ByteArray, fileName: String): Extracted {
        ensureResources(context)
        val document = try {
            PDDocument.load(ByteArrayInputStream(data))
        } catch (_: Exception) {
            throw ImportException.FormatoNaoAceito
        }
        document.use { doc ->
            val pages = try {
                val stripper = PDFTextStripper().apply {
                    lineSeparator = "\n"
                    paragraphEnd = "\n" // parágrafo detectado pelo pdfbox ganha linha em branco
                }
                (1..doc.numberOfPages).map { index ->
                    stripper.startPage = index
                    stripper.endPage = index
                    stripper.getText(doc) ?: ""
                }
            } catch (_: Exception) {
                throw ImportException.FormatoNaoAceito
            }
            if (!TextCleaner.hasLetterOrDigit(pages.joinToString(""))) throw ImportException.PdfSemTexto
            val text = cleanPages(pages)
            val metadataTitle = runCatching { doc.documentInformation?.title?.trim() }.getOrNull()
            val title = metadataTitle?.takeIf { it.isNotEmpty() } ?: ImportValidation.titleFromFileName(fileName)
            return Extracted(title, text)
        }
    }

    /**
     * Texto limpo de uma lista de páginas (R3): tira cabeçalho/rodapé repetido, junta palavra
     * hifenizada na quebra de linha e o parágrafo partido pela quebra de página.
     */
    fun cleanPages(pages: List<String>): String {
        val cleanedPages = TextCleaner.removeRepeatedPageLines(pages)
        val blocks = mergeAcrossPages(cleanedPages.map { TextCleaner.paragraphs(joinHyphenatedLines(it)) })
            .map { TextBlock(it) }
        return TextCleaner.clean(blocks)
    }

    private val terminators = setOf('.', '!', '?', '…', ':', '"', '”', '»')

    /**
     * Junta o parágrafo que termina uma página sem pontuação final com o primeiro da página
     * seguinte: é o mesmo parágrafo partido pela quebra de página.
     */
    fun mergeAcrossPages(pages: List<List<String>>): List<String> {
        val result = mutableListOf<String>()
        var carry: String? = null
        for (paragraphs in pages) {
            val current = paragraphs.toMutableList()
            val pending = carry
            if (pending != null && current.isNotEmpty()) {
                current[0] = pending + " " + current[0]
                carry = null
            } else if (pending != null) {
                current.add(pending)
                carry = null
            }
            val end = current.lastOrNull()?.trim()?.lastOrNull()
            if (end != null && end !in terminators) carry = current.removeAt(current.lastIndex)
            result.addAll(current)
        }
        carry?.let { result.add(it) }
        return result
    }

    private val hyphenatedBreak = Regex("(\\p{L})-\\n(\\p{Ll})")

    /** Junta palavras partidas por hífen no fim da linha ("pala-\nvra" → "palavra"). */
    internal fun joinHyphenatedLines(text: String): String = hyphenatedBreak.replace(text, "$1$2")
}
