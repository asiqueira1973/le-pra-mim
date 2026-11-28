@preconcurrency import AVFoundation

/// Áudio PCM do Gemini (seção 13.2). Nos modelos 3.8 sem streaming vem como
/// WAV com cabeçalho RIFF; em modelos antigos, PCM puro 24 kHz/16 bit/mono.
/// Os dois viram `.m4a` AAC 64 kbps mono (R17).
enum PCMAudio {
    /// Formato padrão do PCM puro do Gemini.
    static let defaultSampleRate = 24_000.0
    static let defaultChannels = 1

    /// Amostras Int16 já separadas do cabeçalho, com taxa e canais.
    struct Samples: Equatable {
        let pcm: Data
        let sampleRate: Double
        let channels: Int
    }

    /// Separa o cabeçalho RIFF/WAVE, se houver: lê `fmt ` (taxa, canais, 16 bit)
    /// e o bloco `data`. Sem cabeçalho, assume o formato padrão do Gemini.
    /// - Throws: `ProviderError.instavel` se for WAV mas não PCM 16 bit.
    static func parse(_ data: Data) throws -> Samples {
        let bytes = [UInt8](data)
        guard bytes.count >= 12, bytes[0..<4] == [0x52, 0x49, 0x46, 0x46], bytes[8..<12] == [0x57, 0x41, 0x56, 0x45] else {
            return Samples(pcm: data, sampleRate: defaultSampleRate, channels: defaultChannels)
        }
        var offset = 12
        var sampleRate = defaultSampleRate
        var channels = defaultChannels
        while offset + 8 <= bytes.count {
            let id = String(bytes: bytes[offset..<offset + 4], encoding: .ascii) ?? ""
            let size = Int(littleEndian32(bytes, offset + 4))
            let body = offset + 8
            if id == "fmt ", body + 16 <= bytes.count {
                let format = Int(littleEndian16(bytes, body))
                channels = Int(littleEndian16(bytes, body + 2))
                sampleRate = Double(littleEndian32(bytes, body + 4))
                let bits = Int(littleEndian16(bytes, body + 14))
                guard format == 1, bits == 16, channels > 0 else { throw ProviderError.instavel }
            } else if id == "data" {
                let end = min(bytes.count, body + size)
                return Samples(pcm: Data(bytes[body..<end]), sampleRate: sampleRate, channels: channels)
            }
            offset = body + size + (size % 2)
        }
        throw ProviderError.instavel
    }

    /// Grava as amostras como `.m4a` AAC 64 kbps mono e devolve a duração.
    /// - Throws: `ProviderError.instavel` se não houver amostra (conta como
    ///   resposta sem áudio, R8).
    static func writeM4A(_ samples: Samples, to url: URL) throws -> Double {
        let frameCount = samples.pcm.count / (2 * samples.channels)
        guard frameCount > 0,
              let format = AVAudioFormat(commonFormat: .pcmFormatInt16, sampleRate: samples.sampleRate,
                                         channels: AVAudioChannelCount(samples.channels), interleaved: true),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(frameCount)) else {
            throw ProviderError.instavel
        }
        buffer.frameLength = AVAudioFrameCount(frameCount)
        samples.pcm.withUnsafeBytes { raw in
            guard let source = raw.baseAddress, let destination = buffer.int16ChannelData?[0] else { return }
            memcpy(destination, source, frameCount * 2 * samples.channels)
        }
        let writer = AudioFileWriter(url: url)
        try writer.append(buffer)
        return try writer.finish()
    }

    /// Inteiro de 16 bits little-endian.
    private static func littleEndian16(_ bytes: [UInt8], _ index: Int) -> UInt16 {
        UInt16(bytes[index]) | UInt16(bytes[index + 1]) << 8
    }

    /// Inteiro de 32 bits little-endian.
    private static func littleEndian32(_ bytes: [UInt8], _ index: Int) -> UInt32 {
        (0..<4).reduce(UInt32(0)) { $0 | UInt32(bytes[index + $1]) << (8 * $1) }
    }
}
