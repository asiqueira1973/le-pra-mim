package com.dablab.lepramim.providers

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteOrder

/** Falha ao ler ou gravar áudio (sem áudio, formato ilegível, codificador recusou). */
class AudioCodecException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Codificação de áudio do app com `MediaCodec` + `MediaMuxer` (equivale ao `AudioFileWriter`
 * do iOS): tudo vira `.m4a` AAC-LC 64 kbps mono (R17), na taxa de amostragem da origem.
 * Funções bloqueantes: quem chama roda em `Dispatchers.IO`. Erros saem como
 * [AudioCodecException]; os provedores convertem em [ProviderError.Instavel].
 */
object AudioCodec {
    /** Taxa de bits do AAC (R17). */
    const val BIT_RATE = 64_000
    private const val MIME_AAC = MediaFormat.MIMETYPE_AUDIO_AAC
    private const val TIMEOUT_US = 10_000L
    /** Taxa do silêncio do "Pular trecho" (igual ao `SilenceWriter` do iOS). */
    private const val SILENCE_RATE = 24_000

    /**
     * Codifica PCM 16 bit little-endian (intercalado, se estéreo) em `.m4a` AAC 64 kbps mono;
     * estéreo é misturado em mono. Devolve a duração lida do arquivo gravado.
     * @throws AudioCodecException se não houver amostra ou o codificador falhar.
     */
    fun encodePcm16ToM4a(pcm: ByteArray, sampleRate: Int, channels: Int, out: File): Double {
        val mono = PcmMath.toMono(pcm, channels)
        if (mono.isEmpty()) throw AudioCodecException("sem áudio")
        val writer = AacM4aWriter(out, sampleRate)
        try {
            writer.write(mono, mono.size)
            return writer.finish()
        } catch (e: Exception) {
            writer.abort()
            throw e.asCodecException()
        }
    }

    /**
     * Regrava qualquer áudio que o `MediaExtractor` lê (ADTS da OpenAI, MP3, M4A) e WAV (TTS,
     * Gemini) como `.m4a` AAC 64 kbps mono (R17). Devolve a duração lida do arquivo gravado.
     * @throws AudioCodecException se a entrada não tiver áudio legível.
     */
    fun transcodeToM4a(input: File, out: File): Double = concatToM4a(listOf(input), out)

    /**
     * Junta os arquivos na ordem num único `.m4a` AAC 64 kbps mono (Exportar, R15). Usa a taxa do
     * primeiro arquivo; os de outra taxa são reamostrados. Devolve a duração lida do arquivo.
     * @throws AudioCodecException se nenhum arquivo tiver áudio legível.
     */
    fun concatToM4a(inputs: List<File>, out: File): Double {
        var writer: AacM4aWriter? = null
        val tmp = if (inputs.any { it.absoluteFile == out.absoluteFile }) File(out.path + ".tmp.m4a") else out
        try {
            for (input in inputs) {
                decodeToMono(input) { samples, count, rate ->
                    val w = writer ?: AacM4aWriter(tmp, rate).also { writer = it }
                    if (rate == w.sampleRate) {
                        w.write(samples, count)
                    } else {
                        val resampled = PcmMath.resample(samples.copyOf(count), rate, w.sampleRate)
                        w.write(resampled, resampled.size)
                    }
                }
            }
            val w = writer ?: throw AudioCodecException("sem áudio")
            val duration = w.finish()
            if (tmp != out) {
                out.delete()
                if (!tmp.renameTo(out)) throw AudioCodecException("não foi possível gravar")
            }
            return duration
        } catch (e: Exception) {
            writer?.abort()
            tmp.delete()
            throw e.asCodecException()
        }
    }

