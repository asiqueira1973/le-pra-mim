package com.dablab.lepramim.ui.settings

import android.content.Context
import android.media.MediaPlayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.ChunkCost
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.domain.ProviderConfig
import com.dablab.lepramim.domain.VoiceSelection
import com.dablab.lepramim.generation.GenerationMessages
import com.dablab.lepramim.providers.KeyStore
import com.dablab.lepramim.providers.ProviderCatalog
import com.dablab.lepramim.providers.ProviderCatalogData
import com.dablab.lepramim.providers.ProviderDirectory
import com.dablab.lepramim.providers.SpeechProviders
import com.dablab.lepramim.providers.SynthesisContext
import com.dablab.lepramim.providers.Voice
import com.dablab.lepramim.providers.VoiceSampler
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Estado e ações da tela de um provedor pago (T13, T14, T15): chave, catálogo (R16), modelo,
 * voz, amostra (R10) e ajustes avançados. Porta do ProviderSettingsModel do iOS.
 */
class ProviderSettingsModel(
    private val context: Context,
    val provedor: Provedor,
    private val prefs: Preferences,
    private val keys: KeyStore = KeyStore(context),
    private val catalog: ProviderCatalog = ProviderCatalog(context),
    private val recordSpend: suspend (Provedor, String?, Int, ChunkCost) -> Unit,
) {
    var maskedKey by mutableStateOf(keys.masked(provedor)); private set
    var snapshot by mutableStateOf<ProviderCatalogData?>(catalog.load(provedor)); private set
    var isOffline by mutableStateOf(false); private set
    var config by mutableStateOf(prefs.config(provedor)); private set
    var isBusy by mutableStateOf(false); private set
    var isGeneratingSample by mutableStateOf(false); private set
    var errorMessage by mutableStateOf<String?>(null)
    private var player: MediaPlayer? = null
    private var lastSample: File? = null

    val isConnected get() = maskedKey != null
    val statusText get() = if (isConnected) "Conectado" else "Sem chave"
    val offlineNote: String?
        get() = if (isOffline) snapshot?.savedAt?.let {
            "Lista salva em " + SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(it))
        } else null
    val creditsText get() = snapshot?.credits?.displayText
    val models get() = snapshot?.models.orEmpty()
    val voices get() = snapshot?.voices.orEmpty()

    /** Voz escolhida para o provedor, como VoiceSelection (vira padrão se o provedor for o padrão). */
    val selection: VoiceSelection?
        get() = config.voiceID?.let { VoiceSelection.of(provedor, config.modelID, it, config.voiceName ?: it) }

    /** T14 — valida a chave na API antes de gravar (13.4); recusada → E7, nada gravado. */
    suspend fun connect(secret: String): Boolean {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) return false
        isBusy = true; errorMessage = null
        try {
            ProviderDirectory.validate(provedor, trimmed)
            keys.save(provedor, trimmed)
            maskedKey = keys.masked(provedor)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            errorMessage = GenerationMessages.messageOutsideGeneration(e, provedor)
            isBusy = false
            return false
        }
        isBusy = false
        refresh(force = true)
        return true
    }

    /** C1 — remove a chave e o cache; se era o provedor padrão, volta para a voz do aparelho. */
    fun removeKey() {
        keys.delete(provedor); catalog.clear(provedor)
        maskedKey = null; snapshot = null; isOffline = false
        if (prefs.defaultVoice?.provider == provedor) prefs.defaultVoice = null
    }

    /** Carrega o catálogo (cache de 24 h, R16) e preenche modelo e voz padrão. */
    suspend fun refresh(force: Boolean = false) {
        val secret = keys.read(provedor) ?: return
        isBusy = true
        try {
            val result = catalog.resolve(provedor, force) { at -> ProviderDirectory.fetchCatalog(provedor, secret, at) }
            snapshot = result.data; isOffline = result.isOffline
            fillDefaults()
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            errorMessage = GenerationMessages.messageOutsideGeneration(e, provedor)
        } finally { isBusy = false }
    }

    /** Gera e toca a amostra S1 com o modelo, a voz e os ajustes atuais; registra o gasto (R10). */
    suspend fun generateSample() {
        val voiceId = config.voiceID ?: return
        if (isGeneratingSample) return
        isGeneratingSample = true; errorMessage = null
        try {
            val sel = VoiceSelection.of(provedor, config.modelID, voiceId, config.voiceName ?: voiceId)
            val provider = SpeechProviders.make(context, sel, keys)
            val text = VoiceSampler.SAMPLE_TEXT
            val target = File(context.cacheDir, "amostra-${provedor.raw}-${UUID.randomUUID()}")
            val audio = provider.synthesize(text, SynthesisContext(
                voiceId = voiceId, model = config.modelID, language = null, previousText = null, nextText = null,
                outputWithoutExtension = target, styleInstructions = config.styleInstructions,
                stability = config.stability, similarity = config.similarity,
            ))
            recordSpend(provedor, config.modelID, text.length,
                Estimates.gastoDoTrecho(text.length, provedor, config.modelID))
            play(audio.file)
            lastSample?.delete(); lastSample = audio.file
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            errorMessage = GenerationMessages.messageOutsideGeneration(e, provedor)
        } finally { isGeneratingSample = false }
    }

    private fun play(file: File) {
        player?.release()
        player = MediaPlayer().apply { setDataSource(file.path); prepare(); start() }
    }

    fun selectModel(id: String) = update(config.copy(modelID = id))
    fun selectVoice(v: Voice) = update(config.copy(voiceID = v.id, voiceName = v.name))
    fun updateAdvanced(change: (ProviderConfig) -> ProviderConfig) = update(change(config))

    private fun fillDefaults() {
        var c = config
        if (c.modelID == null || models.none { it.id == c.modelID }) c = c.copy(modelID = ProviderDirectory.defaultModel(provedor, models))
        if (c.voiceID == null || voices.none { it.id == c.voiceID }) {
            val v = ProviderDirectory.defaultVoice(provedor, voices)
            c = c.copy(voiceID = v?.id, voiceName = v?.name)
        }
        update(c)
    }

    private fun update(c: ProviderConfig) {
        config = c
        prefs.setConfig(c, provedor)
        if (prefs.defaultVoice?.provider == provedor) selection?.let { prefs.defaultVoice = it }
    }

    fun release() { player?.release(); player = null }
}
