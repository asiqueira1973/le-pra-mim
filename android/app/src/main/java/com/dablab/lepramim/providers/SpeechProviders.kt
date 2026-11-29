package com.dablab.lepramim.providers

import android.content.Context
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.FeatureFlags
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.domain.VoiceSelection

/**
 * Monta o provedor de voz certo para uma geração ou amostra (seção 4.2). A chave sai do
 * [KeyStore] só aqui, para o provedor colocá-la no header da requisição ao host oficial (seção
 * 20.2). Os ajustes avançados (T15) vão no [SynthesisContext] de cada trecho.
 */
object SpeechProviders {
    /**
     * O provedor da voz escolhida.
     * @throws ProviderError.ChaveRecusada se o provedor pago não tiver chave (E7).
     */
    fun make(
        context: Context, selection: VoiceSelection, keys: KeyStore,
        transport: HttpTransport = ProviderDirectory.transport,
    ): SpeechProvider {
        NetworkStatus.install(context)
        val p = selection.provider
        if (p == Provedor.VOZ_APARELHO) return DeviceSpeechProvider(context)
        val secret = keys.read(p) ?: throw ProviderError.ChaveRecusada(p)
        return when (p) {
            Provedor.GEMINI -> GeminiProvider(GeminiClient(transport), secret)
            Provedor.ELEVENLABS -> ElevenLabsProvider(ElevenLabsClient(transport), secret)
            Provedor.OPENAI -> OpenAIProvider(OpenAIClient(transport), secret)
            Provedor.VOZ_APARELHO -> DeviceSpeechProvider(context)
        }
    }
}

/** Provedores que aparecem na escolha de voz (T6, critério 8.3). */
object ProviderAvailability {
    /** Provedores exibidos, na ordem da T6: voz do aparelho sempre; OpenAI só com a flag ligada (P1). */
    fun listed(): List<Provedor> = Provedor.entries.filter { it != Provedor.OPENAI || FeatureFlags.OPENAI_ENABLED }

    /** Pode ser escolhido agora: voz do aparelho sempre; os outros só listados e com chave (critério 8.3). */
    fun isUsable(p: Provedor, keys: KeyAvailability): Boolean =
        p == Provedor.VOZ_APARELHO || (p in listed() && keys.has(p))

    /**
     * Voz para começar a revisão (R26): a padrão das preferências, se o provedor dela ainda for
     * utilizável; voz do aparelho gravada só vale se ainda estiver instalada e falar o idioma do
     * item. Senão, a melhor voz do aparelho (princípio 3).
     */
    suspend fun initialVoice(context: Context, prefs: Preferences, keys: KeyAvailability, language: String?): VoiceSelection {
        val saved = prefs.defaultVoice
        if (saved != null && isUsable(saved.provider, keys)) {
            if (saved.provider != Provedor.VOZ_APARELHO) return saved
            val installed = runCatching { DeviceVoices.voices(context, language) }.getOrDefault(emptyList())
            if (installed.any { it.id == saved.vozId }) return saved
        }
        return DeviceVoices.defaultSelection(context, language)
    }
}
