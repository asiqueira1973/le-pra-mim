package com.dablab.lepramim.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Testes da R23 (link no Compartilhar). Porta de SharedLinkExtractorTests.swift; textos escritos para o teste. */
class SharedLinkExtractorTest {
    /** X: título, link do post. */
    @Test fun xArticleText() {
        val text = "O que aprendi construindo apps com IA https://x.com/usuario/status/1234567890123"
        assertEquals("https://x.com/usuario/status/1234567890123", SharedLinkExtractor.firstWebURL(text))
    }

    /** LinkedIn: texto de convite e link do artigo com ponto final grudado. */
    @Test fun linkedInText() {
        val text = "Confira este artigo no LinkedIn: https://www.linkedin.com/pulse/titulo-do-artigo-autor-abc123/."
        assertEquals("https://www.linkedin.com/pulse/titulo-do-artigo-autor-abc123/", SharedLinkExtractor.firstWebURL(text))
    }

    /** Medium e Substack: o link sozinho ou com parâmetros de rastreamento (R1 no processamento). */
    @Test fun mediumAndSubstackLinks() {
        assertEquals("medium.com", URLCleaner.domain(SharedLinkExtractor.firstWebURL("https://medium.com/@autor/um-artigo-1a2b3c4d")!!))
        val url = SharedLinkExtractor.firstWebURL("Leia: https://autor.substack.com/p/um-post?r=abc&utm_medium=ios")!!
        assertEquals("autor.substack.com", URLCleaner.domain(url))
        assertEquals("https://autor.substack.com/p/um-post", URLCleaner.clean(url))
    }

    /** Vários links: vale o primeiro; e-mail e outros esquemas são ignorados. */
    @Test fun firstWebLinkWins() {
        val text = "Escreva para contato@exemplo.com ou veja ftp://arquivos.exemplo.com e depois " +
            "https://um.exemplo.com/a e https://dois.exemplo.com/b"
        assertEquals("https://um.exemplo.com/a", SharedLinkExtractor.firstWebURL(text))
    }

    /** Texto sem link: nulo (o Compartilhar mostra SH2). */
    @Test fun textWithoutLink() {
        assertNull(SharedLinkExtractor.firstWebURL("Uma nota qualquer sem endereço."))
    }

    /** Pontuação grudada no fim sai, inclusive `)` que não fecha `(` do endereço. */
    @Test fun trailingPunctuation() {
        assertEquals("https://exemplo.com/artigo", SharedLinkExtractor.firstWebURL("(veja https://exemplo.com/artigo)"))
        assertEquals("https://exemplo.com/artigo", SharedLinkExtractor.firstWebURL("“https://exemplo.com/artigo”!"))
    }

    /** Parêntese que faz parte do endereço fica. */
    @Test fun balancedParenthesisIsKept() {
        assertEquals("https://pt.wikipedia.org/wiki/Foo_(bar)",
            SharedLinkExtractor.firstWebURL("veja https://pt.wikipedia.org/wiki/Foo_(bar) hoje"))
    }

    /** Cada app entrega o link de um jeito (texto, bytes, URI) — todos pela mesma regra; arquivo local não. */
    @Test fun sharedItemShapes() {
        val link = "https://exemplo.com/artigo"
        assertEquals(link, SharedLinkExtractor.webURL(java.net.URI(link)))
        assertEquals(link, SharedLinkExtractor.webURL("Veja $link"))
        assertEquals(link, SharedLinkExtractor.webURL(StringBuilder(link)))
        assertEquals(link, SharedLinkExtractor.webURL(link.toByteArray()))
        assertEquals(link, SharedLinkExtractor.webURL(java.net.URI("$link.")))
        assertNull(SharedLinkExtractor.webURL(java.io.File("/tmp/a.txt").toURI()))
        assertNull(SharedLinkExtractor.webURL(java.net.URI("https:///sem-host")))
        assertNull(SharedLinkExtractor.webURL(42))
    }

    /** `www.` sem esquema também conta (o detector do iOS reconhece). */
    @Test fun wwwWithoutScheme() {
        assertEquals("http://www.exemplo.com/a", SharedLinkExtractor.firstWebURL("leia www.exemplo.com/a."))
    }
}
