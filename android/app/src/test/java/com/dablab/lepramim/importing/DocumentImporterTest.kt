package com.dablab.lepramim.importing

import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.data.TipoDocumento
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Testes da importação de documentos (épico 8.2: DOCX, TXT, MD, RTF, HTML). Porta de
 * DocumentImporterTests.swift; PDF real fica para teste instrumentado (pdfbox precisa do Android).
 */
class DocumentImporterTest {
    /** Espera que o bloco lance exatamente `expected`. */
    private fun assertThrows(expected: ImportException, block: () -> Unit) {
        try {
            block(); fail("Esperava ${expected.userMessage}")
        } catch (e: ImportException) {
            assertEquals(expected, e)
        }
    }

    /** Importa bytes como se viessem de um arquivo com este nome (sem contexto: idioma nulo). */
    private fun import(name: String, data: ByteArray) = DocumentImporter.importDocument(null, data, name)

    /** Critério 8.2: .docx com parágrafos, títulos e listas preserva a ordem. */
    @Test fun docxPreservesParagraphOrder() {
        val document = import("dom-casmurro.docx", ImportFixtures.resource("dom-casmurro.docx"))
        assertEquals("Dom Casmurro", document.titulo)
        assertEquals(TipoDocumento.DOCX, document.tipoDocumento)
        assertEquals(OrigemItem.DOCUMENTO, document.origem)
        assertEquals("dom-casmurro.docx", document.nomeArquivo)
        assertEquals(listOf(
            "Do título.",
            "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro.",
            "Do livro.",
            "Agora que expliquei o título, passo a escrever o livro.",
            "Primeiro item da lista",
            "Segundo item da lista",
            "Último parágrafo do documento.",
        ), document.texto.split("\n\n"))
    }

