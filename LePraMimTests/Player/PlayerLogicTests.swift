import SwiftData
import XCTest
@testable import LePraMim

/// Testes da lógica do player: linha do tempo (R6, R21), transcrição (R20) e
/// acompanhamento da escuta (R13, salvamento a cada 5 s).
final class PlayerLogicTests: XCTestCase {
    /// Trecho de teste; `duration` nula = ainda não pronto.
    private func chunk(_ order: Int, _ text: String, _ duration: Double?, skipped: Bool = false) -> TimelineChunk {
        TimelineChunk(id: UUID(), order: order, text: text, duration: duration,
                      fileURL: duration == nil ? nil : URL(fileURLWithPath: "/tmp/\(order).m4a"), skipped: skipped)
    }

    /// Critério 8.8: a barra usa a duração estimada (R6) até concluir e a real depois.
    func testDisplayDurationEstimatedUntilComplete() {
        let text = String(repeating: "a", count: 900)
        let partial = PlaybackTimeline(chunks: [chunk(0, text, 50), chunk(1, text, nil)], isComplete: false, totalCharacters: 1_800)
        XCTAssertEqual(partial.displayDuration, 120, accuracy: 0.001)
        let done = PlaybackTimeline(chunks: [chunk(0, text, 50), chunk(1, text, 55)], isComplete: true, totalCharacters: 1_800)
        XCTAssertEqual(done.displayDuration, 105, accuracy: 0.001)
    }

    /// R21: ±15 s atravessa limites de trecho e fica entre 0 e o fim.
    func testSkipCrossesChunks() {
        let timeline = PlaybackTimeline(chunks: [chunk(0, "a", 10), chunk(1, "b", 10), chunk(2, "c", 10)],
                                        isComplete: true, totalCharacters: 3)
        let forward = timeline.skip(from: 8, by: 15)
        XCTAssertEqual(forward, 23)
        XCTAssertEqual(timeline.locate(forward).index, 2)
        XCTAssertEqual(timeline.locate(forward).offset, 3, accuracy: 0.001)
        XCTAssertEqual(timeline.skip(from: 12, by: -15), 0)
        XCTAssertEqual(timeline.skip(from: 25, by: 15), 30)
        XCTAssertEqual(timeline.start(ofChunkAt: 2), 20)
    }

    /// R20: tempo de cada frase proporcional aos caracteres dentro do trecho,
    /// aplicado à duração real; a frase atual muda com o tempo.
    func testTranscriptSentenceTimingIsProportional() {
        let first = "Uma frase curta."
        let second = "Outra frase que é bem mais comprida que a primeira."
        let timeline = PlaybackTimeline(chunks: [chunk(0, first + " " + second, 20), chunk(1, "Fim do texto.", 5)],
                                        isComplete: true, totalCharacters: 80)
        let transcript = TranscriptTimeline(timeline: timeline)
        XCTAssertEqual(transcript.sentences.map(\.text), [first, second, "Fim do texto."])
        let total = Double(first.count + second.count)
        XCTAssertEqual(transcript.sentences[0].end, 20 * Double(first.count) / total, accuracy: 0.001)
        XCTAssertEqual(transcript.sentences[1].end, 20, accuracy: 0.001)
        XCTAssertEqual(transcript.sentences[2].start, 20, accuracy: 0.001)
        XCTAssertEqual(transcript.index(at: 1), 0)
        XCTAssertEqual(transcript.index(at: 19), 1)
        XCTAssertEqual(transcript.index(at: 21), 2)
        XCTAssertEqual(transcript.index(at: 99), 2)
    }

    /// E9: frases de trecho pulado ficam marcadas (cinza).
    func testSkippedChunkSentencesAreMarked() {
        let timeline = PlaybackTimeline(chunks: [chunk(0, "Normal.", 3), chunk(1, "Recusado.", 0.5, skipped: true)],
                                        isComplete: true, totalCharacters: 16)
        XCTAssertEqual(TranscriptTimeline(timeline: timeline).sentences.map(\.skipped), [false, true])
    }

