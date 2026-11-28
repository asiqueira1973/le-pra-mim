import Foundation

/// Espera entre tentativas; o real usa `Task.sleep`, os testes registram.
protocol RetrySleeper: Sendable {
    /// Espera os segundos informados.
    func sleep(seconds: Double) async throws
}

/// Espera de verdade.
struct TaskSleeper: RetrySleeper {
    /// `Task.sleep` pelos segundos informados.
    func sleep(seconds: Double) async throws {
        try await Task.sleep(for: .seconds(seconds))
    }
}

/// Política de erros e tentativas (regra R8, `Generation/RetryPolicy`).
struct RetryPolicy: Sendable {
    /// Esperas antes de cada nova tentativa (R8): a primeira chamada mais três.
    static let delays: [Double] = [2, 6, 18]

    let sleeper: any RetrySleeper

    /// Cria a política com o relógio de espera (padrão: real).
    init(sleeper: any RetrySleeper = TaskSleeper()) {
        self.sleeper = sleeper
    }

    /// Diz se o erro merece nova tentativa: 429, 5xx, timeout e resposta sem
    /// áudio (`instavel`). Chave recusada (401/403), texto recusado (400),
    /// sem internet e modelo inexistente não repetem.
    static func isRetryable(_ error: any Error) -> Bool {
        switch error as? ProviderError {
        case .limite, .instavel: true
        default: false
        }
    }

    /// Roda a operação com até 3 novas tentativas, esperando 2 s, 6 s e 18 s,
    /// ou o `Retry-After` do provedor se for maior (R8).
    /// - Parameter onRetry: avisado antes de cada nova tentativa (conta `tentativas`).
    /// - Throws: o último erro, se as tentativas acabarem ou o erro não repetir.
    func run<T: Sendable>(onRetry: @Sendable (Int) async -> Void = { _ in },
                          _ operation: @Sendable () async throws -> T) async throws -> T {
        var attempt = 0
        while true {
            do {
                return try await operation()
            } catch {
                guard Self.isRetryable(error), attempt < Self.delays.count else { throw error }
                // Interrompido (cancelar, segundo plano expirou): não conta tentativa.
                try Task.checkCancellation()
                var wait = Self.delays[attempt]
                if case .limite(let retryAfter)? = error as? ProviderError, let retryAfter, retryAfter > wait {
                    wait = retryAfter
                }
                attempt += 1
                await onRetry(attempt)
                try await sleeper.sleep(seconds: wait)
            }
        }
    }
}
