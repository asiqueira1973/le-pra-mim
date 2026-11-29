package com.dablab.lepramim.domain

import android.content.Context
import android.content.SharedPreferences
import com.dablab.lepramim.data.Provedor
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Provedor, modelo e voz escolhidos para gerar um áudio (T5, T6). `modelo` nulo na voz do aparelho. */
@Serializable
data class VoiceSelection(
    val provedor: String,
    val modelo: String? = null,
    val vozId: String,
    val vozNome: String,
) {
    val provider: Provedor get() = Provedor.of(provedor)

    /** Texto da linha "Voz" da T5: "Kore · Google Gemini". */
    val displayText: String get() = "$vozNome · ${provider.displayName}"

    companion object {
        fun of(p: Provedor, modelo: String?, vozId: String, vozNome: String) = VoiceSelection(p.raw, modelo, vozId, vozNome)
    }
}

/** Escolhas de um provedor pago: modelo, voz e ajustes avançados (T13, T15). */
@Serializable
data class ProviderConfig(
    val modelID: String? = null,
    val voiceID: String? = null,
    val voiceName: String? = null,
    /** Instruções de estilo (OpenAI e Gemini, T15). */
    val styleInstructions: String = "",
    /** Estabilidade e similaridade da ElevenLabs (T15). */
    val stability: Double = DEFAULT_STABILITY,
    val similarity: Double = DEFAULT_SIMILARITY,
) {
    /** "Restaurar padrão" (T15). */
    fun restoreAdvancedDefaults() = copy(styleInstructions = "", stability = DEFAULT_STABILITY, similarity = DEFAULT_SIMILARITY)

    companion object {
        const val DEFAULT_STABILITY = 0.5
        const val DEFAULT_SIMILARITY = 0.75
    }
}

/** Aparência do app (T12). */
enum class Appearance(val raw: String, val title: String) {
    SISTEMA("sistema", "Sistema"), CLARO("claro", "Claro"), ESCURO("escuro", "Escuro")
}

/**
 * Preferências do app (equivalente ao UserDefaults do App Group no iOS). Chaves de API nunca
 * entram aqui: só no KeyStore (seção 20.2). Este arquivo fica fora do backup (data_extraction_rules).
 */
class Preferences(private val sp: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("lepramim", Context.MODE_PRIVATE))

    private val json = Json { ignoreUnknownKeys = true }

    /** Voz padrão (Ajustes > Voz). Nula = voz do aparelho. R26: "Criar áudio" grava a voz usada. */
    var defaultVoice: VoiceSelection?
        get() = sp.getString("vozPadrao", null)?.let { runCatching { json.decodeFromString<VoiceSelection>(it) }.getOrNull() }
        set(v) = sp.edit().apply { if (v == null) remove("vozPadrao") else putString("vozPadrao", json.encodeToString(v)) }.apply()

    var appearance: Appearance
        get() = Appearance.entries.firstOrNull { it.raw == sp.getString("aparencia", null) } ?: Appearance.SISTEMA
        set(v) = sp.edit().putString("aparencia", v.raw).apply()

    /** Velocidade padrão do player (T12); valor fora da lista vira 1. */
    var defaultRate: Double
        get() = sp.getFloat("velocidadePadrao", 1f).toDouble().let { r -> RATES.firstOrNull { it == r } ?: 1.0 }
        set(v) = sp.edit().putFloat("velocidadePadrao", v.toFloat()).apply()

    /** Último item aberto no player (volta ao mini player na abertura). */
    var lastPlayedItemId: String?
        get() = sp.getString("ultimoItemTocado", null)
        set(v) = sp.edit().apply { if (v == null) remove("ultimoItemTocado") else putString("ultimoItemTocado", v) }.apply()

    /** Apresentação (T1) já vista. */
    var onboardingSeen: Boolean
        get() = sp.getBoolean("boasVindasVistas", false)
        set(v) = sp.edit().putBoolean("boasVindasVistas", v).apply()

    /** Já pediu a permissão de notificação (N1) uma vez. */
    var notificationAsked: Boolean
        get() = sp.getBoolean("notificacaoPedida", false)
        set(v) = sp.edit().putBoolean("notificacaoPedida", v).apply()

    /** Modelo, voz e ajustes do provedor. */
    fun config(p: Provedor): ProviderConfig =
        sp.getString("configProvedor.${p.raw}", null)?.let { runCatching { json.decodeFromString<ProviderConfig>(it) }.getOrNull() }
            ?: ProviderConfig()

    fun setConfig(c: ProviderConfig, p: Provedor) = sp.edit().putString("configProvedor.${p.raw}", json.encodeToString(c)).apply()

    /** Lista de strings genérica (selo Novo, Ouvir hoje). */
    fun stringList(key: String): List<String> =
        sp.getString(key, null)?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() } ?: emptyList()

    fun setStringList(key: String, list: List<String>) = sp.edit().putString(key, json.encodeToString(list)).apply()

    /** Mapa genérico string→string (ReplacementRegistry). */
    fun stringMap(key: String): Map<String, String> =
        sp.getString(key, null)?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() } ?: emptyMap()

    fun setStringMap(key: String, map: Map<String, String>) = sp.edit().putString(key, json.encodeToString(map)).commit()

    companion object {
        /** Velocidades do player (T10/T12). */
        val RATES = listOf(0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
    }
}

/** Limites de texto da R2. */
object TextLimits {
    const val MINIMUM_USEFUL_CHARACTERS = 1
    const val SHORT_LINK_WARNING = 300
    const val LONG_TEXT_COST_WARNING = 30_000
    const val MAXIMUM_CHARACTERS = 200_000
}

/** Chaves de funcionalidade do v1. OpenAI ligada (P1); desligar se /v1/audio/speech sair do ar. */
object FeatureFlags {
    const val OPENAI_ENABLED = true
}
