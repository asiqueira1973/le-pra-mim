package com.dablab.lepramim.importing

import org.junit.Assert.assertEquals
import org.junit.Test

/** Testes da regra R3 (limpeza do texto antes da voz). Porta de TextCleanerTests.swift. */
class TextCleanerTest {
    /** R3: URLs soltas e marcas de nota (`[1]`, `¹`) somem; espaços se normalizam. */
    @Test fun removesURLsAndFootnoteMarks() {
        val text = TextCleaner.clean(listOf(TextBlock("Veja   https://exemplo.com/x e www.exemplo.com.br agora[1]. Fim¹ do\ttrecho.")))
        assertEquals("Veja e agora. Fim do trecho.", text)
    }

    /** R3: linhas só com símbolos saem; quebras simples viram espaço. */
    @Test fun dropsSymbolOnlyLinesAndJoinsLines() {
        val text = TextCleaner.cleanPlain("Primeira linha\ncontinua aqui.\n* * *\n\n---\n\nSegundo parágrafo.")
        assertEquals("Primeira linha continua aqui.\n\nSegundo parágrafo.", text)
    }

    /** R3: título vira parágrafo próprio terminado em ponto; o que já termina em pontuação fica. */
    @Test fun headingsEndWithPeriod() {
        val text = TextCleaner.clean(listOf(
            TextBlock("Capítulo primeiro", isHeading = true),
            TextBlock("Texto do capítulo."),
            TextBlock("Quem conta?", isHeading = true),
        ))
        assertEquals("Capítulo primeiro.\n\nTexto do capítulo.\n\nQuem conta?", text)
    }

    /** R3: cabeçalho e rodapé idênticos em ≥ 50% das páginas são removidos. */
    @Test fun removesRepeatedPageHeaderAndFooter() {
        val pages = (1..4).map { "Dom Casmurro\nTexto da página $it.\nEdição de teste" }
        assertEquals((1..4).map { "Texto da página $it." }, TextCleaner.removeRepeatedPageLines(pages))
    }

    /** Linha repetida em menos da metade das páginas fica. */
    @Test fun keepsLinesRepeatedInFewPages() {
        val pages = listOf("Aviso\nA", "B", "C", "D")
        assertEquals(pages, TextCleaner.removeRepeatedPageLines(pages))
    }

    /** R3: sobrescrito de unidade ou potência fica; só a marca de nota depois de palavra sai. */
    @Test fun keepsSuperscriptUnits() {
        val text = TextCleaner.clean(listOf(TextBlock("Um terreno de 100 m² e 2 km², volume de 10³. Fim do texto¹.")))
        assertEquals("Um terreno de 100 m² e 2 km², volume de 10³. Fim do texto.", text)
    }

    /** Ponto único do contrato: PDF usa as páginas (cabeçalho/rodapé e hífen na quebra). */
    @Test fun contractEntryPointForPdfPages() {
        val pages = (1..3).map { "Dom Casmurro\nPágina $it\nUma pala-\nvra no meio.\nFim $it.\nEdição de teste" }
        assertEquals(
            (1..3).joinToString("\n\n") { "Página $it Uma palavra no meio. Fim $it." },
            TextCleaner.clean("", TextKind.PDF, pages),
        )
    }

    /** Parágrafo partido pela quebra de página vira um só; o que termina em ponto fica separado. */
    @Test fun pdfParagraphSplitAcrossPagesIsMerged() {
        val merged = PDFExtractor.mergeAcrossPages(listOf(
            listOf("Primeiro parágrafo.", "Uma noite destas, vindo da cidade"),
            listOf("para o Engenho Novo, encontrei um rapaz.", "Outro parágrafo."),
        ))
        assertEquals(listOf(
            "Primeiro parágrafo.",
            "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei um rapaz.",
            "Outro parágrafo.",
        ), merged)
    }
}
