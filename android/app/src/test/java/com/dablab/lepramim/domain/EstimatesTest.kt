package com.dablab.lepramim.domain

import com.dablab.lepramim.data.GeracaoAudio
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.providers.TabelaPrecos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R6 (duração), R9 (custo), R10 (gasto por trecho), tabela de preços e R15 (exportação). */
class EstimatesTest {
    private val novembro2026 = 1_795_000_000_000L // 2026-11-18
    private val fevereiro2027 = 1_801_000_000_000L // 2027-01-26
    private val lite = "gemini-3.8-flash-lite-tts"

    /** R6: caracteres / 900 arredondado para cima; abaixo de 1 min mostra 1. */
    @Test fun durationRule() {
        assertEquals(1, Estimates.minutos(0))
        assertEquals(1, Estimates.minutos(899))
        assertEquals(1, Estimates.minutos(900))
        assertEquals(2, Estimates.minutos(901))
        assertEquals(3, Estimates.minutos(2_700))
        assertEquals("28 min", Estimates.duracaoTexto(25_000))
        assertEquals(60.0, Estimates.segundos(900), 1e-9)
    }

    /** R9: voz do aparelho é "Grátis". */
    @Test fun deviceVoiceIsFree() {
        val cost = Estimates.custo(50_000, Provedor.VOZ_APARELHO, null)
        assertTrue(cost.isFree)
        assertEquals("Grátis", Estimates.custoTexto(cost))
        assertNull(Estimates.faixaTexto(cost))
    }

    /** R9: Gemini = minutos × preço por minuto, em faixa ×0,8 a ×1,3. */
    @Test fun geminiRangeUsesMinutesTimesPrice() {
        val cost = Estimates.custo(2_700, Provedor.GEMINI, lite, novembro2026)
        val perMinute = cost.precoPorMinuto!!
        assertEquals(1_500 * 6 / 1_000_000.0 + 225 * 0.5 / 1_000_000, perMinute, 1e-9)
        assertEquals(3 * perMinute * 0.8, cost.usdMin!!, 1e-9)
        assertEquals(3 * perMinute * 1.3, cost.usdMax!!, 1e-9)
        assertEquals("~US$ 0,02–0,04", Estimates.custoTexto(cost))
        assertEquals((cost.usdMin!! + cost.usdMax!!) / 2, cost.usdMedio!!, 1e-12)
    }

    /** O preço muda com a vigência (01/01/2027) e a nota CU2 cita o mês. */
    @Test fun priceChangesWithValidityPeriod() {
        val before = Estimates.custo(9_000, Provedor.GEMINI, lite, novembro2026)
        val after = Estimates.custo(9_000, Provedor.GEMINI, lite, fevereiro2027)
        assertTrue(after.usdMin!! > before.usdMin!! * 1.9)
        assertEquals("novembro/2026", Estimates.mesAno(before.referencia!!))
        assertEquals("janeiro/2027", Estimates.mesAno(after.referencia!!))
        assertEquals("março/2026", Estimates.mesAno(TabelaPrecos.date(2026, 3, 15)))
    }

    /** Flash-Lite custa menos que Flash; modelo fora da tabela usa o maior preço vigente. */
    @Test fun modelLookup() {
        val liteCost = Estimates.custo(9_000, Provedor.GEMINI, lite, novembro2026)
        val flash = Estimates.custo(9_000, Provedor.GEMINI, "gemini-3.8-flash-tts", novembro2026)
        val unknown = Estimates.custo(9_000, Provedor.GEMINI, "gemini-9-pro-tts", novembro2026)
        assertTrue(liteCost.usdMax!! < flash.usdMax!!)
        val highest = TabelaPrecos.gemini.filter { it.vigenteDesde <= novembro2026 }.maxOf { it.usdPorMinuto }
        assertEquals(highest, unknown.precoPorMinuto!!, 0.0)
        assertEquals(0.015, Estimates.custo(900, Provedor.OPENAI, "tts-1", novembro2026).precoPorMinuto!!, 0.0)
    }

