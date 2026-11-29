package com.dablab.lepramim.domain

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.providers.TabelaPrecos
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sign

/** Custo estimado de uma geração (R9), pronto para exibir. `referencia` em epoch millis. */
data class CostEstimate(
    /** Faixa em US$ (OpenAI, Gemini); nula para voz do aparelho e ElevenLabs. */
    val usdMin: Double?,
    val usdMax: Double?,
    /** Créditos estimados (só ElevenLabs). */
    val creditos: Int?,
    /** Preço por minuto usado e a data de referência (detalhe T9). */
    val precoPorMinuto: Double?,
    val referencia: Long?,
) {
    /** A estimativa é "Grátis" (CU1). */
    val isFree: Boolean get() = usdMin == null && creditos == null

    /** Ponto médio em US$, base do `RegistroGasto` (R10). */
    val usdMedio: Double? get() = if (usdMin != null && usdMax != null) (usdMin + usdMax) / 2 else null

    companion object {
        /** Voz do aparelho: grátis (CU1). */
        val GRATIS = CostEstimate(null, null, null, null, null)
    }
}

/** Gasto de um trecho para o `RegistroGasto` (R10). */
data class ChunkCost(val usd: Double?, val creditos: Int?) {
    companion object {
        /** Sem gasto (voz do aparelho). */
        val FREE = ChunkCost(null, null)
    }
}

/** Estimativas de duração (R6) e custo (R9, R10). Port literal do `Domain/Estimates.swift`. */
object Estimates {
    /** Velocidade de referência: 900 caracteres por minuto a 1× (A6, R6). */
    const val CARACTERES_POR_MINUTO = 900.0
    /** Faixa exibida em volta do valor calculado (R9). */
    const val FATOR_MINIMO = 0.8
    const val FATOR_MAXIMO = 1.3

    private val MESES = listOf(
        "janeiro", "fevereiro", "março", "abril", "maio", "junho",
        "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
    )

    /** Duração estimada em minutos inteiros: `caracteres / 900` arredondado para cima; mínimo 1 (R6). */
    fun minutos(caracteres: Int): Int = maxOf(1, ceil(caracteres / CARACTERES_POR_MINUTO).toInt())

    /** Duração estimada em segundos, sem arredondar (barra do player até a geração concluir). */
    fun segundos(caracteres: Int): Double = caracteres / CARACTERES_POR_MINUTO * 60

    /** Texto da duração: "3 min" (R6). */
    fun duracaoTexto(caracteres: Int): String = "${minutos(caracteres)} min"

    /**
     * Custo estimado (R9): voz do aparelho grátis; OpenAI e Gemini = minutos (R6) × preço por
     * minuto da [TabelaPrecos], em faixa ×0,8 a ×1,3; ElevenLabs = caracteres × multiplicador.
     */
    fun custo(caracteres: Int, provedor: Provedor, modelo: String?, em: Long = System.currentTimeMillis()): CostEstimate =
        when (provedor) {
            Provedor.VOZ_APARELHO -> CostEstimate.GRATIS
            Provedor.ELEVENLABS -> CostEstimate(null, null, creditos(caracteres, modelo), null, null)
            Provedor.OPENAI, Provedor.GEMINI -> {
                val preco = TabelaPrecos.preco(provedor, modelo, em)
                if (preco == null) CostEstimate.GRATIS else {
                    val base = minutos(caracteres) * preco.usdPorMinuto
                    CostEstimate(
                        usdMin = base * FATOR_MINIMO, usdMax = base * FATOR_MAXIMO, creditos = null,
                        precoPorMinuto = preco.usdPorMinuto,
                        // Nota CU2: quando a tabela foi conferida, ou o início da vigência, se mais recente.
                        referencia = maxOf(preco.vigenteDesde, TabelaPrecos.consultadaEm),
                    )
                }
            }
        }

    /**
     * Gasto de um trecho (R10): mesma fórmula da R9 no ponto médio, sobre os caracteres do trecho,
     * sem arredondar os minutos (a soma dos trechos não infla o total).
     */
    fun gastoDoTrecho(caracteres: Int, provedor: Provedor, modelo: String?, em: Long = System.currentTimeMillis()): ChunkCost =
        when (provedor) {
            Provedor.VOZ_APARELHO -> ChunkCost.FREE
            Provedor.ELEVENLABS -> ChunkCost(null, creditos(caracteres, modelo))
            Provedor.OPENAI, Provedor.GEMINI -> {
                val preco = TabelaPrecos.preco(provedor, modelo, em)
                if (preco == null) ChunkCost.FREE else {
                    val minutos = caracteres / CARACTERES_POR_MINUTO
                    ChunkCost(minutos * preco.usdPorMinuto * (FATOR_MINIMO + FATOR_MAXIMO) / 2, null)
                }
            }
        }

    /**
     * Texto do custo (T5, A-CUSTO): "Grátis" (CU1), "~US$ 0,03–0,05" ou "≈ 2.700 créditos", com o
     * saldo da ElevenLabs quando conhecido ("≈ 2.700 créditos · saldo 41.200").
     */
    fun custoTexto(e: CostEstimate, saldoCreditos: Int? = null): String {
        e.creditos?.let { creditos ->
            val base = "≈ ${inteiro(creditos)} créditos"
            return if (saldoCreditos != null) "$base · saldo ${inteiro(saldoCreditos)}" else base
        }
        return faixaTexto(e) ?: "Grátis"
    }

    /**
     * Só a faixa em dólar ("~US$ 0,03–0,05"), ou nula. O mínimo arredonda para o centavo mais
     * próximo (nunca abaixo de 0,01) e o máximo para cima; faixa de um valor só mostra um número.
     */
    fun faixaTexto(e: CostEstimate): String? {
        val usdMin = e.usdMin ?: return null
        val usdMax = e.usdMax ?: return null
        val low = maxOf(0.01, roundHalfAway(usdMin * 100) / 100)
        val high = maxOf(low, ceil(usdMax * 100) / 100)
        return if (low == high) "~US$ ${centavos(low)}" else "~US$ ${centavos(low)}–${centavos(high)}"
    }

    /** Mês e ano da tabela de preços para a nota CU2 ("novembro/2026"), em UTC. */
    fun mesAno(millis: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return "${MESES[cal.get(Calendar.MONTH)]}/${cal.get(Calendar.YEAR)}"
    }

    /** Valor em dólar com 2 casas, vírgula decimal e ponto de milhar (R9): "1.234,50". */
    fun centavos(v: Double): String {
        val rounded = BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_EVEN)
        val negative = rounded.signum() < 0
        val plain = rounded.abs().toPlainString()
        val (whole, fraction) = plain.split('.').let { it[0] to it.getOrElse(1) { "00" } }
        return (if (negative) "-" else "") + group(whole) + "," + fraction
    }

    /** Inteiro com ponto de milhar ("41.200"). */
    fun inteiro(value: Int): String = (if (value < 0) "-" else "") + group(abs(value.toLong()).toString())

    /** Créditos da ElevenLabs: caracteres × multiplicador, arredondado (R9). */
    private fun creditos(caracteres: Int, modelo: String?): Int =
        roundHalfAway(caracteres * TabelaPrecos.multiplicadorCreditos(modelo)).toInt()

    /** Arredonda para o inteiro mais próximo, meio para longe do zero (como `rounded()` do Swift). */
    private fun roundHalfAway(x: Double): Double = sign(x) * floor(abs(x) + 0.5)

    /** Agrupa os dígitos de 3 em 3 com ponto. */
    private fun group(digits: String): String =
        digits.reversed().chunked(3).joinToString(".").reversed()
}
