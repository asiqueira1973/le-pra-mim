package com.dablab.lepramim.providers

import java.io.File
import kotlin.math.roundToInt

/**
 * Áudio PCM do Gemini (seção 13.2). Nos modelos 3.8 sem streaming vem como WAV com cabeçalho
 * RIFF; em modelos antigos, PCM puro 24 kHz/16 bit/mono. Os dois viram `.m4a` AAC 64 kbps mono
 * (R17). Também lê o WAV que o `TextToSpeech` grava. Parte pura, testável na JVM.
 */
object PCMAudio {
    /** Formato padrão do PCM puro do Gemini. */
    const val DEFAULT_SAMPLE_RATE = 24_000
    const val DEFAULT_CHANNELS = 1

    /** Amostras Int16 little-endian já separadas do cabeçalho, com taxa e canais. */
    class Samples(val pcm: ByteArray, val sampleRate: Int, val channels: Int)

    /** Diz se os bytes começam com o cabeçalho `RIFF....WAVE`. */
    fun isWav(bytes: ByteArray): Boolean =
        bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
            String(bytes, 8, 4, Charsets.US_ASCII) == "WAVE"

    /**
     * Lê o WAV: bloco `fmt ` (PCM 16 bit, taxa, canais) e o bloco `data`.
     * @return (pcm, taxa de amostragem, canais).
     * @throws ProviderError.Instavel se não for WAV PCM 16 bit ou não tiver `data`.
     */
    fun pcmFromWav(bytes: ByteArray): Triple<ByteArray, Int, Int> {
        if (!isWav(bytes)) throw ProviderError.Instavel
        var offset = 12
        var sampleRate = DEFAULT_SAMPLE_RATE
        var channels = DEFAULT_CHANNELS
        while (offset + 8 <= bytes.size) {
            val id = String(bytes, offset, 4, Charsets.US_ASCII)
            val size = le32(bytes, offset + 4)
            val body = offset + 8
            if (size < 0) throw ProviderError.Instavel
            if (id == "fmt " && body + 16 <= bytes.size) {
                val format = le16(bytes, body)
                channels = le16(bytes, body + 2)
                sampleRate = le32(bytes, body + 4).toInt()
                val bits = le16(bytes, body + 14)
                // 0xFFFE = WAVE_FORMAT_EXTENSIBLE, que alguns motores de voz usam para PCM.
                if ((format != 1 && format != 0xFFFE) || bits != 16 || channels <= 0 || sampleRate <= 0) {
                    throw ProviderError.Instavel
                }
            } else if (id == "data") {
                // Alguns gravadores deixam o tamanho do bloco zerado ou inválido: vai até o fim.
                val declared = if (size == 0L || body + size > bytes.size) (bytes.size - body).toLong() else size
                val end = body + declared.toInt()
                return Triple(bytes.copyOfRange(body, end), sampleRate, channels)
            }
            offset = (body + size + (size % 2)).toInt()
        }
        throw ProviderError.Instavel
    }

    /** WAV ou PCM puro (formato padrão do Gemini quando não há cabeçalho). */
    fun parse(bytes: ByteArray): Samples =
        if (isWav(bytes)) pcmFromWav(bytes).let { (pcm, rate, ch) -> Samples(pcm, rate, ch) }
        else Samples(bytes, DEFAULT_SAMPLE_RATE, DEFAULT_CHANNELS)

    /**
     * Grava as amostras como `.m4a` AAC 64 kbps mono e devolve a duração (R17).
     * @throws ProviderError.Instavel se não houver amostra (resposta sem áudio, R8).
     */
    fun writeM4a(samples: Samples, out: File): Double {
        if (samples.pcm.size < 2 * samples.channels) throw ProviderError.Instavel
        return try {
            AudioCodec.encodePcm16ToM4a(samples.pcm, samples.sampleRate, samples.channels, out)
        } catch (e: AudioCodecException) {
            out.delete()
            throw ProviderError.Instavel
        }
    }

    /** Inteiro de 16 bits little-endian (sem sinal). */
    private fun le16(b: ByteArray, i: Int): Int = (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)

    /** Inteiro de 32 bits little-endian (sem sinal). */
    private fun le32(b: ByteArray, i: Int): Long =
        (0 until 4).fold(0L) { acc, k -> acc or ((b[i + k].toLong() and 0xFF) shl (8 * k)) }
}

/** Contas sobre PCM 16 bit usadas pelo [AudioCodec] (mono e taxa única, R17). Puras. */
object PcmMath {
    /**
     * Converte PCM 16 bit little-endian intercalado em amostras mono, pela média dos canais.
     * @param length quantos bytes de [pcm] usar a partir de [offset].
     */
    fun toMono(pcm: ByteArray, channels: Int, offset: Int = 0, length: Int = pcm.size - offset): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val frames = length / (2 * ch)
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until ch) {
                val i = offset + (f * ch + c) * 2
                sum += ((pcm[i].toInt() and 0xFF) or (pcm[i + 1].toInt() shl 8)).toShort().toInt()
            }
            out[f] = (sum / ch).toShort()
        }
        return out
    }

    /** Converte PCM float 32 bit (little-endian, intercalado) em mono 16 bit. */
    fun floatToMono(pcm: ByteArray, channels: Int, offset: Int = 0, length: Int = pcm.size - offset): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val frames = length / (4 * ch)
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until ch) {
                val i = offset + (f * ch + c) * 4
                val bits = (pcm[i].toInt() and 0xFF) or ((pcm[i + 1].toInt() and 0xFF) shl 8) or
                    ((pcm[i + 2].toInt() and 0xFF) shl 16) or ((pcm[i + 3].toInt() and 0xFF) shl 24)
                sum += java.lang.Float.intBitsToFloat(bits)
            }
            out[f] = ((sum / ch).coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort()
        }
        return out
    }

    /**
     * Reamostra por interpolação linear (só usado ao juntar trechos de taxas diferentes na
     * exportação, R15). Mesma taxa devolve a própria entrada.
     */
    fun resample(samples: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (fromRate == toRate || samples.isEmpty()) return samples
        val outCount = (samples.size.toLong() * toRate / fromRate).toInt().coerceAtLeast(1)
        val out = ShortArray(outCount)
        val step = fromRate.toDouble() / toRate
        for (i in 0 until outCount) {
            val pos = i * step
            val left = pos.toInt().coerceAtMost(samples.size - 1)
            val right = (left + 1).coerceAtMost(samples.size - 1)
            val frac = pos - left
            out[i] = (samples[left] + (samples[right] - samples[left]) * frac).roundToInt().toShort()
        }
        return out
    }
}
