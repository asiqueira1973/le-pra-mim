package com.dablab.lepramim.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Testes da regra R1 (limpeza de URL) e da leitura do link colado (T3). Porta de URLCleanerTests.swift. */
class URLCleanerTest {
    /** R1: remove `utm_*`, `r`, `ref`, `fbclid`, `gclid`, `mc_cid`, `mc_eid` e mantém o resto. */
    @Test fun removesTrackingParametersAndKeepsOthers() {
        val url = "https://exemplo.com/p/artigo?utm_source=x&utm_medium=y&r=abc&ref=home&fbclid=1&gclid=2&mc_cid=3&mc_eid=4&page=2"
        assertEquals("https://exemplo.com/p/artigo?page=2", URLCleaner.clean(url))
    }

    /** R1: sem parâmetro restante, a URL fica sem `?`. */
    @Test fun removesQuestionMarkWhenNothingIsLeft() {
        val address = "https://autor.substack.com/p/testes-com-geracao-de-video-por-api"
        assertEquals(address, URLCleaner.clean("$address?r=5x&utm_campaign=post"))
    }

    /** O fragmento (#) fica depois da limpeza. */
    @Test fun keepsFragment() {
        assertEquals("https://exemplo.com/a?x=1#parte", URLCleaner.clean("https://exemplo.com/a?utm_source=y&x=1#parte"))
        assertEquals("https://exemplo.com/a#parte", URLCleaner.clean("https://exemplo.com/a?UTM_Source=y#parte"))
    }

    /** Link colado sem esquema ganha `https://`; texto que não é endereço é recusado. */
    @Test fun parsesPastedLinks() {
        assertEquals("https://exemplo.com/artigo", URLCleaner.parse("  exemplo.com/artigo \n"))
        assertNull(URLCleaner.parse("não é um link"))
        assertNull(URLCleaner.parse("ftp://exemplo.com/arquivo"))
        assertNull(URLCleaner.parse("localhost"))
    }

    /** Domínio exibido sem `www.`. */
    @Test fun domainDropsWWW() {
        assertEquals("exemplo.com.br", URLCleaner.domain("https://www.exemplo.com.br/x"))
        assertEquals("exemplo.com", URLCleaner.domain("https://usuario@EXEMPLO.com:8443/x"))
    }
}
