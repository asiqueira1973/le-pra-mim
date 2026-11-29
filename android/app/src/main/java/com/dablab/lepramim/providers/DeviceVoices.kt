package com.dablab.lepramim.providers

import android.content.Context
import android.speech.tts.TextToSpeech
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.VoiceSelection
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import android.speech.tts.Voice as TtsVoice

/**
 * Acesso ao motor `TextToSpeech` do sistema. [create] espera o `onInit`; [shared] mantém um
 * motor do app para gravar trechos (a voz do aparelho), reaproveitado entre gerações.
 */
object TtsEngine {
    /** Tempo máximo para o motor responder ao `onInit`. */
    private const val INIT_TIMEOUT_MS = 15_000L
    @Volatile private var sharedEngine: TextToSpeech? = null
    private val lock = kotlinx.coroutines.sync.Mutex()

    /**
     * Cria um `TextToSpeech` e espera ele ficar pronto.
     * @throws ProviderError.Instavel se o motor não iniciar (R8: conta como instabilidade).
     */
    suspend fun create(context: Context, listener: android.speech.tts.UtteranceProgressListener? = null): TextToSpeech =
        withContext(Dispatchers.Main) {
            try {
                withTimeout(INIT_TIMEOUT_MS) {
                    suspendCancellableCoroutine { cont ->
                        var engine: TextToSpeech? = null
                        engine = TextToSpeech(context.applicationContext) { status ->
                            val tts = engine
                            if (status == TextToSpeech.SUCCESS && tts != null) {
                                listener?.let(tts::setOnUtteranceProgressListener)
                                if (cont.isActive) cont.resume(tts) else tts.shutdown()
                            } else {
                                tts?.shutdown()
                                if (cont.isActive) cont.resumeWithException(ProviderError.Instavel)
                            }
                        }
                        cont.invokeOnCancellation { engine?.shutdown() }
                    }
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                throw ProviderError.Instavel
            }
        }

    /** O motor compartilhado do app (criado na primeira vez, com o ouvinte do [DeviceSpeechProvider]). */
    suspend fun shared(context: Context): TextToSpeech {
        sharedEngine?.let { return it }
        lock.lock()
        try {
            sharedEngine?.let { return it }
            return create(context, DeviceSpeechProvider.listener).also { sharedEngine = it }
        } finally {
            lock.unlock()
        }
    }

    /** Descarta o motor compartilhado (motor caiu ou mudou). */
    fun resetShared() {
        sharedEngine?.let { runCatching { it.shutdown() } }
        sharedEngine = null
    }
}

/**
 * Vozes do aparelho (equivale ao `IphoneVoices`): `TextToSpeech.getVoices()` filtradas pelo idioma
 * do item e agrupadas por qualidade (critério 8.4, T16). Só vozes offline e instaladas — a voz
 * grátis nunca manda o texto para lugar nenhum (princípio 3).
 */
object DeviceVoices {
    /** Uma voz instalada, só com o que as telas precisam (testável sem o sistema). `id` = `Voice.name`. */
    data class Info(val id: String, val name: String, val language: String, val quality: Quality)

    /** Qualidade, na ordem da T16 (melhor primeiro). */
    enum class Quality(val title: String) { PREMIUM("Premium"), APRIMORADA("Aprimorada"), PADRAO("Padrão") }

    /** Texto da dica D1 (seção 15, adaptada ao Android). */
    const val DOWNLOAD_TIP = "Para vozes mais naturais, instale ou atualize as vozes em Configurações > Acessibilidade > " +
        "Saída de conversão de texto em voz > Português (Brasil)."

    private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

    /** Vozes offline instaladas que falam o idioma (nulo = pt-BR, R22). */
    suspend fun voices(context: Context, language: String?): List<Info> {
        val tts = TtsEngine.create(context)
        try {
            return filter(infos(tts.voices.orEmpty()), language)
        } finally {
            tts.shutdown()
        }
    }

    /** A voz de melhor qualidade para o idioma, ou nula se não houver nenhuma. */
    suspend fun best(context: Context, language: String?): Info? = best(voices(context, language))