    /** .docx sem `dc:title` usa o nome do arquivo; tab e quebra viram espaço. */
    @Test fun docxWithoutCoreTitleUsesFileName() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""" +
            """<w:p><w:pPr><w:pStyle w:val="Ttulo1"/></w:pPr><w:r><w:t>Capítulo</w:t></w:r></w:p>""" +
            """<w:p><w:r><w:t>Uma</w:t><w:tab/><w:t>linha</w:t><w:br/><w:t>só.</w:t></w:r></w:p><w:p/></w:body></w:document>"""
        val document = import("meu texto.docx", ImportFixtures.zip(mapOf("word/document.xml" to xml)))
        assertEquals("meu texto", document.titulo)
        assertEquals("Capítulo.\n\nUma linha só.", document.texto)
    }

    /** .docx corrompido (não é zip, ou zip sem `word/document.xml`) vira E6, não erro bruto. */
    @Test fun brokenDocxThrowsE6() {
        assertThrows(ImportException.FormatoNaoAceito) { import("quebrado.docx", "não é zip".toByteArray()) }
        assertThrows(ImportException.FormatoNaoAceito) {
            import("vazio.docx", ImportFixtures.zip(mapOf("outro.xml" to "<a/>")))
        }
    }

    /** Markdown perde a marcação: títulos, ênfase, links e marcadores de lista. */
    @Test fun markdownIsStripped() {
        val markdown = "# Dom Casmurro\n\nUm texto com **negrito**, _itálico_ e [um link](https://exemplo.com).\n\n- item um\n- item dois"
        val document = import("nota.md", markdown.toByteArray())
        assertEquals("nota", document.titulo)
        assertEquals("Dom Casmurro.\n\nUm texto com negrito, itálico e um link.\n\nitem um\n\nitem dois", document.texto)
    }

    /** Bloco de código cercado (```) em Markdown não vai para a voz. */
    @Test fun markdownDropsFencedCode() {
        val markdown = "Antes do código.\n\n```\nlet x = 1\n```\n\nDepois do código."
        assertEquals("Antes do código.\n\nDepois do código.", import("codigo.md", markdown.toByteArray()).texto)
    }

    /** TXT é lido direto, com parágrafos separados por linha em branco. */
    @Test fun plainTextImports() {
        val text = ImportFixtures.paragraphs.joinToString("\n\n")
        assertEquals(text, import("texto.txt", text.toByteArray()).texto)
    }

    /** TXT que não é UTF-8 válido é lido como Latin-1. */
    @Test fun latin1TextImports() {
        val document = import("antigo.txt", "Ação e coração.".toByteArray(Charsets.ISO_8859_1))
        assertEquals("Ação e coração.", document.texto)
    }

    /** RTF (como o TextEdit grava) vira texto simples, com acentos de `\'hh` e `\uN`. */
    @Test fun rtfImports() {
        val rtf = "{\\rtf1\\ansi\\ansicpg1252\\cocoartf2761\n\\cocoatextscaling0\\cocoaplatform0" +
            "{\\fonttbl\\f0\\fswiss\\fcharset0 Helvetica;}\n{\\colortbl;\\red255\\green255\\blue255;}\n" +
            "{\\*\\expandedcolortbl;;}\n\\paperw11900\\paperh16840\\margl1440\\margr1440\\vieww11520\\viewh8400\\viewkind0\n" +
            "\\pard\\tx566\\tx1133\\pardirnatural\\partightenfactor0\n\n\\f0\\fs24 \\cf0 " +
            "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro," +
            " que eu conhe\\'e7o de vista e de chap\\u233\\'e9u.\\\n" +
            "Cumprimentou-me, sentou-se ao p\\'e9 de mim, falou da Lua e dos ministros, e acabou recitando-me versos.}"
        val document = import("texto.rtf", rtf.toByteArray(Charsets.US_ASCII))
        assertEquals(ImportFixtures.paragraphs.take(2).joinToString("\n\n"), document.texto)
        assertEquals("texto", document.titulo)
    }

    /** RTF com grupo de imagem e info: o conteúdo desses grupos não vira texto. */
    @Test fun rtfSkipsNonTextGroups() {
        val rtf = "{\\rtf1\\ansi{\\info{\\title Segredo}}{\\pict\\pngblip 89504e47}Texto {\\b vis\\'edvel}\\par Fim\\{ok\\}.}"
        assertEquals("Texto visível\nFim{ok}.", RtfText.convert(rtf))
    }

    /** HTML usa o `<title>` como título e não lê cabeçalho, script nem estilo. */
    @Test fun htmlFileUsesTitleTag() {
        val html = "<html><head><title>O Alienista</title><style>p{color:red}</style></head><body>" +
            "<script>var x = 1;</script><p>${ImportFixtures.paragraphs[1]}</p><p>Dois &amp; tr&ecirc;s&nbsp;&#233;&#x21;</p></body></html>"
        val document = import("pagina.html", html.toByteArray())
        assertEquals("O Alienista", document.titulo)
        assertEquals(ImportFixtures.paragraphs[1] + "\n\nDois & três é!", document.texto)
        assertFalse(document.texto.contains("color"))
    }

    /** Critério 8.2 / R2: texto acima de 200.000 caracteres é recusado com E5. */
    @Test fun textAboveLimitThrowsE5() {
        val words = "palavra ".repeat(25_001)
        assertThrows(ImportException.TextoGrandeDemais) { import("grande.txt", words.toByteArray()) }
    }

    /** E6: formato fora da lista da seção 14. */
    @Test fun unsupportedFormatThrowsE6() {
        assertThrows(ImportException.FormatoNaoAceito) { import("foto.png", byteArrayOf(0x89.toByte(), 0x50)) }
        assertThrows(ImportException.FormatoNaoAceito) { import("lista.csv", "https://a.example/1".toByteArray()) }
    }

    /** Tipo decidido pela extensão (T3). */
    @Test fun documentTypeByExtension() {
        assertEquals(TipoDocumento.PDF, DocumentImporter.documentType("A.PDF"))
        assertEquals(TipoDocumento.TXT, DocumentImporter.documentType("a.text"))
        assertEquals(TipoDocumento.MD, DocumentImporter.documentType("a.markdown"))
        assertEquals(TipoDocumento.HTML, DocumentImporter.documentType("a.htm"))
        assertNull(DocumentImporter.documentType("semextensao"))
        assertTrue("text/csv" in DocumentImporter.MIME_TYPES && "text/rtf" in DocumentImporter.MIME_TYPES)
    }

    /** Copy dos erros bate com a seção 15. */
    @Test fun errorMessagesMatchCopy() {
        assertEquals("Sem conexão. Verifique a internet e tente de novo.", ImportException.SemConexao.userMessage)
        assertEquals("Não foi possível abrir esta página.", ImportException.PaginaNaoCarregou.userMessage)
        assertEquals("Este PDF não tem texto selecionável (parece ser uma imagem escaneada).", ImportException.PdfSemTexto.userMessage)
        assertEquals("Este texto passa de 200 mil caracteres. Divida o documento e importe as partes.",
            ImportException.TextoGrandeDemais.userMessage)
        assertEquals("Este tipo de arquivo ainda não é aceito.", ImportException.FormatoNaoAceito.userMessage)
    }

    /** Erros de rede viram E1 só sem internet; os demais, E2. */
    @Test fun networkErrorsMapToCopy() {
        assertEquals(ImportException.SemConexao, ImportException.from(java.net.UnknownHostException(), isOnline = false))
        assertEquals(ImportException.PaginaNaoCarregou, ImportException.from(java.net.SocketTimeoutException(), isOnline = true))
        assertEquals(ImportException.TextoGrandeDemais, ImportException.from(ImportException.TextoGrandeDemais, isOnline = false))
    }

    /** E3: link curto marca o aviso; documento nunca. */
    @Test fun shortTextFlag() {
        assertTrue(ImportedText("A", "Faça login para continuar lendo.", OrigemItem.LINK).isShortText)
        assertFalse(ImportedText("A", "Curto.", OrigemItem.DOCUMENTO).isShortText)
    }
}
