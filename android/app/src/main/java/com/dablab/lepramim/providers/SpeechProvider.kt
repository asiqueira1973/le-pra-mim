package com.dablab.lepramim.providers

import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.Provedor
import java.io.File
import kotlinx.serialization.Serializable

/** Um modelo de voz de um provedor (ex.: `gemini-3.8-flash-lite-tts`). */
@Serializable data class VoiceModel(val id: String, val name: String)

/** Uma voz de um provedor. `language` BCP-47 quando o provedor informa. */
@Serializable data class Voice(val id: String, val name: String, val language: String? = null)

/** O que o provedor precisa para gerar um trecho. */
data class SynthesisContext(
    val voiceId: String,
    /** Nulo para a voz do aparelho. */
    val model: String?,
    /** Idioma do item (R22); nulo = pt-BR. */
    val language: String?,
    /** Texto do trecho anterior e do seguinte (R19). */
    val previousText: String?,
    val nextText: String?,
    /** Arquivo a gravar, SEM extensão: o provedor acrescenta a do formato. */
    val outputWithoutExtension: File,
    /** Instruções de estilo (T15; OpenAI/Gemini). */
    val styleInstructions: String = "",
    /** ElevenLabs (T15). */
    val stability: Double = 0.5,
    val similarity: Double = 0.75,
)

/** Áudio gerado de um trecho: arquivo gravado, formato e duração lida dele. */
data class SynthesizedAudio(val file: File, val format: FormatoAudio, val durationSeconds: Double)

/** Erros de provedor (tabela 6.2 da doc técnica). */
sealed class ProviderError(msg: String) : Exception(msg) {
    /** 401/403 ou sem chave → E7, sem repetir. */
    data class ChaveRecusada(val provedor: Provedor) : ProviderError("chave recusada")
    /** Conta sem saldo/cota (402, insufficient_quota, quota_exceeded, cota zero) → E13, sem repetir. */
    data class SemSaldo(val provedor: Provedor) : ProviderError("sem saldo")
    /** 429 → repete (R8). */
    data class Limite(val retryAfter: Double?) : ProviderError("limite")
    /** 5xx, timeout, transporte, resposta sem áudio → repete (R8). */
    object Instavel : ProviderError("instavel")
    /** 400 → E9, sem repetir. */
    object TextoRecusado : ProviderError("texto recusado")
    /** Sem internet → E1, sem repetir. */
    object SemConexao : ProviderError("sem conexao")
    /** Outro status / redirecionamento → E8, sem repetir. */
    object RespostaInvalida : ProviderError("resposta invalida")
    /** 404 → E11, sem repetir. */
    object ModeloIndisponivel : ProviderError("modelo indisponivel")

    /** Repete pela R8? Só limite e instabilidade. */
    val isRetryable: Boolean get() = this is Limite || this === Instavel
}

/** Contrato que todo provedor de voz implementa (seções 4.2 e 13). */
interface SpeechProvider {
    val id: Provedor
    /** Limite de caracteres por trecho (R5). */
    val chunkLimit: Int
    /** Gera o áudio de um trecho e grava em arquivo (R17). Lança [ProviderError]. */
    suspend fun synthesize(text: String, context: SynthesisContext): SynthesizedAudio
}