    /** Melhor qualidade da lista (premium > aprimorada > padrão; empate, a primeira por nome). */
    fun best(voices: List<Info>): Info? = voices.sortedWith(compareBy({ it.quality.ordinal }, { it.name })).firstOrNull()

    /**
     * Voz do aparelho padrão para o idioma (equivale a `VoiceSelection.iphoneDefault`): a melhor
     * instalada; sem nenhuma, id `pt-BR` e o nome do provedor.
     */
    suspend fun defaultSelection(context: Context, language: String?): VoiceSelection {
        val voice = runCatching { best(context, language) }.getOrNull()
        return VoiceSelection.of(Provedor.VOZ_APARELHO, null, voice?.id ?: "pt-BR", voice?.name ?: Provedor.VOZ_APARELHO.displayName)
    }

    /**
     * Filtra pelo idioma (R22). Com região (`pt-PT`), só as vozes daquela região, se houver; sem
     * região, mesmo prefixo BCP-47, e para português (ou nulo) prefere as vozes do Brasil.
     */
    fun filter(voices: List<Info>, language: String?): List<Info> {
        val code = (language ?: "pt-BR").lowercase()
        val prefix = code.split('-').first()
        val matching = voices.filter { it.language.lowercase().startsWith(prefix) }
        if (code.contains('-')) {
            val exact = matching.filter { it.language.lowercase() == code }
            if (exact.isNotEmpty()) return exact
        }
        val brazil = matching.filter { it.language == "pt-BR" }
        return if (prefix == "pt" && brazil.isNotEmpty()) brazil else matching
    }

    /** Agrupa por qualidade, melhor primeiro, só grupos não vazios; dentro do grupo, por nome (T16). */
    fun grouped(v: List<Info>): List<Pair<Quality, List<Info>>> =
        Quality.entries.mapNotNull { q -> v.filter { it.quality == q }.sortedBy { it.name }.takeIf { it.isNotEmpty() }?.let { q to it } }

    /** Dica D1: só há vozes de qualidade padrão (ou nenhuma) e o item é em português (nulo = pt-BR). */
    fun needsDownloadTip(v: List<Info>, language: String?): Boolean =
        (language ?: "pt").lowercase().startsWith("pt") && v.all { it.quality == Quality.PADRAO }

    /** Qualidade da voz do sistema: muito alta → Premium; alta → Aprimorada; resto → Padrão. */
    fun quality(systemQuality: Int): Quality = when {
        systemQuality >= TtsVoice.QUALITY_VERY_HIGH -> Quality.PREMIUM
        systemQuality >= TtsVoice.QUALITY_HIGH -> Quality.APRIMORADA
        else -> Quality.PADRAO
    }

    /** A voz pode ser usada sem rede e está instalada (princípio 3). */
    fun isOfflineInstalled(voice: TtsVoice): Boolean =
        !voice.isNetworkConnectionRequired &&
            voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true

    /** Converte as vozes do sistema em [Info], só as offline instaladas, com nome amigável. */
    fun infos(system: Collection<TtsVoice>): List<Info> {
        val usable = system.filter(::isOfflineInstalled)
        return friendlyNames(usable.map { Triple(it.name, it.locale.toLanguageTag(), quality(it.quality)) })
    }

    /**
     * Dá nome amigável às vozes (os nomes do Android são técnicos, como `pt-br-x-afs-local`):
     * "Voz 1", "Voz 2" para pt-BR (o idioma padrão, R22) e "Inglês (Estados Unidos) · voz 1" nos
     * outros idiomas, numeradas por idioma na ordem do nome técnico.
     */
    fun friendlyNames(raw: List<Triple<String, String, Quality>>): List<Info> =
        raw.groupBy { it.second }.flatMap { (tag, group) ->
            val label = Locale.forLanguageTag(tag).getDisplayName(PT_BR).replaceFirstChar { it.titlecase(PT_BR) }
            group.sortedBy { it.first }.mapIndexed { i, (id, language, q) -> Info(id, if (tag.equals("pt-BR", true)) "Voz ${i + 1}" else "$label · voz ${i + 1}", language, q) }
        }
}
