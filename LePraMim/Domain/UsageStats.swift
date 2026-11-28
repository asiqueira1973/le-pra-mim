import Foundation

/// Gasto estimado de um provedor (T17, R10).
struct ProviderSpend: Sendable, Equatable, Identifiable {
    let provedor: Provedor
    var monthUSD: Double = 0
    var totalUSD: Double = 0
    var monthCredits: Int = 0
    var totalCredits: Int = 0

    var id: Provedor { provedor }

    /// Texto da linha: "Grátis" (voz do iPhone), créditos (ElevenLabs, A9) ou
    /// US$ — mês e total.
    var displayText: String {
        switch provedor {
        case .vozIphone:
            "Grátis"
        case .elevenlabs:
            "\(Estimates.inteiro(monthCredits)) créditos no mês · \(Estimates.inteiro(totalCredits)) no total"
        case .openai, .gemini:
            "US$ \(Estimates.centavos(monthUSD)) no mês · US$ \(Estimates.centavos(totalUSD)) no total"
        }
    }
}

/// Números da tela Uso (T17, critério 8.9): tempo ouvido e gasto estimado.
struct UsageStats: Sendable, Equatable {
    var totalSeconds = 0.0
    var todaySeconds = 0.0
    var weekSeconds = 0.0
    var daysWithListening = 0
    var spend: [ProviderSpend] = []

    /// Calcula a partir das sessões (dia, segundos) e dos registros de gasto.
    /// - Semana começa no domingo, no fuso local (critério 8.9).
    /// - Mês = mês civil local (R10).
    /// - Provedores listados na ordem dos Ajustes, mesmo sem gasto.
    static func compute(sessions: [(day: Date, seconds: Double)],
                        spends: [(provedor: Provedor, usd: Double?, credits: Int?, date: Date)],
                        providers: [Provedor], now: Date, calendar base: Calendar = .current) -> UsageStats {
        var calendar = base
        calendar.firstWeekday = 1
        var stats = UsageStats()
        let today = calendar.startOfDay(for: now)
        let weekStart = calendar.dateInterval(of: .weekOfYear, for: now)?.start ?? today
        var days = Set<Date>()
        for session in sessions where session.seconds > 0 {
            stats.totalSeconds += session.seconds
            let day = calendar.startOfDay(for: session.day)
            days.insert(day)
            if day == today { stats.todaySeconds += session.seconds }
            if day >= weekStart { stats.weekSeconds += session.seconds }
        }
        stats.daysWithListening = days.count
        var byProvider = Dictionary(uniqueKeysWithValues: providers.map { ($0, ProviderSpend(provedor: $0)) })
        for spend in spends {
            var entry = byProvider[spend.provedor] ?? ProviderSpend(provedor: spend.provedor)
            let thisMonth = calendar.isDate(spend.date, equalTo: now, toGranularity: .month)
            entry.totalUSD += spend.usd ?? 0
            entry.totalCredits += spend.credits ?? 0
            if thisMonth {
                entry.monthUSD += spend.usd ?? 0
                entry.monthCredits += spend.credits ?? 0
            }
            byProvider[spend.provedor] = entry
        }
        stats.spend = providers.compactMap { byProvider[$0] }
        return stats
    }

    /// Tempo legível: "2 h 15 min", "15 min", "0 min".
    static func duration(_ seconds: Double) -> String {
        let minutes = Int(seconds / 60)
        return minutes >= 60 ? "\(minutes / 60) h \(minutes % 60) min" : "\(minutes) min"
    }
}
