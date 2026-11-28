import Foundation

/// O que o player precisa gravar depois de um avanço de reprodução.
struct TrackerUpdate: Equatable {
    /// Novo estado de leitura, se mudou (R13).
    var state: EstadoLeitura?
    /// Hora de salvar a posição (a cada 5 s, critério 8.8).
    var savePosition = false
    /// Segundos realmente ouvidos a somar na sessão do dia.
    var listened: Double = 0
}

/// Regras de acompanhamento da escuta (`Player/PlaybackTracker`):
/// - R13: `em_andamento` ao passar de 10 s tocados; `concluido` ao chegar a
///   95% da duração ou ao fim; voltar ao início não desmarca `concluido`.
/// - Posição salva a cada 5 s tocando (e ao pausar, por quem chama).
/// - Tempo realmente tocado, não a posição, vai para a `SessaoEscuta`.
struct PlaybackTracker {
    /// Segundos tocados para virar `em_andamento` (R13).
    static let inProgressAfter = 10.0
    /// Fração da duração para virar `concluido` (R13).
    static let completedFraction = 0.95
    /// Intervalo de salvamento da posição (critério 8.8).
    static let saveInterval = 5.0

    private(set) var state: EstadoLeitura
    private(set) var playedSeconds = 0.0
    private var sinceSave = 0.0

    /// Começa com o estado gravado do item.
    init(state: EstadoLeitura) {
        self.state = state
    }

    /// Registra `delta` segundos tocados que levaram a `position`, numa
    /// duração total `duration`. Enquanto a geração não terminou
    /// (`isComplete` falso), a duração é só estimada e os 95% não concluem.
    mutating func advance(by delta: Double, position: Double, duration: Double, isComplete: Bool = true) -> TrackerUpdate {
        var update = TrackerUpdate()
        guard delta > 0 else { return update }
        playedSeconds += delta
        sinceSave += delta
        update.listened = delta
        if state == .naoOuvido, playedSeconds > Self.inProgressAfter {
            state = .emAndamento
            update.state = .emAndamento
        }
        if state != .concluido, isComplete, duration > 0, position >= duration * Self.completedFraction {
            state = .concluido
            update.state = .concluido
        }
        if sinceSave >= Self.saveInterval {
            sinceSave = 0
            update.savePosition = true
        }
        return update
    }

    /// Chegou ao fim do áudio: `concluido` (R13).
    mutating func reachedEnd() -> EstadoLeitura? {
        guard state != .concluido else { return nil }
        state = .concluido
        return .concluido
    }

    /// Meia-noite local do dia, chave da `SessaoEscuta`.
    static func day(of date: Date, calendar: Calendar = .current) -> Date {
        calendar.startOfDay(for: date)
    }
}

/// Relógio do tempo ouvido: mede o tempo de relógio entre tiques enquanto o
/// player toca (seção 7.2: "tempo real tocado", não a posição), sem contar
/// pausas longas (teto por tique).
struct ListeningClock {
    /// Maior intervalo contado entre dois tiques.
    static let maxDelta = 1.0
    private var last: Date?

    /// Segundos de relógio desde o último tique (0 no primeiro).
    mutating func delta(at now: Date) -> Double {
        defer { last = now }
        guard let last else { return 0 }
        return min(max(0, now.timeIntervalSince(last)), Self.maxDelta)
    }

    /// Recomeça (ao pausar ou trocar de item).
    mutating func reset() {
        last = nil
    }
}
