@preconcurrency import AVFoundation
import Foundation
@testable import LePraMim

/// Áudio gerado na hora para os testes de provedor (seção 20.5: nada gravado
/// de provedor real).
enum AudioFixtures {
    /// PCM 16 bit mono a 24 kHz (formato do Gemini) com um tom de `seconds`.
    static func pcm(seconds: Double, sampleRate: Double = 24_000) -> Data {
        let count = Int(seconds * sampleRate)
        var data = Data(capacity: count * 2)
        for index in 0..<count {
            let value = Int16(sin(Double(index) * 2 * .pi * 440 / sampleRate) * 8_000)
            withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) }
        }
        return data
    }

    /// O mesmo PCM dentro de um WAV com cabeçalho RIFF (Gemini 3.8 sem streaming).
    static func wav(seconds: Double, sampleRate: UInt32 = 24_000) -> Data {
        let samples = pcm(seconds: seconds, sampleRate: Double(sampleRate))
        var data = Data("RIFF".utf8)
        append32(&data, UInt32(36 + samples.count))
        data += Data("WAVEfmt ".utf8)
        append32(&data, 16)
        append16(&data, 1)
        append16(&data, 1)
        append32(&data, sampleRate)
        append32(&data, sampleRate * 2)
        append16(&data, 2)
        append16(&data, 16)
        data += Data("data".utf8)
        append32(&data, UInt32(samples.count))
        return data + samples
    }

    /// Quadros MP3 (MPEG-1 Layer III, 128 kbps, 44,1 kHz, mono) de silêncio:
    /// cabeçalho válido e informação lateral zerada.
    static func silentMP3(frames: Int = 40) -> Data {
        var frame = Data([0xFF, 0xFB, 0x90, 0xC0])
        frame += Data(repeating: 0, count: 417 - 4)
        return Data((0..<frames).flatMap { _ in frame })
    }

    /// AAC em ADTS (o que a OpenAI devolve com `response_format: aac`).
    static func adtsAAC(seconds: Double) throws -> Data {
        let url = FileManager.default.temporaryDirectory.appending(path: "fixture-\(UUID().uuidString).aac")
        defer { try? FileManager.default.removeItem(at: url) }
        let settings: [String: Any] = [AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: 24_000.0, AVNumberOfChannelsKey: 1]
        do {
            let file = try AVAudioFile(forWriting: url, settings: settings, commonFormat: .pcmFormatFloat32, interleaved: false)
            let frames = AVAudioFrameCount(seconds * 24_000)
            guard let buffer = AVAudioPCMBuffer(pcmFormat: file.processingFormat, frameCapacity: frames),
                  let channel = buffer.floatChannelData?[0] else { return Data() }
            buffer.frameLength = frames
            for index in 0..<Int(frames) { channel[index] = Float(sin(Double(index) * 2 * .pi * 440 / 24_000) * 0.3) }
            try file.write(from: buffer)
        }
        return try Data(contentsOf: url)
    }

    /// Resposta do Gemini com o áudio em base64.
    static func geminiResponse(audio: Data) -> Data {
        let body: [String: Any] = ["candidates": [["content": ["parts": [
            ["inlineData": ["mimeType": "audio/L16;codec=pcm;rate=24000", "data": audio.base64EncodedString()]]
        ]]]]]
        return (try? JSONSerialization.data(withJSONObject: body)) ?? Data()
    }

    private static func append32(_ data: inout Data, _ value: UInt32) {
        withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) }
    }

    private static func append16(_ data: inout Data, _ value: UInt16) {
        withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) }
    }
}

/// Esperas registradas pela `RetryPolicy` nos testes (sem esperar de verdade).
final class RecordingSleeper: RetrySleeper, @unchecked Sendable {
    private let lock = NSLock()
    private var recorded: [Double] = []

    /// Esperas pedidas, em ordem.
    var delays: [Double] { lock.withLock { recorded } }

    /// Registra e volta na hora.
    func sleep(seconds: Double) async throws {
        lock.withLock { recorded.append(seconds) }
    }
}

/// Contador seguro entre threads, para o `URLProtocol` falso responder por tentativa.
final class AttemptCounter: @unchecked Sendable {
    private let lock = NSLock()
    private var value = 0

    /// Soma um e devolve o novo valor.
    func next() -> Int { lock.withLock { value += 1; return value } }
}
