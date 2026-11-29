package com.dablab.lepramim.providers

import android.content.Context
import com.dablab.lepramim.data.Provedor
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Modelos e vozes de um provedor, com a data (epoch millis) em que vieram da API (R16), e o
 * saldo da ElevenLabs no momento da consulta. Nunca contém a chave (seção 20.2).
 */
@Serializable
data class ProviderCatalogData(
    val models: List<VoiceModel>,
    val voices: List<Voice>,
    val savedAt: Long,
    val creditsRemaining: Int? = null,
    val creditsLimit: Int? = null,
) {
    /** Saldo da ElevenLabs, se conhecido. */
    val credits: ElevenLabsCredits?
        get() = if (creditsRemaining != null && creditsLimit != null) {
            ElevenLabsCredits(used = creditsLimit - creditsRemaining, limit = creditsLimit)
        } else null
}

/** Resultado de [ProviderCatalog.resolve]: `isOffline` quando veio do cache porque a API não respondeu. */
data class CatalogResult(val data: ProviderCatalogData, val isOffline: Boolean)

/**
 * Cache de 24 h por provedor em `filesDir/Catalog/<provedor>.json` (R16). O arquivo só tem
 * modelos, vozes, data e saldo — nunca a chave.
 */
class ProviderCatalog(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {
    /** Pasta `Catalog/` do app. */
    constructor(context: Context) : this(File(context.filesDir, "Catalog"))

    private val json = Json { ignoreUnknownKeys = true }

    /** O que está salvo para o provedor, se houver. */
    fun load(p: Provedor): ProviderCatalogData? =
        runCatching { json.decodeFromString<ProviderCatalogData>(file(p).readText()) }.getOrNull()

    /** O cache tem menos de 24 h (R16). */
    fun isFresh(d: ProviderCatalogData): Boolean = now() - d.savedAt < MAX_AGE_MS

    /** Grava o catálogo em JSON (troca atômica). */
    fun save(p: Provedor, d: ProviderCatalogData) {
        dir.mkdirs()
        val tmp = File(dir, "${p.raw}.json.tmp")
        tmp.writeText(json.encodeToString(d))
        if (!tmp.renameTo(file(p))) {
            file(p).delete()
            tmp.renameTo(file(p))
        }
    }

    /** Apaga o cache do provedor (ao remover a chave). */
    fun clear(p: Provedor) { file(p).delete() }

    /**
     * Devolve o catálogo: do cache se tiver menos de 24 h (e não for pedido para atualizar);
     * senão busca e salva. Se a busca falhar sem rede ou por instabilidade e houver cache,
     * devolve o cache marcado como offline ("Lista salva em <data>", critério 8.5).
     * @param fetch busca na API; recebe o instante de agora para carimbar.
     * @throws ProviderError o erro da busca sem cache (ou chave recusada, que nunca cai no cache).
     */
    suspend fun resolve(p: Provedor, forceRefresh: Boolean = false, fetch: suspend (Long) -> ProviderCatalogData): CatalogResult {
        val cached = load(p)
        if (!forceRefresh && cached != null && isFresh(cached)) return CatalogResult(cached, isOffline = false)
        return try {
            val fresh = fetch(now())
            save(p, fresh)
            CatalogResult(fresh, isOffline = false)
        } catch (e: ProviderError) {
            if ((e === ProviderError.SemConexao || e === ProviderError.Instavel) && cached != null) {
                CatalogResult(cached, isOffline = true)
            } else throw e
        }
    }

    private fun file(p: Provedor) = File(dir, "${p.raw}.json")

    companion object {
        /** Validade do cache (R16). */
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
    }
}

/**
 * Catálogo e validação dos provedores (T13/T14, R16, tabela 13.4). [transport] só muda nos testes.
 */
object ProviderDirectory {
    /** Transporte HTTP usado pelos clientes (testes trocam por um falso). */
    @Volatile var transport: HttpTransport = UrlConnectionTransport

    /**
     * Valida a chave com a chamada da tabela 13.4.
     * @throws ProviderError.ChaveRecusada (E7) se recusada; outros [ProviderError] conforme a resposta.
     */
    suspend fun validate(p: Provedor, key: String) {
        when (p) {
            Provedor.GEMINI -> GeminiClient(transport).validateKey(key)
            Provedor.ELEVENLABS -> ElevenLabsClient(transport).checkKey(key)
            Provedor.OPENAI -> OpenAIClient(transport).validateKey(key)
            Provedor.VOZ_APARELHO -> Unit
        }
    }

    /** Busca modelos e vozes (e o saldo, na ElevenLabs), carimbando a data (R16). */
    suspend fun fetchCatalog(p: Provedor, key: String): ProviderCatalogData = fetchCatalog(p, key, System.currentTimeMillis())

    /** Igual a [fetchCatalog], com o instante informado (para [ProviderCatalog.resolve]). */
    suspend fun fetchCatalog(p: Provedor, key: String, at: Long): ProviderCatalogData = when (p) {
        Provedor.GEMINI -> ProviderCatalogData(GeminiClient(transport).listModels(key), GeminiVoices.voices, at)
        Provedor.OPENAI -> ProviderCatalogData(OpenAIClient(transport).listModels(key), OpenAIVoices.voices, at)
        Provedor.ELEVENLABS -> coroutineScope {
            val client = ElevenLabsClient(transport)
            val models = async { client.listModels(key) }
            val voices = async { client.listVoices(key) }
            val credits = async { client.checkKey(key) }
            val c = credits.await()
            ProviderCatalogData(models.await(), voices.await(), at, c?.remaining, c?.limit)
        }
        Provedor.VOZ_APARELHO -> ProviderCatalogData(emptyList(), emptyList(), at)
    }

    /** Id do modelo padrão de cada provedor (R16); nulo sem modelos. */
    fun defaultModel(p: Provedor, models: List<VoiceModel>): String? = when (p) {
        Provedor.GEMINI -> GeminiClient.defaultModel(models)
        Provedor.ELEVENLABS -> ElevenLabsClient.defaultModel(models)
        Provedor.OPENAI -> OpenAIClient.defaultModel(models)
        Provedor.VOZ_APARELHO -> models.firstOrNull()
    }?.id

    /** Voz padrão (R16): Gemini `Kore`; OpenAI `marin`; ElevenLabs a primeira da conta. */
    fun defaultVoice(p: Provedor, voices: List<Voice>): Voice? = when (p) {
        Provedor.GEMINI -> voices.firstOrNull { it.id == GeminiVoices.DEFAULT_VOICE } ?: voices.firstOrNull()
        Provedor.OPENAI -> voices.firstOrNull { it.id == OpenAIVoices.DEFAULT_VOICE } ?: voices.firstOrNull()
        Provedor.ELEVENLABS, Provedor.VOZ_APARELHO -> voices.firstOrNull()
    }

    /** Página oficial "Obter uma chave" (T13, tabela 6.1). */
    fun keyPageUrl(p: Provedor): String = when (p) {
        Provedor.GEMINI -> "https://aistudio.google.com/apikey"
        Provedor.ELEVENLABS -> "https://elevenlabs.io/app/settings/api-keys"
        Provedor.OPENAI -> "https://platform.openai.com/api-keys"
        Provedor.VOZ_APARELHO -> ""
    }
}
