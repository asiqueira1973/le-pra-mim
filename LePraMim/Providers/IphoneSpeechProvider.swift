import AVFoundation

/// Provedor "Voz do iPhone" (seção 4): `AVSpeechSynthesizer.write` gravando
/// um `.m4a` por trecho, sem rede e sem chave (princípio 3).
struct IphoneSpeechProvider: SpeechProvider {
    /// Tempo máximo para gerar um trecho (mesmo timeout da R8).
    static let defaultTimeout: Duration = .seconds(60)
    /// Tempo máximo desta instância (testes usam um curto).
    var timeout: Duration = IphoneSpeechProvider.defaultTimeout

    var id: Provedor { .vozIphone }
    var chunkLimit: Int { Provedor.vozIphone.chunkLimit }

    /// Voz do iPhone não tem chave: sempre válida.
    func validateKey(_ key: String) async throws {}

    /// Voz do iPhone não tem modelo.
    func listModels() async throws -> [VoiceModel] { [] }

    /// Vozes instaladas em pt-BR (a lista por idioma do item vem de `IphoneVoices`).
    func listVoices(model: String?) async throws -> [Voice] {
        IphoneVoices.voices(for: nil).map { Voice(id: $0.identifier, name: $0.name, language: $0.language) }
    }

    /// Gera o trecho e grava `<saída>.m4a` (R17).
    /// - Throws: `AudioWriteError.semAudio` se o sintetizador não produzir nada;
    ///   timeout vira `ProviderError.instavel`, que a R8 repete.
    func synthesize(_ text: String, context: SynthesisContext) async throws -> SynthesizedAudio {
        // Texto sem nenhum caractere útil não vira áudio mudo (R2).
        guard text.contains(where: { !$0.isWhitespace }) else { throw AudioWriteError.semAudio }
        let url = context.outputURLWithoutExtension.appendingPathExtension(FormatoAudio.m4a.rawValue)
        let voice = AVSpeechSynthesisVoice(identifier: context.voiceID)
            ?? IphoneVoices.best(for: context.language)
        let job = IphoneSynthesisJob(text: text, voice: voice, url: url)
        let duration = try await job.run(timeout: timeout)
        return SynthesizedAudio(fileURL: url, format: .m4a, durationSeconds: duration)
    }

    /// Voz do iPhone é grátis (R9, CU1).
    func estimateCost(characters: Int, model: String?) -> CostEstimate { .gratis }
}

/// Uma gravação de trecho com o `AVSpeechSynthesizer`. Os buffers chegam numa
/// fila do sistema; o estado é protegido por trava e o fim é sinalizado uma
/// única vez (buffer vazio, `didFinish` do delegate, erro ou timeout).
private final class IphoneSynthesisJob: NSObject, AVSpeechSynthesizerDelegate, @unchecked Sendable {
    private let text: String
    private let voice: AVSpeechSynthesisVoice?
    private let synthesizer = AVSpeechSynthesizer()
    private let writer: AudioFileWriter
    private let url: URL
    private let lock = NSLock()
    private var continuation: CheckedContinuation<Double, any Error>?
    private var writeError: (any Error)?
    /// Já encerrou: buffers que chegarem depois são ignorados, para não
    /// reabrir (e apagar) o arquivo devolvido como pronto.
    private var isFinished = false

    /// Prepara a gravação do texto com a voz no arquivo informado.
    init(text: String, voice: AVSpeechSynthesisVoice?, url: URL) {
        self.text = text
        self.voice = voice
        self.writer = AudioFileWriter(url: url)
        self.url = url
        super.init()
        synthesizer.delegate = self
    }

    /// Roda a síntese e devolve a duração do arquivo gravado.
    func run(timeout: Duration) async throws -> Double {
        let timeoutTask = Task { [weak self] in
            try await Task.sleep(for: timeout)
            // Timeout conta como instabilidade: repete pela R8 (como 5xx).
            self?.finish(error: ProviderError.instavel)
        }
        defer { timeoutTask.cancel() }
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                lock.withLock { self.continuation = continuation }
                // Tarefa já cancelada antes de começar: o `onCancel` rodou sem
                // continuação para encerrar, então encerra aqui.
                if Task.isCancelled {
                    finish(error: CancellationError())
                    return
                }
                let utterance = AVSpeechUtterance(string: text)
                utterance.voice = voice
                synthesizer.write(utterance) { [self] buffer in
                    guard let pcm = buffer as? AVAudioPCMBuffer else { return }
                    if pcm.frameLength == 0 {
                        finish(error: nil)
                    } else {
                        lock.withLock {
                            guard !isFinished, writeError == nil else { return }
                            do { try writer.append(pcm) } catch { writeError = error }
                        }
                    }
                }
            }
        } onCancel: {
            finish(error: CancellationError())
        }
    }

    /// O sintetizador terminou (caso não entregue o buffer vazio final).
    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        finish(error: nil)
    }

    /// Encerra uma única vez: fecha o arquivo e devolve a duração, ou o erro.
    /// Chamadas seguintes (buffer vazio e `didFinish` chegam os dois) são ignoradas.
    private func finish(error: (any Error)?) {
        let outcome: (CheckedContinuation<Double, any Error>, Result<Double, any Error>)? = lock.withLock {
            guard let pending = continuation else { return nil }
            continuation = nil
            isFinished = true
            if let error { return (pending, .failure(error)) }
            if let writeError { return (pending, .failure(writeError)) }
            return (pending, Result { try writer.finish() })
        }
        guard let (pending, result) = outcome else { return }
        if case .failure = result {
            synthesizer.stopSpeaking(at: .immediate)
            // Arquivo parcial (erro, timeout, cancelamento) não fica no disco.
            try? FileManager.default.removeItem(at: url)
        }
        pending.resume(with: result)
    }
}