    /**
     * Duração em segundos lida do arquivo (critério "duração lida do arquivo gerado", seção 7.2):
     * `KEY_DURATION` da faixa de áudio; na falta, o `MediaMetadataRetriever`. 0 se ilegível.
     */
    fun durationSeconds(file: File): Double {
        runCatching {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    if (format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true &&
                        format.containsKey(MediaFormat.KEY_DURATION)
                    ) {
                        val us = format.getLong(MediaFormat.KEY_DURATION)
                        if (us > 0) return us / 1_000_000.0
                    }
                }
            } finally {
                extractor.release()
            }
        }
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.path)
                (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) / 1000.0
            } finally {
                retriever.release()
            }
        }.getOrDefault(0.0)
    }

    /**
     * Grava [seconds] de silêncio a 24 kHz mono em `.m4a` (E9 "Pular trecho") e devolve a duração
     * lida do arquivo.
     */
    fun writeSilence(out: File, seconds: Double = 0.5): Double {
        val frames = (seconds * SILENCE_RATE).toInt().coerceAtLeast(1)
        return encodePcm16ToM4a(ByteArray(frames * 2), SILENCE_RATE, 1, out)
    }

    /**
     * Decodifica o arquivo em PCM mono 16 bit e entrega em blocos a [sink] (amostras, quantidade,
     * taxa). WAV é lido direto pelo [PCMAudio]; o resto passa por `MediaExtractor` + decodificador.
     */
    private fun decodeToMono(input: File, sink: (ShortArray, Int, Int) -> Unit) {
        val header = runCatching { input.inputStream().use { s -> ByteArray(12).also { s.read(it) } } }.getOrNull()
            ?: throw AudioCodecException("arquivo ilegível")
        if (PCMAudio.isWav(header)) {
            val (pcm, rate, channels) = try {
                PCMAudio.pcmFromWav(input.readBytes())
            } catch (e: ProviderError) {
                throw AudioCodecException("WAV inválido", e)
            }
            val mono = PcmMath.toMono(pcm, channels)
            if (mono.isNotEmpty()) sink(mono, mono.size, rate)
            return
        }
        decodeWithMediaCodec(input, sink)
    }

    /** Decodificação com `MediaExtractor` + `MediaCodec`, cuidando do fim do fluxo e da troca de formato. */
    private fun decodeWithMediaCodec(input: File, sink: (ShortArray, Int, Int) -> Unit) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(input.path)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw AudioCodecException("sem faixa de áudio")
            extractor.selectTrack(track)
            val inputFormat = extractor.getTrackFormat(track)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: throw AudioCodecException("sem tipo")
            val codec = MediaCodec.createDecoderByType(mime).also { decoder = it }
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            var rate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var isFloat = false
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idleRounds = 0
            while (true) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex) ?: throw AudioCodecException("buffer nulo")
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime.coerceAtLeast(0), 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                            f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIndex >= 0 -> {
                        idleRounds = 0
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            val bytes = ByteArray(info.size)
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            buffer.get(bytes)
                            val mono = if (isFloat) PcmMath.floatToMono(bytes, channels) else PcmMath.toMono(bytes, channels)
                            if (mono.isNotEmpty()) sink(mono, mono.size, rate)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                    else -> if (inputDone && ++idleRounds > 500) return // ~5 s sem saída depois do fim.
                }
            }
        } catch (e: Exception) {
            throw e.asCodecException()
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            extractor.release()
        }
    }

    private fun Exception.asCodecException(): Exception =
        if (this is AudioCodecException) this else AudioCodecException("falha de áudio", this)
}

/**
 * Codificador incremental PCM mono 16 bit → `.m4a` AAC-LC 64 kbps mono (R17). Não é
 * thread-safe. O arquivo é criado na construção; [abort] apaga o parcial.
 */
internal class AacM4aWriter(private val out: File, val sampleRate: Int) {
    private val codec: MediaCodec
    private val muxer: MediaMuxer
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxerStarted = false
    private var framesQueued = 0L
    private var released = false

    init {
        out.parentFile?.mkdirs()
        out.delete()
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, AudioCodec.BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } catch (e: Exception) {
            codec.release()
            throw AudioCodecException("codificador recusou o formato", e)
        }
    }

    /** Acrescenta [count] amostras mono. */
    fun write(samples: ShortArray, count: Int) {
        var offset = 0
        while (offset < count) {
            val index = codec.dequeueInputBuffer(10_000)
            if (index >= 0) {
                val buffer = codec.getInputBuffer(index) ?: throw AudioCodecException("buffer nulo")
                buffer.clear()
                val n = minOf(count - offset, buffer.remaining() / 2)
                buffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples, offset, n)
                codec.queueInputBuffer(index, 0, n * 2, framesQueued * 1_000_000L / sampleRate, 0)
                framesQueued += n
                offset += n
            }
            drain(endOfStream = false)
        }
    }

    /**
     * Fecha o fluxo, finaliza o arquivo e devolve a duração lida dele (ou a calculada, se o
     * arquivo não informar). @throws AudioCodecException se nada foi gravado.
     */
    fun finish(): Double {
        if (framesQueued == 0L) {
            abort()
            throw AudioCodecException("sem áudio")
        }
        var queued = false
        val deadline = System.currentTimeMillis() + 10_000
        while (!queued) {
            val index = codec.dequeueInputBuffer(10_000)
            if (index >= 0) {
                codec.queueInputBuffer(index, 0, 0, framesQueued * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                queued = true
            } else {
                drain(endOfStream = false)
                if (System.currentTimeMillis() > deadline) throw AudioCodecException("codificador travou")
            }
        }
        drain(endOfStream = true)
        if (!muxerStarted || !release()) {
            abort()
            throw AudioCodecException("arquivo não finalizado")
        }
        val computed = framesQueued.toDouble() / sampleRate
        val read = AudioCodec.durationSeconds(out)
        return if (read > 0) read else computed
    }

    /** Desiste: libera o codificador e apaga o arquivo parcial. */
    fun abort() {
        runCatching { release() }
        out.delete()
    }

    /** Tira do codificador o que estiver pronto e grava no muxer; no fim, espera o EOS. */
    private fun drain(endOfStream: Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) return
                    if (System.currentTimeMillis() > deadline) throw AudioCodecException("codificador travou")
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (muxerStarted) throw AudioCodecException("formato mudou duas vezes")
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (buffer != null && info.size > 0 && muxerStarted) {
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buffer, info)
                    }
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    /** Libera codificador e muxer; devolve falso se o muxer não conseguiu fechar o arquivo. */
    private fun release(): Boolean {
        if (released) return true
        released = true
        runCatching { codec.stop() }
        runCatching { codec.release() }
        val stopped = if (muxerStarted) runCatching { muxer.stop() }.isSuccess else true
        runCatching { muxer.release() }
        return stopped
    }
}
