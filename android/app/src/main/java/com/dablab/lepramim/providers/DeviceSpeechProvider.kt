package com.dablab.lepramim.providers

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.generation.chunkLimit
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Nenhum áudio foi gerado (texto vazio ou motor sem saída). Não é erro de provedor: não repete (tabela 6.2). */
class AudioWriteException(message: String = "sem áudio") : Exception(message)

/**
 * Provedor "Voz do aparelho" (seção 4; no iOS, "Voz do iPhone"): `TextToSpeech.synthesizeToFile`
 * grava um WAV temporário por trecho, que vira `.m4a` AAC 64 kbps mono (R17). Sem rede e sem
 * chave (princípio 3): só vozes offline instaladas, com a síntese em rede desligada.
 */
class DeviceSpeechProvider(
    private val context: Context,
    /** Tempo máximo para gerar um trecho (mesmo timeout da R8). */
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : SpeechProvider {
    override val id = Provedor.VOZ_APARELHO
    override val chunkLimit = Provedor.VOZ_APARELHO.chunkLimit

    /**
     * Gera o trecho e grava `<saída>.m4a` (R17). Voz escolhida que não está mais instalada cai
     * na melhor voz do idioma.
     * @throws AudioWriteException se não houver texto útil (R2) ou o motor não produzir áudio.
     * @throws ProviderError.Instavel no timeout de 60 s ou se o motor falhar (R8 repete).
     */
    override suspend fun synthesize(text: String, context: SynthesisContext): SynthesizedAudio {
        if (text.isBlank()) throw AudioWriteException()
        val out = File(context.outputWithoutExtension.path + "." + FormatoAudio.M4A.raw)
        val wav = File(context.outputWithoutExtension.path + ".tts.wav")
        out.parentFile?.mkdirs()
        val tts = TtsEngine.shared(this.context)
        try {
            // Um trecho por vez no motor: o ouvinte é único e a voz é do motor inteiro.
            engineLock.withLock { record(tts, text, context, wav) }
            val duration = withContext(Dispatchers.IO) {
                try {
                    AudioCodec.transcodeToM4a(wav, out)
                } catch (e: AudioCodecException) {
                    throw AudioWriteException()
                }
            }
            return SynthesizedAudio(out, FormatoAudio.M4A, duration)
        } catch (e: Throwable) {
            // Arquivo parcial (erro, timeout, cancelamento) não fica no disco.
            out.delete()
            throw e
        } finally {
            wav.delete()
        }
    }

    /** Escolhe a voz e grava o WAV, esperando o fim (ou o timeout). */
    private suspend fun record(tts: TextToSpeech, text: String, ctx: SynthesisContext, wav: File) {
        val system = tts.voices.orEmpty().filter(DeviceVoices::isOfflineInstalled)
        val chosen = system.firstOrNull { it.name == ctx.voiceId }
            ?: DeviceVoices.best(DeviceVoices.filter(DeviceVoices.infos(system), ctx.language))
                ?.let { info -> system.firstOrNull { it.name == info.id } }
        if (chosen == null || tts.setVoice(chosen) != TextToSpeech.SUCCESS) {
            tts.setLanguage(Locale.forLanguageTag(ctx.language ?: "pt-BR"))
        }
        val utteranceId = UUID.randomUUID().toString()
        val done = CompletableDeferred<Boolean>()
        pending[utteranceId] = done
        try {
            val params = Bundle().apply {
                // Princípio 3: a voz grátis não usa síntese em rede.
                putString(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS, "false")
                putString(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS, "true")
            }
            if (tts.synthesizeToFile(text, params, wav, utteranceId) != TextToSpeech.SUCCESS) {
                TtsEngine.resetShared()
                throw ProviderError.Instavel
            }
            val ok = try {
                withTimeout(timeoutMs) { done.await() }
            } catch (e: TimeoutCancellationException) {
                // Timeout conta como instabilidade: repete pela R8.
                tts.stop()
                throw ProviderError.Instavel
            }
            if (!ok) throw ProviderError.Instavel
        } catch (e: kotlinx.coroutines.CancellationException) {
            tts.stop()
            throw e
        } finally {
            pending.remove(utteranceId)
        }
    }

    companion object {
        /** Tempo máximo por trecho (R8). */
        const val DEFAULT_TIMEOUT_MS = 60_000L
        private val engineLock = Mutex()
        private val pending = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

        /** Ouvinte único do motor compartilhado: avisa o fim (ou erro) de cada gravação. */
        internal val listener = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) { utteranceId?.let { pending[it]?.complete(true) } }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { utteranceId?.let { pending[it]?.complete(false) } }
            override fun onError(utteranceId: String?, errorCode: Int) { utteranceId?.let { pending[it]?.complete(false) } }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { utteranceId?.let { pending[it]?.complete(false) } }
        }
    }
}
