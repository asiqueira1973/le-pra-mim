package com.dablab.lepramim.importing

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/**
 * Extração de .docx: `java.util.zip` abre o pacote e um leitor SAX lê `word/document.xml`
 * (seção 4; no iOS, ZIPFoundation + `XMLParser`).
 */
object DocxExtractor {
    /**
     * Lê os parágrafos na ordem do documento; estilos de título (`Heading`, `Title`, `Título`)
     * viram bloco de título; itens de lista viram parágrafos.
     * @return título (`docProps/core.xml` ou nome do arquivo) e texto limpo (R3).
     * @throws ImportException.FormatoNaoAceito (E6) se não for um .docx válido.
     */
    fun extract(data: ByteArray, fileName: String): Extracted {
        val entries = try {
            readEntries(data, setOf("word/document.xml", "docProps/core.xml"))
        } catch (_: Exception) {
            throw ImportException.FormatoNaoAceito
        }
        val documentXML = entries["word/document.xml"] ?: throw ImportException.FormatoNaoAceito
        val blocks = try {
            DocumentHandler().also { parse(documentXML, it) }.blocks
        } catch (_: Exception) {
            throw ImportException.FormatoNaoAceito
        }
        val text = TextCleaner.clean(blocks)
        val coreTitle = entries["docProps/core.xml"]?.let { xml ->
            runCatching { CoreTitleHandler().also { parse(xml, it) }.title.trim() }.getOrNull()
        }
        val title = coreTitle?.takeIf { it.isNotEmpty() } ?: ImportValidation.titleFromFileName(fileName)
        return Extracted(title, text)
    }

    /** Lê do zip só os arquivos pedidos. */
    private fun readEntries(data: ByteArray, wanted: Set<String>): Map<String, ByteArray> {
        val found = HashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name in wanted) found[entry.name] = zip.readBytes()
            }
        }
        return found
    }

    /** Roda o leitor SAX sem namespaces (os nomes chegam como `w:p`) e sem entidades externas. */
    private fun parse(xml: ByteArray, handler: DefaultHandler) {
        val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = false; isValidating = false }
        for (feature in listOf(
            "http://xml.org/sax/features/external-general-entities",
            "http://xml.org/sax/features/external-parameter-entities",
        )) runCatching { factory.setFeature(feature, false) }
        factory.newSAXParser().parse(ByteArrayInputStream(xml), handler)
    }

    /** Nome do elemento com prefixo (`w:p`), venha ele no `qName` ou no `localName`. */
    private fun elementName(localName: String?, qName: String?) =
        if (!qName.isNullOrEmpty()) qName else localName.orEmpty()

    /** Lê `word/document.xml` e devolve um bloco por parágrafo (`w:p`). */
    private class DocumentHandler : DefaultHandler() {
        val blocks = mutableListOf<TextBlock>()
        private val current = StringBuilder()
        private var currentIsHeading = false
        private var insideText = false

        /** Abre parágrafo, texto, tab/quebra ou estilo de parágrafo. */
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            when (elementName(localName, qName)) {
                "w:p" -> { current.clear(); currentIsHeading = false }
                "w:t" -> insideText = true
                "w:tab", "w:br", "w:cr" -> current.append(' ')
                "w:pStyle" -> {
                    val style = (attributes.getValue("w:val") ?: "").lowercase()
                    currentIsHeading = style.startsWith("heading") || style.startsWith("title") ||
                        style.startsWith("ttulo") || style.startsWith("título")
                }
            }
        }

        /** Acumula o texto de `w:t`. */
        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (insideText) current.appendRange(ch, start, start + length)
        }

        /** Fecha texto ou parágrafo; parágrafo vazio é descartado. */
        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = elementName(localName, qName)
            if (name == "w:t") insideText = false
            if (name == "w:p" && TextCleaner.trimSpaces(current.toString()).isNotEmpty()) {
                blocks += TextBlock(current.toString(), currentIsHeading)
            }
        }
    }

    /** Lê o `dc:title` de `docProps/core.xml`. */
    private class CoreTitleHandler : DefaultHandler() {
        private val buffer = StringBuilder()
        private var inside = false
        val title: String get() = buffer.toString()

        /** Entra em `dc:title`. */
        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            if (elementName(localName, qName) == "dc:title") inside = true
        }

        /** Acumula o texto do título. */
        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (inside) buffer.appendRange(ch, start, start + length)
        }

        /** Sai de `dc:title`. */
        override fun endElement(uri: String?, localName: String?, qName: String?) {
            if (elementName(localName, qName) == "dc:title") inside = false
        }
    }
}