    /** Exemplo da seção 7 da doc técnica: US$ 0,0091/min até 2026 e 0,0182/min em 2027. */
    @Test fun documentedGeminiPrices() {
        assertEquals(0.0091125, TabelaPrecos.preco(Provedor.GEMINI, lite, novembro2026)!!.usdPorMinuto, 1e-12)
        assertEquals(0.018225, TabelaPrecos.preco(Provedor.GEMINI, lite, fevereiro2027)!!.usdPorMinuto, 1e-12)
        assertNull(TabelaPrecos.preco(Provedor.ELEVENLABS, null, novembro2026))
        assertNull(TabelaPrecos.preco(Provedor.VOZ_APARELHO, null, novembro2026))
    }

    /** R9: ElevenLabs em créditos (1,0 por caractere; 0,5 em Flash/Turbo), com saldo. */
    @Test fun elevenLabsCredits() {
        val multilingual = Estimates.custo(2_700, Provedor.ELEVENLABS, "eleven_multilingual_v2")
        val flash = Estimates.custo(2_700, Provedor.ELEVENLABS, "eleven_flash_v2_5")
        assertEquals(2_700, multilingual.creditos)
        assertEquals(1_350, flash.creditos)
        assertEquals(1_350, Estimates.custo(2_700, Provedor.ELEVENLABS, "eleven_turbo_v2").creditos)
        assertEquals("≈ 2.700 créditos · saldo 41.200", Estimates.custoTexto(multilingual, 41_200))
        assertEquals("≈ 2.700 créditos", Estimates.custoTexto(multilingual))
    }

    /** Exemplo do fluxo 9.2: PDF de 25.000 caracteres ≈ 28 min. */
    @Test fun flowExample() {
        assertEquals(28, Estimates.minutos(25_000))
    }

    /** R10: gasto do trecho no ponto médio da faixa, sem arredondar minutos; voz do aparelho sem gasto. */
    @Test fun chunkSpend() {
        val perMinute = TabelaPrecos.preco(Provedor.GEMINI, lite, novembro2026)!!
        val spend = Estimates.gastoDoTrecho(900, Provedor.GEMINI, lite, novembro2026)
        assertEquals(perMinute.usdPorMinuto * 1.05, spend.usd!!, 1e-9)
        assertNull(Estimates.gastoDoTrecho(900, Provedor.VOZ_APARELHO, null).usd)
        assertEquals(450, Estimates.gastoDoTrecho(900, Provedor.ELEVENLABS, "eleven_flash_v2_5").creditos)
    }

    /** Faixa: mínimo nunca abaixo de 0,01; valor único mostra um número só. */
    @Test fun rangeFormatting() {
        assertEquals("~US$ 0,01", Estimates.faixaTexto(CostEstimate(0.001, 0.004, null, null, null)))
        assertEquals("~US$ 0,03–0,05", Estimates.faixaTexto(CostEstimate(0.031, 0.041, null, null, null)))
    }

    /** Números em pt-BR: vírgula decimal e ponto de milhar. */
    @Test fun ptBrFormatting() {
        assertEquals("0,10", Estimates.centavos(0.1))
        assertEquals("1.234,50", Estimates.centavos(1234.5))
        assertEquals("0,15", Estimates.centavos(0.15))
        assertEquals("41.200", Estimates.inteiro(41_200))
        assertEquals("1.000.000", Estimates.inteiro(1_000_000))
        assertEquals("999", Estimates.inteiro(999))
    }

    /** R15: exportar só com geração concluída e provedor pago. */
    @Test fun exportPolicy() {
        assertFalse(AudioExportPolicy.canExport(StatusGeracao.CONCLUIDA, Provedor.VOZ_APARELHO))
        assertTrue(AudioExportPolicy.canExport(StatusGeracao.CONCLUIDA, Provedor.GEMINI))
        assertFalse(AudioExportPolicy.canExport(StatusGeracao.GERANDO, Provedor.ELEVENLABS))
        assertFalse(AudioExportPolicy.canExport(null, null))
        val generation = GeracaoAudio(id = "g", itemId = "i", provedor = Provedor.ELEVENLABS, vozId = "v", vozNome = "V",
            status = StatusGeracao.CONCLUIDA, totalTrechos = 1, iniciadaEm = 0)
        assertTrue(AudioExportPolicy.canExport(generation))
        assertFalse(AudioExportPolicy.canExport(null as GeracaoAudio?))
    }
}
