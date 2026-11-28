import Foundation
import NaturalLanguage

/// Uma frase da transcrição com o tempo dela na linha do tempo global.
struct TranscriptSentence: Sendable, Equatable, Identifiable {
    let id: Int
    let chunkOrder: Int
    let text: String
    let start: Double
    let end: Double
    /// Frase de trecho pulado (E9): cinza.
    let skipped: Bool
}

/// Sincronia da transcrição (regra R20, `Player/TranscriptTimeline`): dentro de
/// cada trecho, o tempo de cada frase é proporcional ao número de caracteres
/// dela sobre o total do trecho, aplicado à duração real do trecho (estimada,
/// enquanto não está pronto). Destaque por frase; não é exato por palavra.
struct TranscriptTimeline: Sendable, Equatable {
    let sentences: [TranscriptSentence]

    /// Monta as frases de todos os trechos sobre a linha do tempo.
    init(timeline: PlaybackTimeline) {
        var result: [TranscriptSentence] = []
        for (index, chunk) in timeline.chunks.enumerated() {
            let pieces = Self.sentences(in: chunk.text)
            let total = max(1, pieces.reduce(0) { $0 + $1.count })
            var cursor = timeline.start(ofChunkAt: index)
            for piece in pieces {
                let length = chunk.timelineDuration * Double(piece.count) / Double(total)
                result.append(TranscriptSentence(id: result.count, chunkOrder: chunk.order, text: piece,
                                                 start: cursor, end: cursor + length, skipped: chunk.skipped))
                cursor += length
            }
        }
        sentences = result
    }

    /// Índice da frase tocando no instante global, ou nulo antes do início.
    func index(at time: Double) -> Int? {
        guard !sentences.isEmpty else { return nil }
        if let found = sentences.firstIndex(where: { time >= $0.start && time < $0.end }) { return found }
        return time >= (sentences.last?.end ?? 0) ? sentences.count - 1 : nil
    }

    /// Frases do trecho (`NLTokenizer(.sentence)`), sem espaços nas pontas;
    /// parágrafos sem frase detectada viram uma frase só.
    static func sentences(in text: String) -> [String] {
        let tokenizer = NLTokenizer(unit: .sentence)
        tokenizer.string = text
        var pieces: [String] = []
        tokenizer.enumerateTokens(in: text.startIndex..<text.endIndex) { range, _ in
            let piece = text[range].trimmingCharacters(in: .whitespacesAndNewlines)
            if !piece.isEmpty { pieces.append(piece) }
            return true
        }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        return pieces.isEmpty && !trimmed.isEmpty ? [trimmed] : pieces
    }
}
