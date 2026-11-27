import Foundation

/// Relógio injetável (spec, seção 22) para testar R8, R10 e R13 sem esperar
/// o tempo passar. O nome evita conflito com o `Clock` da biblioteca padrão.
protocol AppClock: Sendable {
    /// Instante atual.
    var now: Date { get }
}

/// Relógio de verdade, usado pelo app.
struct SystemClock: AppClock {
    /// Devolve `Date()`.
    var now: Date { Date() }
}
