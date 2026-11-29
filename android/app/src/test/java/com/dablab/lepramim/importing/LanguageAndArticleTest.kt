package com.dablab.lepramim.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Testes da regra R22 (decisão de idioma) e da leitura do resultado do Readability (T4). A
 * detecção real (TextClassifier) e a WebView só rodam no aparelho.
 */
class LanguageAndArticleTest {
    /** R22: a hipótese mais confiante vence se tiver ≥ 0,6; abaixo disso, nulo (pt-BR). */
    @Test fun languageDecision() {
        assertEquals("pt", LanguageDetector.decide(listOf("en" to 0.2f, "pt" to 0.75f)))
        assertEquals("en", LanguageDetector.decide(listOf("en" to 0.6f)))
        assertNull(LanguageDetector.decide(listOf("pt" to 0.59f)))
        assertNull(LanguageDetector.decide(emptyList()))
        assertNull(LanguageDetector.decide(listOf("und" to 0.9f)))
    }

    /** R22: só os primeiros 2.000 caracteres; sem contexto (JVM) devolve nulo. */
    @Test fun languageSampleAndNoContext() {
        assertEquals(2_000, LanguageDetector.sample("a".repeat(5_000)).length)
        assertNull(LanguageDetector.detect(null, ImportFixtures.paragraphs.joinToString(" ")))
    }

    /** O resultado do `evaluateJavascript` (string JSON entre aspas) vira payload com blocos. */
    @Test fun parsesReadabilityPayload() {
        val inner = """{"title":"O Alienista","documentTitle":"O Alienista — Revista","byline":null,"image":"/capa.jpg",""" +
            """"blocks":[{"text":"Capítulo I","heading":true},{"text":"A ciência é o meu emprego único.","heading":false}]}"""
        val evaluated = org.json.JSONObject.quote(inner)
        val payload = ArticleExtractor.parsePayload(evaluated)!!
        assertEquals("O Alienista", payload.title)
        assertNull(payload.byline)
        assertEquals("/capa.jpg", payload.image)
        assertEquals(listOf(TextBlock("Capítulo I", true), TextBlock("A ciência é o meu emprego único.", false)), payload.blocks)
        assertEquals("Capítulo I.\n\nA ciência é o meu emprego único.", TextCleaner.clean(payload.blocks))
        assertNull(ArticleExtractor.parsePayload("null"))
        assertNull(ArticleExtractor.parsePayload(null))
    }

    /** Título: Readability → `<title>` → título compartilhado → domínio → URL. */
    @Test fun titleFallbacks() {
        val empty = ArticleExtractor.Companion.Payload(" ", null, null, null, emptyList())
        assertEquals("Compartilhado", ArticleExtractor.chooseTitle(empty, "Compartilhado", "https://www.revista.example/x"))
        assertEquals("revista.example", ArticleExtractor.chooseTitle(empty, null, "https://www.revista.example/x"))
        val withDoc = empty.copy(documentTitle = "Do documento")
        assertEquals("Do documento", ArticleExtractor.chooseTitle(withDoc, "Compartilhado", "https://revista.example/x"))
    }
}
