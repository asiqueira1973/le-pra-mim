package com.dablab.lepramim.providers

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.Estimates
import java.time.LocalDate
import java.time.ZoneOffset

/** Preço de referência de um modelo por minuto de áudio, numa vigência (R9). */
data class PrecoModelo(
    /** Trecho que identifica o modelo no ID (ex.: `flash-lite-tts`). */
    val padraoModelo: String,
    /** US$ por minuto de áudio a 1×. */
    val usdPorMinuto: Double,
    /** Início da vigência (meia-noite UTC, epoch millis). */
    val vigenteDesde: Long,
)

/**
 * Tabela de preços de referência dos provedores pagos (R9). Atualizada a cada release (RK8,
 * P3); como atualizar: seção 7 do DOCUMENTACAO-TECNICA.md. Fontes, consultadas em 27/11/2026:
 * preços da Gemini API (ai.google.dev/gemini-api/docs/pricing; 25 tokens de áudio por segundo)
 * e a estimativa por minuto do gpt-4o-mini-tts nos documentos da OpenAI. Port literal do iOS.
 */
object TabelaPrecos {
    /** Caracteres por token de texto usados para estimar a entrada (≈ 4 em pt-BR). */
    const val CARACTERES_POR_TOKEN = 4.0
    /** Tokens de áudio por minuto no Gemini (25 por segundo). */
    const val TOKENS_AUDIO_GEMINI_POR_MINUTO = 1_500.0

    /** Custo por minuto do Gemini a partir dos preços por 1M de tokens de áudio e de texto (900 caracteres/min, R6). */
    fun geminiPorMinuto(audioPorMilhao: Double, textoPorMilhao: Double): Double {
        val audio = TOKENS_AUDIO_GEMINI_POR_MINUTO * audioPorMilhao / 1_000_000
        val texto = (Estimates.CARACTERES_POR_MINUTO / CARACTERES_POR_TOKEN) * textoPorMilhao / 1_000_000
        return audio + texto
    }

    /** Data em UTC, meia-noite (epoch millis). */
    fun date(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** Quando a tabela foi conferida nas páginas oficiais (nota CU2). */
    val consultadaEm: Long = date(2026, 11, 27)

    private val inicio = date(2026, 1, 1)
    private val janeiro2027 = date(2027, 1, 1)

    /** Preços do Gemini por modelo e vigência; o padrão mais específico vem primeiro. */
    val gemini: List<PrecoModelo> = listOf(
        PrecoModelo("3.8-flash-lite-tts", geminiPorMinuto(6.0, 0.5), inicio),
        PrecoModelo("3.8-flash-lite-tts", geminiPorMinuto(12.0, 1.0), janeiro2027),
        PrecoModelo("3.8-flash-tts", geminiPorMinuto(9.0, 0.5), inicio),
        PrecoModelo("3.8-flash-tts", geminiPorMinuto(18.0, 1.0), janeiro2027),
        PrecoModelo("3.1-flash-tts", geminiPorMinuto(20.0, 1.0), inicio),
        PrecoModelo("2.5-flash-preview-tts", geminiPorMinuto(10.0, 0.5), inicio),
    )

    /** Preços da OpenAI (estimativa publicada de US$ 0,015/min do gpt-4o-mini-tts). */
    val openai: List<PrecoModelo> = listOf(PrecoModelo("gpt-4o-mini-tts", 0.015, inicio))

    /** Multiplicador de créditos da ElevenLabs por caractere (R9): 0,5 em Flash/Turbo, 1,0 nos demais. */
    fun multiplicadorCreditos(modelo: String?): Double {
        val id = (modelo ?: "").lowercase()
        return if (id.contains("flash") || id.contains("turbo")) 0.5 else 1.0
    }

    /**
     * Preço vigente por minuto para o provedor e o modelo na data. Modelo fora da tabela usa o
     * maior preço vigente do provedor (estimativa conservadora).
     * @return nulo para provedor sem preço em US$ (voz do aparelho, ElevenLabs).
     */
    fun preco(provedor: Provedor, modelo: String?, em: Long): PrecoModelo? {
        val tabela = when (provedor) {
            Provedor.GEMINI -> gemini
            Provedor.OPENAI -> openai
            Provedor.VOZ_APARELHO, Provedor.ELEVENLABS -> return null
        }
        val vigentes = vigentesPorPadrao(tabela, em)
        val id = (modelo ?: "").lowercase()
        vigentes.firstOrNull { id.contains(it.padraoModelo) }?.let { return it }
        return vigentes.maxByOrNull { it.usdPorMinuto }
    }

    /** Para cada padrão de modelo, o preço com a vigência mais recente que já começou. */
    private fun vigentesPorPadrao(tabela: List<PrecoModelo>, em: Long): List<PrecoModelo> {
        val escolhido = LinkedHashMap<String, PrecoModelo>()
        for (preco in tabela) {
            if (preco.vigenteDesde > em) continue
            val atual = escolhido[preco.padraoModelo]
            if (atual == null || atual.vigenteDesde <= preco.vigenteDesde) escolhido[preco.padraoModelo] = preco
        }
        return escolhido.values.toList()
    }
}
