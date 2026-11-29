package com.dablab.lepramim.generation

import com.dablab.lepramim.data.Provedor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Testes da regra R5 (fatiamento), portados do `ChunkerTests.swift`. */
class ChunkerTest {
    private val paragraphs = listOf(
        "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central um rapaz aqui do bairro," +
            " que eu conheço de vista e de chapéu.",
        "Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos.",
        "A viagem era curta, e os versos pode ser que não fossem inteiramente maus.",
    )

    /**
     * Invariantes da R5: nenhum trecho passa do limite, cada trecho é exatamente o texto nos seus
     * offsets, em ordem sem sobreposição, sem cortar palavra, e todo caractere não branco está
     * em algum trecho.
     */
    private fun assertInvariants(text: String, limit: Int, language: String? = null): List<Chunker.Draft> {
        val chunks = Chunker.chunk(text, limit, language)
        var previousEnd = 0
        var covered = 0
        for (chunk in chunks) {
            assertTrue("trecho acima do limite", chunk.texto.length <= limit)
            assertEquals(text.substring(chunk.inicio, chunk.fim), chunk.texto)
            assertEquals(chunk.texto.trim(), chunk.texto)
            assertTrue("sobreposição", chunk.inicio >= previousEnd)
            assertTrue("texto perdido entre trechos", text.substring(previousEnd, chunk.inicio).all { it.isWhitespace() })
            if (chunk.fim < text.length) {
                assertTrue("palavra cortada", !(text[chunk.fim - 1].isLetter() && text[chunk.fim].isLetter()))
            }
            previousEnd = chunk.fim
            covered += chunk.texto.count { !it.isWhitespace() }
        }
        assertTrue("texto perdido no fim", text.substring(previousEnd).all { it.isWhitespace() })
        assertEquals(text.count { !it.isWhitespace() }, covered)
        return chunks
    }

    /** Limites por provedor (R5). */
    @Test fun providerLimits() {
        assertEquals(2_000, Provedor.VOZ_APARELHO.chunkLimit)
        assertEquals(1_500, Provedor.OPENAI.chunkLimit)
        assertEquals(1_500, Provedor.GEMINI.chunkLimit)
        assertEquals(2_500, Provedor.ELEVENLABS.chunkLimit)
    }

    /** Parágrafos inteiros são juntados até o limite. */
    @Test fun joinsWholeParagraphsUpToLimit() {
        val paragraph = List(10) { "palavra" }.joinToString(" ") + "."
        val text = List(5) { paragraph }.joinToString("\n\n")
        val chunks = assertInvariants(text, paragraph.length * 2 + 2)
        assertEquals(3, chunks.size)
        assertEquals(paragraph + "\n\n" + paragraph, chunks[0].texto)
    }

    /** Parágrafo maior que o limite é dividido em frases, sem cortar frase que cabe. */
    @Test fun longParagraphSplitsBySentences() {
        val text = paragraphs.joinToString(" ")
        val limit = paragraphs.maxOf { it.length } + 5
        val chunks = assertInvariants(text, limit)
        for (sentence in paragraphs) assertTrue("frase cortada sem precisar: $sentence", chunks.any { it.texto.contains(sentence) })
    }

    /** Frase maior que o limite é cortada no último `,`/`;`/`:` antes do limite. */
    @Test fun longSentenceSplitsAtPunctuation() {
        val text = "Cumprimentou-me, sentou-se ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos"
        val chunks = assertInvariants(text, 45)
        assertEquals("Cumprimentou-me, sentou-se ao pé de mim,", chunks.first().texto)
    }

    /** Sem pontuação, corta no último espaço. */
    @Test fun longSentenceWithoutPunctuationSplitsAtSpace() {
        val chunks = assertInvariants("longa ".repeat(40), 23)
        assertTrue(chunks.size > 1)
    }

    /** Texto longo com os limites de cada provedor. */
    @Test fun longTextWithEveryProviderLimit() {
        val article = paragraphs.joinToString(" ") + "\n\n" + paragraphs.reversed().joinToString(" ")
        val text = List(30) { article }.joinToString("\n\n")
        for (p in Provedor.entries) assertTrue(assertInvariants(text, p.chunkLimit).size > 1)
    }

    /** Parágrafo gigante numa linha só (sem linha em branco) usa as frases; outro idioma usa o BreakIterator dele. */
    @Test fun sentencesInOneHugeParagraph() {
        val text = List(40) { paragraphs.joinToString(" ") }.joinToString(" ")
        val chunks = assertInvariants(text, 1_500)
        assertTrue(chunks.all { it.texto.endsWith(".") })
        assertInvariants("This is one. ".repeat(300), 500, "en")
    }

    /** Palavra única gigante é cortada no limite sem partir emoji ao meio. */
    @Test fun giantWordKeepsSurrogates() {
        val text = "😀".repeat(30)
        val chunks = Chunker.chunk(text, 7, null)
        for (c in chunks) {
            assertEquals(text.substring(c.inicio, c.fim), c.texto)
            assertTrue(c.texto.length <= 7)
            assertTrue(!Character.isLowSurrogate(c.texto.first()) && !Character.isHighSurrogate(c.texto.last()))
        }
        assertEquals(text, chunks.joinToString("") { it.texto })
    }

    /** Texto vazio não gera trecho. */
    @Test fun emptyText() {
        assertTrue(Chunker.chunk("  \n\n ", 100, null).isEmpty())
    }
}
