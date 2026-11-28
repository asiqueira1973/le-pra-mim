@preconcurrency import AVFoundation

/// Grava silêncio em `.m4a` (E9 "Pular trecho": 0,5 s no lugar do trecho recusado).
enum SilenceWriter {
    /// Grava `seconds` de silêncio a 24 kHz mono e devolve a duração lida do arquivo.
    static func write(seconds: Double, to url: URL) throws -> Double {
        let rate = 24_000.0
        guard let format = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: rate, channels: 1, interleaved: false),
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(seconds * rate)) else {
            throw AudioWriteError.formatoInvalido
        }
        buffer.frameLength = buffer.frameCapacity
        if let channel = buffer.floatChannelData?[0] {
            channel.update(repeating: 0, count: Int(buffer.frameLength))
        }
        let writer = AudioFileWriter(url: url)
        try writer.append(buffer)
        return try writer.finish()
    }
}