    /// R13: `em_andamento` só depois de 10 s tocados; `concluido` a 95%;
    /// posição salva a cada 5 s.
    func testTrackerRules() {
        var tracker = PlaybackTracker(state: .naoOuvido)
        var saves = 0
        var states: [EstadoLeitura] = []
        for second in 1...12 {
            let update = tracker.advance(by: 1, position: Double(second), duration: 100)
            if update.savePosition { saves += 1 }
            if let state = update.state { states.append(state) }
        }
        XCTAssertEqual(states, [.emAndamento])
        XCTAssertEqual(saves, 2)
        let near = tracker.advance(by: 1, position: 95, duration: 100)
        XCTAssertEqual(near.state, .concluido)
        // Voltar ao início não desmarca.
        XCTAssertNil(tracker.advance(by: 1, position: 0, duration: 100).state)
        XCTAssertEqual(tracker.state, .concluido)
        XCTAssertNil(tracker.reachedEnd())
    }

    /// R13: chegar ao fim conclui mesmo sem passar dos 95% no relógio.
    func testReachingEndCompletes() {
        var tracker = PlaybackTracker(state: .emAndamento)
        XCTAssertEqual(tracker.reachedEnd(), .concluido)
    }

    /// Tempo ouvido vai para a `SessaoEscuta` do dia; posição e estado são gravados.
    @MainActor
    func testRepositoryRecordsListeningAndPosition() throws {
        let env = try DataTestEnvironment()
        let item = ItemBiblioteca(titulo: "Dom Casmurro", origem: .documento, texto: DataTestEnvironment.sampleText)
        try env.library.save(item)
        try env.library.addListening(item, seconds: 7)
        try env.library.addListening(item, seconds: 3)
        try env.library.updatePlayback(item, position: 42, state: .emAndamento)

        let sessions = try ModelContext(env.container).fetch(FetchDescriptor<SessaoEscuta>())
        XCTAssertEqual(sessions.count, 1)
        XCTAssertEqual(sessions.first?.segundosOuvidos, 10)
        XCTAssertEqual(sessions.first?.dia, Calendar.current.startOfDay(for: env.clock.now))
        let stored = try XCTUnwrap(try env.library.item(id: item.id))
        XCTAssertEqual(stored.posicaoSegundos, 42)
        XCTAssertEqual(stored.estadoLeitura, .emAndamento)
        XCTAssertEqual(stored.ultimaEscutaEm, env.clock.now)
    }

    /// Achado do verificador (R13): enquanto a geração não terminou, a
    /// duração é só estimada — 95% dela não conclui o item.
    func testTrackerDoesNotCompleteWhileGenerating() {
        var tracker = PlaybackTracker(state: .emAndamento)
        XCTAssertNil(tracker.advance(by: 1, position: 99, duration: 100, isComplete: false).state)
        XCTAssertEqual(tracker.advance(by: 1, position: 99, duration: 100, isComplete: true).state, .concluido)
    }

    /// Achado do verificador: tempo ouvido é tempo de relógio tocando, não de
    /// mídia — a 2× conta o real; tiques de seek (quase sem intervalo) e
    /// pausas longas não inflam a conta.
    func testListeningClockUsesWallTime() {
        var clock = ListeningClock()
        let start = Date(timeIntervalSince1970: 1_000)
        XCTAssertEqual(clock.delta(at: start), 0)
        XCTAssertEqual(clock.delta(at: start + 0.5), 0.5, accuracy: 0.001)
        XCTAssertEqual(clock.delta(at: start + 0.5001), 0.0001, accuracy: 0.001)
        XCTAssertEqual(clock.delta(at: start + 60), ListeningClock.maxDelta, accuracy: 0.001)
        clock.reset()
        XCTAssertEqual(clock.delta(at: start + 61), 0)
    }
}
