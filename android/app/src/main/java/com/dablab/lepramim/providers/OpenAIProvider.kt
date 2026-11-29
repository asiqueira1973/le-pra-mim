package com.dablab.lepramim.providers

import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.generation.chunkLimit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Texto de um campo JSON, ou nulo se ausente/`null`/não for texto. */
internal fun JSONObject.stringOrNull(name: String): String? =
    if (!has(name) || isNull(name)) null else (opt(name) as? String)

/** Lê um objeto JSON; corpo ilegível vira [ProviderError.RespostaInvalida]. */
internal fun parseJsonObject(body: ByteArray): JSONObject =
    runCatching { JSONObject(String(body, Charsets.UTF_8)) }.getOrNull() ?: throw ProviderError.RespostaInvalida

/**
 * As 13 vozes do endpoint de fala da OpenAI, conferidas na documentação em 27/11/2026 (a API
 * não lista vozes). Padrão `marin` (R16).
 */
object OpenAIVoices {
    /** Voz padrão (R16). */
    const val DEFAULT_VOICE = "marin"

    /** Nomes na ordem da documentação. */
    val all = listOf("alloy", "ash", "ballad", "coral", "echo", "fable", "nova", "onyx", "sage", "shimmer", "verse",
        "marin", "cedar")

    /** As vozes como [Voice], com o nome capitalizado. */
    val voices: List<Voice> get() = all.map { Voice(it, it.replaceFirstChar { c -> c.uppercase() }) }
}

/**
 * Chamadas de configuração à API da OpenAI (seções 13.1 e 13.4). Chave só no header
 * `Authorization: Bearer` (seção 20.2).
 */
class OpenAIClient(transport: HttpTransport = UrlConnectionTransport) {
    val http = ProviderHttp(Provedor.OPENAI, HOST, transport)

    /** Valida a chave com `GET /v1/models` (tabela 13.4). */
    suspend fun validateKey(secret: String) { models(secret) }

    /** Modelos aceitos pelo `/v1/audio/speech`: os ids com `tts` (P1), em ordem alfabética. */
    suspend fun listModels(secret: String): List<VoiceModel> = modelsFromResponse(models(secret))

    /** Todos os ids de `GET /v1/models` (corpo bruto). */
    private suspend fun models(secret: String): ByteArray =
        http.send(path = "/v1/models", authHeader = AUTH_HEADER, secret = secret, authPrefix = AUTH_PREFIX).body

    companion object {
        /** Host oficial (seção 4). */
        const val HOST = "api.openai.com"
        const val AUTH_HEADER = "Authorization"
        const val AUTH_PREFIX = "Bearer "
        /** Modelo padrão (P1, decisão de 27/11/2026). */
        const val DEFAULT_MODEL_ID = "gpt-4o-mini-tts"

        /** Lê `{"data":[{"id":…}]}` e fica com os ids que contêm `tts`, em ordem alfabética (P1). */
        fun modelsFromResponse(body: ByteArray): List<VoiceModel> {
            val items = parseJsonObject(body).optJSONArray("data") ?: throw ProviderError.RespostaInvalida
            return (0 until items.length())
                .mapNotNull { items.optJSONObject(it)?.stringOrNull("id") }
                .filter { it.lowercase().contains("tts") }
                .sorted()
                .map { VoiceModel(it, it) }
        }

        /** Modelo padrão: `gpt-4o-mini-tts` se existir; senão o primeiro (R16). */
        fun defaultModel(models: List<VoiceModel>): VoiceModel? = models.firstOrNull { it.id == DEFAULT_MODEL_ID } ?: models.firstOrNull()
    }
}

/**
 * Provedor OpenAI (seção 13.1): `POST /v1/audio/speech` com `response_format: aac` (R17). O AAC
 * recebido (ADTS) é regravado como `.m4a` AAC 64 kbps mono. Não repete por conta própria: quem
 * chama aplica a `RetryPolicy` (R8).
 */
class OpenAIProvider(
    private val client: OpenAIClient,
    private val secret: String,
) : SpeechProvider {
    override val id = Provedor.OPENAI
    override val chunkLimit = Provedor.OPENAI.chunkLimit

    /** Gera o trecho e grava `<saída>.m4a` (R17). Lança [ProviderError]. */
    override suspend fun synthesize(text: String, context: SynthesisContext): SynthesizedAudio {
        val body = requestBody(text, context.model ?: OpenAIClient.DEFAULT_MODEL_ID, context.voiceId, context.styleInstructions)
        val response = client.http.send(
            "POST", "/v1/audio/speech", OpenAIClient.AUTH_HEADER, secret, OpenAIClient.AUTH_PREFIX,
            body.toString().toByteArray(Charsets.UTF_8),
        )
        if (response.body.isEmpty()) throw ProviderError.Instavel
        return withContext(Dispatchers.IO) { remux(response.body, context.outputWithoutExtension) }
    }

    companion object {
        /** Corpo da requisição (seção 13.1); `instructions` só se houver estilo (T15). */
        fun requestBody(text: String, model: String, voice: String, style: String): JSONObject = JSONObject().apply {
            put("model", model)
            put("input", text)
            put("voice", voice)
            put("response_format", "aac")
            val trimmed = style.trim()
            if (trimmed.isNotEmpty()) put("instructions", trimmed)
        }

        /**
         * Grava o ADTS recebido em `<saída>.aac`, regrava como `<saída>.m4a` e apaga o `.aac`.
         * @throws ProviderError.Instavel se não houver áudio legível (R8).
         */
        internal fun remux(aac: ByteArray, outputWithoutExtension: File): SynthesizedAudio {
            val raw = File(outputWithoutExtension.path + ".aac")
            val out = File(outputWithoutExtension.path + "." + FormatoAudio.M4A.raw)
            try {
                out.parentFile?.mkdirs()
                raw.writeBytes(aac)
                val duration = AudioCodec.transcodeToM4a(raw, out)
                if (duration <= 0) throw ProviderError.Instavel
                return SynthesizedAudio(out, FormatoAudio.M4A, duration)
            } catch (e: ProviderError) {
                out.delete()
                throw e
            } catch (e: Exception) {
                out.delete()
                throw ProviderError.Instavel
            } finally {
                raw.delete()
            }
        }
    }
}
