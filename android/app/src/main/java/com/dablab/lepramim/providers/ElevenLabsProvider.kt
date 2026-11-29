package com.dablab.lepramim.providers

import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.generation.chunkLimit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Saldo de créditos da conta ElevenLabs (seção 13.3). */
data class ElevenLabsCredits(
    /** Caracteres já usados no período (`character_count`). */
    val used: Int,
    /** Limite do período (`character_limit`). */
    val limit: Int,
) {
    /** Créditos que sobram. */
    val remaining: Int get() = maxOf(0, limit - used)

    /** Texto da linha da T13: "Créditos: 41.200 de 100.000". */
    val displayText: String get() = "Créditos: ${Estimates.inteiro(remaining)} de ${Estimates.inteiro(limit)}"
}

/**
 * Chamadas de configuração à API da ElevenLabs (seções 13.3 e 13.4): validação e saldo, modelos
 * e vozes da conta. Chave só no header `xi-api-key`.
 */
class ElevenLabsClient(transport: HttpTransport = UrlConnectionTransport) {
    val http = ProviderHttp(Provedor.ELEVENLABS, HOST, transport)

    /** Valida a chave e devolve o saldo com `GET /v1/user/subscription` (tabela 13.4). */
    suspend fun credits(secret: String): ElevenLabsCredits =
        decodeCredits(http.send(path = "/v1/user/subscription", authHeader = AUTH_HEADER, secret = secret).body)

    /**
     * Valida a chave e devolve o saldo, se a chave puder lê-lo. Sem a permissão "User → Read" o
     * saldo responde 401 `missing_permissions`, mas a chave é válida: aceita sem saldo (nulo).
     * @throws ProviderError.ChaveRecusada (E7) se a chave for inválida.
     */
    suspend fun checkKey(secret: String): ElevenLabsCredits? {
        val response = http.sendUnchecked(path = "/v1/user/subscription", authHeader = AUTH_HEADER, secret = secret)
        if (response.status == 401 && isMissingPermission(response.body)) return null
        ProviderHttp.errorFor(response.status, response.header("Retry-After"), response.body, Provedor.ELEVENLABS)?.let { throw it }
        return decodeCredits(response.body)
    }

    /** Modelos que fazem texto para fala (`can_do_text_to_speech = true`, R16). */
    suspend fun listModels(secret: String): List<VoiceModel> =
        parseModels(http.send(path = "/v1/models", authHeader = AUTH_HEADER, secret = secret).body)

    /** Vozes da conta (`GET /v2/voices`, paginado), inclusive as clonadas (o app não cria vozes). */
    suspend fun listVoices(secret: String): List<Voice> {
        val voices = mutableListOf<Voice>()
        var token: String? = null
        do {
            var path = "/v2/voices?page_size=100"
            token?.let { path += "&next_page_token=" + ProviderHttp.encodeQueryToken(it) }
            val page = parseVoicesPage(http.send(path = path, authHeader = AUTH_HEADER, secret = secret).body)
            voices += page.first
            token = page.second
        } while (token != null)
        return voices
    }

    companion object {
        /** Host oficial (seção 4). */
        const val HOST = "api.elevenlabs.io"
        /** Header da chave. */
        const val AUTH_HEADER = "xi-api-key"
        /** Modelo padrão (R16). */
        const val DEFAULT_MODEL_ID = "eleven_multilingual_v2"

        /** Lê `character_count`/`character_limit` de `/v1/user/subscription`. */
        fun decodeCredits(body: ByteArray): ElevenLabsCredits {
            val json = parseJsonObject(body)
            if (!json.has("character_count") || !json.has("character_limit")) throw ProviderError.RespostaInvalida
            val used = json.optInt("character_count", -1)
            val limit = json.optInt("character_limit", -1)
            if (used < 0 || limit < 0) throw ProviderError.RespostaInvalida
            return ElevenLabsCredits(used, limit)
        }

        /** O 401 veio por falta de permissão da chave (`detail.status = missing_permissions`), não por chave inválida. */
        fun isMissingPermission(body: ByteArray): Boolean = runCatching {
            JSONObject(String(body, Charsets.UTF_8)).optJSONObject("detail")?.stringOrNull("status") == "missing_permissions"
        }.getOrDefault(false)

        /** Lê `/v1/models` (lista) e fica com os que fazem texto para fala. */
        fun parseModels(body: ByteArray): List<VoiceModel> {
            val array = runCatching { JSONArray(String(body, Charsets.UTF_8)) }.getOrNull() ?: throw ProviderError.RespostaInvalida
            return (0 until array.length()).mapNotNull { i ->
                val m = array.optJSONObject(i) ?: return@mapNotNull null
                val id = m.stringOrNull("model_id") ?: throw ProviderError.RespostaInvalida
                if (m.optBoolean("can_do_text_to_speech", false)) VoiceModel(id, m.stringOrNull("name") ?: id) else null
            }
        }

        /** Uma página de `/v2/voices`: as vozes e o próximo token (nulo sem `has_more`). */
        fun parseVoicesPage(body: ByteArray): Pair<List<Voice>, String?> {
            val json = parseJsonObject(body)
            val array = json.optJSONArray("voices") ?: throw ProviderError.RespostaInvalida
            val voices = (0 until array.length()).map { i ->
                val v = array.optJSONObject(i) ?: throw ProviderError.RespostaInvalida
                Voice(v.stringOrNull("voice_id") ?: throw ProviderError.RespostaInvalida, v.stringOrNull("name") ?: throw ProviderError.RespostaInvalida)
            }
            val next = if (json.optBoolean("has_more", false)) json.stringOrNull("next_page_token") else null
            return voices to next
        }

        /** Modelo padrão: `eleven_multilingual_v2` se existir; senão o primeiro (R16). */
        fun defaultModel(models: List<VoiceModel>): VoiceModel? =
            models.firstOrNull { it.id == DEFAULT_MODEL_ID } ?: models.firstOrNull()
    }
}

