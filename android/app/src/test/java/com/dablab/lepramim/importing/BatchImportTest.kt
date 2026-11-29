package com.dablab.lepramim.importing

import com.dablab.lepramim.data.OrigemItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testes do épico 8.13 (R24, copy B1–B6). Porta de BatchImportTests.swift. */
class BatchImportTest {
    /** Critério 8.13: lista de links abre a T23; texto comum não. */
    @Test fun recognizesLinkLists() {
        assertTrue(LinkListParser.isLinkList("https://a.example/1\n\n  https://b.example/2  \r\nhttp://c.example/3\n", isCSV = false))
        assertTrue(LinkListParser.isLinkList("url,titulo\nhttps://a.example/1,Primeiro\n\"https://b.example/2\";Segundo", isCSV = true))
        assertFalse(LinkListParser.isLinkList("Uma linha de texto.\nhttps://a.example/1\nOutra linha de texto.", isCSV = false))
        assertFalse(LinkListParser.isLinkList(ImportFixtures.paragraphs.joinToString("\n\n"), isCSV = false))
        assertFalse(LinkListParser.isLinkList("   \n ", isCSV = false))
    }

    /** R24: repetidos (depois da R1) contam uma vez; já na biblioteca são pulados; no máximo 20, em ordem. */
    @Test fun parseDedupesSkipsExistingAndLimits() {
        val lines = (1..25).map { "https://site.example/artigo-$it" }.toMutableList()
        lines.add(3, "https://site.example/artigo-1?utm_source=x")
        lines += "https://site.example/ja-tenho"
        val list = LinkListParser.parse(lines.joinToString("\n"), existing = setOf("https://site.example/ja-tenho"), isCSV = false)
        assertEquals(26, list.found)
        assertEquals(1, list.alreadyInLibrary)
        assertTrue(list.truncated)
        assertEquals(20, list.links.size)
        assertEquals("https://site.example/artigo-1", list.links.first())
        assertEquals("https://site.example/artigo-20", list.links.last())
    }

    /** Endereço já salvo com rastreamento também conta como repetido. */
    @Test fun existingIsComparedAfterCleaning() {
        val list = LinkListParser.parse("https://a.example/x", existing = setOf("https://a.example/x?utm_source=y"), isCSV = false)
        assertEquals(1, list.alreadyInLibrary)
        assertTrue(list.links.isEmpty())
    }

    /** Critério 8.13: cada link vira item `link` só com texto, na ordem, com selo "Novo"; falha conta e segue. */
    @Test fun importerCreatesItemsAndCountsFailures() = runTest {
        val source = FakeArticleSource()
        val sink = MemorySink()
        val marked = mutableListOf<String>()
        val importer = BatchImporter(source, sink) { marked += it }
        val links = listOf("https://a.example/um", "https://a.example/quebrado", "https://a.example/tres")

        importer.run(links)

        assertEquals(links, source.order)
        val p = importer.progress.value
        assertEquals(2, p.imported)
        assertEquals(1, p.failed)
        assertEquals(3, p.total)
        assertTrue(p.isFinished)
        assertFalse(p.isRunning)
        assertEquals(setOf("um", "tres"), sink.saved.map { it.document.titulo }.toSet())
        assertTrue(sink.saved.all { it.document.origem == OrigemItem.LINK })
        assertEquals(sink.saved.map { it.id }, marked)
    }

    /** Critério 8.13: Cancelar para depois do link em andamento; o que entrou fica. */
    @Test fun cancelStopsAfterCurrentLink() = runTest {
        val source = FakeArticleSource()
        val sink = MemorySink()
        val importer = BatchImporter(source, sink) {}
        source.onExtract = { if (source.order.size == 2) importer.cancel() }

        importer.run((1..5).map { "https://a.example/$it" })

        assertEquals(2, source.order.size)
        assertEquals(2, importer.progress.value.imported)
        assertEquals(2, sink.saved.size)
        assertTrue(importer.progress.value.isFinished)
    }

    /** Copy B1–B6 (seção 15), singular e plural. */
    @Test fun copy() {
        assertEquals("1 link encontrado", BatchCopy.found(1))
        assertEquals("12 links encontrados", BatchCopy.found(12))
        assertEquals("Só os primeiros 20 serão importados.", BatchCopy.LIMIT)
        assertEquals("1 já está na biblioteca e será pulado.", BatchCopy.alreadyInLibrary(1))
        assertEquals("3 já estão na biblioteca e serão pulados.", BatchCopy.alreadyInLibrary(3))
        assertEquals("Importar", BatchCopy.IMPORT_BUTTON)
        assertEquals("Importando 3 de 12…", BatchCopy.progress(3, 12))
        assertEquals("12 itens importados. 2 links não abriram.", BatchCopy.result(imported = 12, failed = 2))
        assertEquals("1 item importado. 1 link não abriu.", BatchCopy.result(imported = 1, failed = 1))
        assertEquals("5 itens importados.", BatchCopy.result(imported = 5, failed = 0))
    }

    /** Em `.txt` a linha inteira é o link — vírgula e ponto e vírgula dentro do endereço não cortam. */
    @Test fun commaInsideLinkIsKeptInText() {
        val link = "https://www.google.com/maps/@-23.55,-46.63,15z"
        val list = LinkListParser.parse("$link\nhttps://a.example/b;c", existing = emptySet(), isCSV = false)
        assertEquals(listOf(link, "https://a.example/b;c"), list.links)
    }

    /** Em `.csv`, link entre aspas com vírgula fica inteiro. */
    @Test fun quotedCSVLinkWithComma() {
        val text = "url,titulo\n\"https://www.google.com/maps/@-23.55,-46.63,15z\",Mapa"
        assertTrue(LinkListParser.isLinkList(text, isCSV = true))
        assertEquals("https://www.google.com/maps/@-23.55,-46.63,15z", LinkListParser.parse(text, emptySet(), isCSV = true).links.first())
    }

    /** Cabeçalho só em `.csv`; em `.txt`, uma nota com título e link continua sendo documento. */
    @Test fun headerOnlyInCSV() {
        val text = "Leituras da semana\nhttps://a.example/1"
        assertFalse(LinkListParser.isLinkList(text, isCSV = false))
        assertTrue(LinkListParser.isLinkList(text, isCSV = true))
    }
}
