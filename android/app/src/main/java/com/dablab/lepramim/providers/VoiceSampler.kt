package com.dablab.lepramim.providers

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Toca a amostra de uma voz do aparelho na hora, sem gravar arquivo (frase S1, T16). Para vozes
 * pagas a tela gera o arquivo pelo provedor e toca ela mesma. Chame [shutdown] ao sair da tela.
 */
class VoiceSampler(context: Context) {
    private val _speakingId = MutableStateFlow<String?>(null)
    /** Voz tocando agora, para o botão mostrar "parar". */
    val speakingId: StateFlow<String?> = _speakingId.asStateFlow()

    @Volatile private var ready = false
    private var pending: Pair<String, String>? = null
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        synchronized(this) {
            ready = status == TextToSpeech.SUCCESS
            val next = pending
            pending = null
            if (ready && next != null) start(next.first, next.second) else if (!ready) _speakingId.value = null
        }
    }

    init {
        tts.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) = finished(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finished(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)
        })
    }

    /**
     * Fala [text] (normalmente [SAMPLE_TEXT]) com a voz; tocar de novo a mesma voz para a
     * amostra (como o `toggleSample` do iOS). Só vozes offline instaladas (princípio 3).
     */
    fun speak(text: String, voiceId: String) {
        synchronized(this) {
            if (_speakingId.value != null) {
                val same = _speakingId.value == voiceId
                tts.stop()
                _speakingId.value = null
                if (same) return
            }
            _speakingId.value = voiceId
            if (ready) start(text, voiceId) else pending = text to voiceId
        }
    }

    /** Para qualquer amostra (ao sair da tela). */
    fun stop() {
        synchronized(this) {
            pending = null
            if (ready) tts.stop()
            _speakingId.value = null
        }
    }

    /** Para e libera o motor. */
    fun shutdown() {
        stop()
        runCatching { tts.shutdown() }
    }

    private fun start(text: String, voiceId: String) {
        val voice = tts.voices.orEmpty().firstOrNull { it.name == voiceId && DeviceVoices.isOfflineInstalled(it) }
        if (voice == null || tts.setVoice(voice) != TextToSpeech.SUCCESS) tts.setLanguage(Locale.forLanguageTag("pt-BR"))
        val params = Bundle().apply { putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false") }
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, voiceId) != TextToSpeech.SUCCESS) _speakingId.value = null
    }

    private fun finished(utteranceId: String?) {
        // Só o fim natural da voz que está tocando zera o estado.
        _speakingId.compareAndSet(utteranceId, null)
    }

    companion object {
        /** Frase de amostra (S1, seção 15). */
        const val SAMPLE_TEXT = "Olá. Esta é a voz que vai ler seus artigos e documentos."
    }
}
