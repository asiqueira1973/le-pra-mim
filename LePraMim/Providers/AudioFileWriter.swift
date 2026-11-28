@preconcurrency import AVFoundation

/// Erros de gravação de áudio.
enum AudioWriteError: Error, Equatable {
    /// Nenhum áudio foi gerado (texto vazio ou sintetizador sem saída).
    case semAudio
    /// O formato recebido não pôde ser convertido.
    case formatoInvalido
}

/// Grava buffers PCM num arquivo `.m4a` AAC 64 kbps mono (R17). Converte o que
/// chegar (Int16, Float32, outra taxa de canais) para `Float32` mono na taxa
/// de amostragem do primeiro buffer (PV3). Não é thread-safe: quem usa
/// serializa as chamadas.
final class AudioFileWriter {
    /// Taxa de bits do AAC (R17).
    static let bitRate = 64_000

    private let url: URL
    private var file: AVAudioFile?
    private var processingFormat: AVAudioFormat?
    private var converter: AVAudioConverter?
    private var framesWritten: AVAudioFramePosition = 0

    /// Prepara a gravação em `url` (o arquivo só é criado no primeiro buffer).
    init(url: URL) {
        self.url = url
    }

    /// Acrescenta um buffer, convertendo se precisar.
    /// - Throws: `AudioWriteError.formatoInvalido` ou erro do AVFoundation.
    func append(_ buffer: AVAudioPCMBuffer) throws {
        guard buffer.frameLength > 0 else { return }
        if file == nil { try open(sampleRate: buffer.format.sampleRate) }
        guard let file, let processingFormat else { throw AudioWriteError.formatoInvalido }
        let output = try convert(buffer, to: processingFormat)
        try file.write(from: output)
        framesWritten += AVAudioFramePosition(output.frameLength)
    }

    /// Fecha o arquivo e devolve a duração lida dele (critério: "duração lida
    /// do arquivo gerado", seção 7.2).
    /// - Throws: `AudioWriteError.semAudio` se nada foi gravado.
    func finish() throws -> Double {
        guard file != nil, framesWritten > 0 else { throw AudioWriteError.semAudio }
        file = nil // AVAudioFile fecha e grava o cabeçalho ao ser liberado.
        let reader = try AVAudioFile(forReading: url)
        return Double(reader.length) / reader.fileFormat.sampleRate
    }

    /// Cria o arquivo AAC com formato de processamento `Float32` mono.
    private func open(sampleRate: Double) throws {
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatMPEG4AAC,
            AVSampleRateKey: sampleRate,
            AVNumberOfChannelsKey: 1,
            AVEncoderBitRateKey: Self.bitRate,
            // Taxa constante: em VBR o codificador passa de 80 kbps (R17).
            AVEncoderBitRateStrategyKey: AVAudioBitRateStrategy_Constant
        ]
        try? FileManager.default.removeItem(at: url)
        try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        let file = try AVAudioFile(forWriting: url, settings: settings, commonFormat: .pcmFormatFloat32, interleaved: false)
        self.file = file
        self.processingFormat = file.processingFormat
    }

    /// Converte o buffer para o formato de processamento do arquivo.
    private func convert(_ buffer: AVAudioPCMBuffer, to format: AVAudioFormat) throws -> AVAudioPCMBuffer {
        if buffer.format == format { return buffer }
        if converter == nil || converter?.inputFormat != buffer.format {
            converter = AVAudioConverter(from: buffer.format, to: format)
        }
        guard let converter else { throw AudioWriteError.formatoInvalido }
        let ratio = format.sampleRate / buffer.format.sampleRate
        let capacity = AVAudioFrameCount(Double(buffer.frameLength) * ratio) + 1_024
        guard let output = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: capacity) else {
            throw AudioWriteError.formatoInvalido
        }
        // O bloco de entrada roda dentro de `convert`, de forma síncrona; a
        // caixa só existe para o compilador aceitar a captura.
        let delivered = DeliveryFlag()
        var conversionError: NSError?
        let status = converter.convert(to: output, error: &conversionError) { _, inputStatus in
            if delivered.value {
                inputStatus.pointee = .noDataNow
                return nil
            }
            delivered.value = true
            inputStatus.pointee = .haveData
            return buffer
        }
        if status == .error { throw conversionError ?? AudioWriteError.formatoInvalido }
        return output
    }
}

/// Marca de "buffer já entregue" ao conversor (uso síncrono, ver `convert`).
private final class DeliveryFlag: @unchecked Sendable {
    var value = false
}
