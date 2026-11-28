import Foundation

/// Um trecho na linha do tempo do player (sem objetos do SwiftData).
struct TimelineChunk: Sendable, Equatable, Identifiable {
    let id: UUID
    let order: Int
    let text: String
    /// Duração real, nula enquanto o trecho não está pronto.
    let duration: Double?
    /// Arquivo do trecho pronto.
    let fileURL: URL?
    /// Trecho pulado (E9): cinza na transcrição.
    let skipped: Bool

    /// Pronto para tocar.
    var isReady: Bool { duration != nil && fileURL != nil }

    /// Duração usada na linha do tempo: a real, ou a estimada pela R6.
    var timelineDuration: Double { duration ?? Estimates.segundos(caracteres: text.count) }
}

/// Linha do tempo global sobre os trechos (`Player`, R21): cada trecho começa
/// onde o anterior termina; o player só avança em ordem (R7).
struct PlaybackTimeline: Sendable, Equatable {
    /// Trechos em ordem.
    let chunks: [TimelineChunk]
    /// A geração terminou (todos os trechos prontos).
    let isComplete: Bool
    /// Caracteres do item, para a duração estimada total (R6).
    let totalCharacters: Int

    /// Duração da barra de progresso: a estimada pela R6 até a geração
    /// concluir; a real (soma dos trechos) depois (critério 8.8).
    var displayDuration: Double {
        isComplete ? chunks.reduce(0) { $0 + ($1.duration ?? 0) } : Estimates.segundos(caracteres: totalCharacters)
    }

    /// Fim da linha do tempo (soma das durações reais ou estimadas).
    var endTime: Double { chunks.reduce(0) { $0 + $1.timelineDuration } }

    /// Instante global em que o trecho de índice `index` começa.
    func start(ofChunkAt index: Int) -> Double {
        chunks.prefix(index).reduce(0) { $0 + $1.timelineDuration }
    }

    /// Trecho e deslocamento dentro dele para um instante global.
    func locate(_ time: Double) -> (index: Int, offset: Double) {
        var remaining = max(0, time)
        for (index, chunk) in chunks.enumerated() {
            if remaining < chunk.timelineDuration || index == chunks.count - 1 {
                return (index, min(remaining, chunk.timelineDuration))
            }
            remaining -= chunk.timelineDuration
        }
        return (0, 0)
    }

    /// Instante global depois de pular `delta` segundos (±15 s, R21),
    /// atravessando trechos e preso entre 0 e o fim.
    func skip(from time: Double, by delta: Double) -> Double {
        min(max(0, time + delta), endTime)
    }

    /// Fração da barra de progresso (0…1) para um instante global.
    func progress(at time: Double) -> Double {
        let total = displayDuration
        return total > 0 ? min(1, max(0, time / total)) : 0
    }
}
