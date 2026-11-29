package com.dablab.lepramim.providers

import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Detecção de WAV/PCM do Gemini e contas de PCM (R17). Áudio gerado na hora (seção 20.5). */
class PCMAudioTest {
    /** PCM 16 bit mono com um tom de [seconds] (formato do Gemini). */
    private fun pcm(seconds: Double, rate: Int = 24_000): ByteArray {
        val out = ByteArrayOutputStream()
        for (i in 0 until (seconds * rate).toInt()) {
            val v = (sin(i * 2 * PI * 440 / rate) * 8_000).toInt()
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF)
        }
        return out.toByteArray()
    }

    /** O mesmo PCM num WAV com cabeçalho RIFF (Gemini 3.8 sem streaming). */
    private fun wav(samples: ByteArray, rate: Int = 24_000, channels: Int = 1, bits: Int = 16, format: Int = 1,
                    extraChunk: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        fun s(v: String) = out.write(v.toByteArray(Charsets.US_ASCII))
        fun i32(v: Int) { for (k in 0 until 4) out.write((v shr (8 * k)) and 0xFF) }
        fun i16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
        s("RIFF"); i32(36 + samples.size + if (extraChunk) 12 else 0); s("WAVE")
        s("fmt "); i32(16); i16(format); i16(channels); i32(rate); i32(rate * channels * bits / 8); i16(channels * bits / 8); i16(bits)
        if (extraChunk) { s("LIST"); i32(3); out.write(byteArrayOf(1, 2, 3)); out.write(0) }
        s("data"); i32(samples.size); out.write(samples)
        return out.toByteArray()
    }

    /** WAV com cabeçalho: só as amostras, com taxa e canais do `fmt `. */
    @Test fun wavHeaderIsStripped() {
        val samples = pcm(0.5)
        val parsed = PCMAudio.parse(wav(samples))
        assertArrayEquals(samples, parsed.pcm)
        assertEquals(24_000, parsed.sampleRate)
        assertEquals(1, parsed.channels)
        val (raw, rate, ch) = PCMAudio.pcmFromWav(wav(samples, rate = 22_050, channels = 2, extraChunk = true))
        assertArrayEquals(samples, raw)
        assertEquals(22_050, rate)
        assertEquals(2, ch)
    }

    /** PCM sem cabeçalho assume 24 kHz/16 bit/mono (seção 13.2). */
    @Test fun rawPcmUsesGeminiDefaults() {
        val samples = pcm(0.25)
        assertFalse(PCMAudio.isWav(samples))
        val parsed = PCMAudio.parse(samples)
        assertArrayEquals(samples, parsed.pcm)
        assertEquals(24_000, parsed.sampleRate)
        assertEquals(1, parsed.channels)
    }

    /** WAV que não é PCM 16 bit, ou sem `data`, é instável (resposta sem áudio, R8). */
    @Test fun invalidWavIsUnstable() {
        val bad = listOf(wav(pcm(0.1), bits = 8), wav(pcm(0.1), format = 3), wav(ByteArray(0)).copyOf(36))
        for (bytes in bad) {
            assertTrue(PCMAudio.isWav(bytes))
            try {
                PCMAudio.pcmFromWav(bytes)
                fail("Deveria recusar")
            } catch (e: ProviderError) {
                assertEquals(ProviderError.Instavel, e)
            }
        }
    }

    /** Estéreo vira mono pela média; float vira 16 bit. */
    @Test fun monoDownmix() {
        val stereo = byteArrayOf(0x10, 0x00, 0x30, 0x00, 0xF0.toByte(), 0xFF.toByte(), 0x10, 0x00) // (16,48), (-16,16)
        assertArrayEquals(shortArrayOf(32, 0), PcmMath.toMono(stereo, 2))
        val oneFloat = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putFloat(0.5f).array()
        assertEquals(Short.MAX_VALUE / 2.0, PcmMath.floatToMono(oneFloat, 1)[0].toDouble(), 1.0)
    }

    /** Reamostragem linear mantém a duração (exportação com taxas diferentes, R15). */
    @Test fun resampleKeepsDuration() {
        val samples = ShortArray(24_000) { (it % 100).toShort() }
        assertEquals(44_100, PcmMath.resample(samples, 24_000, 44_100).size)
        assertTrue(PcmMath.resample(samples, 24_000, 24_000) === samples)
    }
}
