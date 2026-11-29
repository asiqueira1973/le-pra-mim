package com.dablab.lepramim.importing

import com.dablab.lepramim.data.OrigemItem
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testes da caixa de entrada do Compartilhar (regra R4). Porta de InboxProcessorTests.swift. */
class InboxProcessorTest {
    /** Peças do cenário de teste. */
    private class Scenario(offline: Boolean = false) {
        val dir: File = Files.createTempDirectory("LePraMimInbox").toFile()
        val source = FakeArticleSource(offline)
        val sink = MemorySink()
        val marked = mutableListOf<String>()
        val processor = InboxProcessor(dir, source, sink) { marked += it }
    }

    /** R4: em ordem de chegada, origem `compartilhamento`, `criadoEm` = recebimento, selo "Novo" e caixa limpa. */
    @Test fun processesEntriesInArrivalOrderAndCleansInbox() = runTest {
        val s = Scenario()
        val base = 1_795_000_000_000L
        InboxFolder.write(s.dir, InboxEntry.of("https://revista.example/segundo", "segundo", null, base + 60_000))
        InboxFolder.write(s.dir, InboxEntry.of("https://revista.example/primeiro?utm_source=x", "primeiro", null, base))

        val result = s.processor.process()

        assertEquals(2, result.created.size)
        assertEquals(emptyList<ImportException>(), result.failed)
        assertNull(result.firstErrorMessage)
        assertEquals(listOf("primeiro", "segundo"), s.sink.saved.map { it.document.titulo })
        assertTrue(s.sink.saved.all { it.document.origem == OrigemItem.COMPARTILHAMENTO })
        assertEquals(base, s.sink.saved.first().criadoEm)
        assertEquals(result.created, s.marked)
        assertTrue(InboxFolder.pending(s.dir).isEmpty())
    }

    /** Título do Compartilhar substitui o título que caiu no domínio. */
    @Test fun sharedTitleReplacesDomainTitle() = runTest {
        val s = Scenario()
        InboxFolder.write(s.dir, InboxEntry.of("https://revista.example/a", "sem-titulo", "  O Alienista ", 1L))
        s.processor.process()
        assertEquals("O Alienista", s.sink.saved.single().document.titulo)
    }

    /** Sem internet e sem HTML, a entrada fica para a próxima vez (E1). */
    @Test fun entryWithoutHTMLStaysWhenOffline() = runTest {
        val s = Scenario(offline = true)
        InboxFolder.write(s.dir, InboxEntry.of("https://revista.example/x", null, null, System.currentTimeMillis()))

        val result = s.processor.process()

        assertEquals(1, result.deferred)
        assertEquals(1, s.source.downloads)
        assertEquals(1, InboxFolder.pending(s.dir).size)
    }

    /** Outro erro (E2) descarta a entrada e informa a primeira mensagem. */
    @Test fun failedEntryIsDiscardedWithMessage() = runTest {
        val s = Scenario()
        InboxFolder.write(s.dir, InboxEntry.of("https://revista.example/quebrado", null, null, 1L))
        val result = s.processor.process()
        assertEquals(listOf<ImportException>(ImportException.PaginaNaoCarregou), result.failed)
        assertEquals("Não foi possível abrir esta página.", result.firstErrorMessage)
        assertTrue(InboxFolder.pending(s.dir).isEmpty())
    }

    /** Arquivo ilegível é descartado e contado como falha. */
    @Test fun unreadableEntryIsDiscarded() = runTest {
        val s = Scenario()
        File(s.dir, "0-quebrado.json").writeText("não é json")

        val result = s.processor.process()

        assertEquals(listOf<ImportException>(ImportException.PaginaNaoCarregou), result.failed)
        assertTrue(InboxFolder.pending(s.dir).isEmpty())
    }

    /** O JSON gravado tem `{url, html?, titulo?, recebidoEm}` e volta igual. */
    @Test fun entryRoundTrips() {
        val dir = Files.createTempDirectory("LePraMimInbox").toFile()
        val entry = InboxEntry.of("https://x.example/a", null, "Título", 1_795_000_000_123L)
        val file = InboxFolder.write(dir, entry)
        assertTrue(file.name.startsWith("1795000000123-") && file.name.endsWith(".json"))
        assertEquals(entry, InboxFolder.pending(dir).single().second)
        assertTrue(file.readText().contains("\"recebidoEm\":\"2026-"))
    }

    /** RK10: o HTML gravado é cortado em 5 MB sem partir caractere. */
    @Test fun inboxEntryTruncatesHTMLAtFiveMegabytes() {
        val html = "ç".repeat(InboxEntry.MAXIMUM_HTML_BYTES / 2 + 10)
        val entry = InboxEntry.of("https://x.example", html, null, 0L)
        val bytes = entry.html!!.toByteArray(Charsets.UTF_8).size
        assertTrue(bytes <= InboxEntry.MAXIMUM_HTML_BYTES)
        assertTrue(bytes > InboxEntry.MAXIMUM_HTML_BYTES - 4)
    }

    /** Duas passadas ao mesmo tempo (app ativo duas vezes seguidas) não duplicam itens. */
    @Test fun concurrentProcessingDoesNotDuplicate() = runTest {
        val s = Scenario()
        InboxFolder.write(s.dir, InboxEntry.of("https://revista.example/a", "a", null, 1L))

        val first = async { s.processor.process() }
        val second = async { s.processor.process() }
        val results = listOf(first.await(), second.await())

        assertEquals(1, results.sumOf { it.created.size })
        assertEquals(1, s.sink.saved.size)
    }
}