/**
 * Provedor ElevenLabs (seção 13.3): MP3 44,1 kHz 128 kbps gravado como veio (R17), com
 * continuidade entre trechos (R19) e os ajustes da T15 (estabilidade/similaridade do contexto).
 */
class ElevenLabsProvider(
    private val client: ElevenLabsClient,
    private val secret: String,
) : SpeechProvider {
    override val id = Provedor.ELEVENLABS
    override val chunkLimit = Provedor.ELEVENLABS.chunkLimit

    /** Gera o trecho e grava `<saída>.mp3` (R17); a duração é lida do arquivo. */
    override suspend fun synthesize(text: String, context: SynthesisContext): SynthesizedAudio {
        val model = context.model ?: ElevenLabsClient.DEFAULT_MODEL_ID
        val body = requestBody(text, model, context.previousText, context.nextText, context.stability, context.similarity)
        val path = "/v1/text-to-speech/${ProviderHttp.encodePathSegment(context.voiceId)}?output_format=mp3_44100_128"
        val response = client.http.send(
            "POST", path, ElevenLabsClient.AUTH_HEADER, secret, body = body.toString().toByteArray(Charsets.UTF_8),
        )
        if (response.body.isEmpty()) throw ProviderError.Instavel
        val out = File(context.outputWithoutExtension.path + "." + FormatoAudio.MP3.raw)
        return withContext(Dispatchers.IO) {
            try {
                out.parentFile?.mkdirs()
                out.writeBytes(response.body)
                val duration = AudioCodec.durationSeconds(out)
                if (duration <= 0) throw ProviderError.Instavel
                SynthesizedAudio(out, FormatoAudio.MP3, duration)
            } catch (e: Exception) {
                out.delete()
                throw ProviderError.Instavel
            }
        }
    }

    companion object {
        /** Máximo de caracteres de contexto do trecho vizinho (R19). */
        const val CONTEXT_LENGTH = 500

        /** O modelo aceita `previous_text`/`next_text` (R19): todos menos a família v3. */
        fun supportsContinuity(model: String): Boolean = !model.lowercase().contains("v3")

        /** Corpo da requisição (seção 13.3) com continuidade (R19) e ajustes (T15). */
        fun requestBody(
            text: String, model: String, previous: String?, next: String?, stability: Double, similarity: Double,
        ): JSONObject = JSONObject().apply {
            put("text", text)
            put("model_id", model)
            put("voice_settings", JSONObject().put("stability", stability).put("similarity_boost", similarity))
            if (supportsContinuity(model)) {
                if (!previous.isNullOrEmpty()) put("previous_text", safeSuffix(previous, CONTEXT_LENGTH))
                if (!next.isNullOrEmpty()) put("next_text", safePrefix(next, CONTEXT_LENGTH))
            }
        }

        /** Últimos [n] caracteres sem começar no meio de um par substituto (emoji). */
        internal fun safeSuffix(s: String, n: Int): String {
            if (s.length <= n) return s
            val start = s.length - n
            return if (Character.isLowSurrogate(s[start])) s.substring(start + 1) else s.substring(start)
        }

        /** Primeiros [n] caracteres sem terminar no meio de um par substituto. */
        internal fun safePrefix(s: String, n: Int): String {
            if (s.length <= n) return s
            return if (Character.isHighSurrogate(s[n - 1])) s.substring(0, n - 1) else s.substring(0, n)
        }
    }
}
