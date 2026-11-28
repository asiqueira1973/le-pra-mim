import Foundation

/// Trocas de voz em andamento (R14): geração nova → item cuja geração ela vai
/// substituir. A geração nova fica sem item até o trecho 0 ficar pronto
/// (o item tem 0..1 geração, seção 7.3); o vínculo fica aqui, no `UserDefaults`
/// do App Group, para não mudar o schema publicado.
struct ReplacementRegistry: Sendable {
    private static let key = "substituicoesDeGeracao"
    private let suiteName: String?

    /// Usa o App Group (ou uma suíte de teste).
    init(suiteName: String? = AppGroup.identifier) {
        self.suiteName = suiteName
    }

    /// Item que a geração vai substituir, se for uma troca de voz.
    func itemID(forGeneration generationID: UUID) -> UUID? {
        all[generationID.uuidString].flatMap(UUID.init(uuidString:))
    }

    /// Gerações novas ligadas a cada item.
    var pendingGenerations: [UUID] {
        all.keys.compactMap(UUID.init(uuidString:))
    }

    /// Registra a troca.
    func register(generationID: UUID, itemID: UUID) {
        var map = all
        map[generationID.uuidString] = itemID.uuidString
        defaults.set(map, forKey: Self.key)
    }

    /// Remove a troca (concluída ou cancelada).
    func remove(generationID: UUID) {
        var map = all
        map[generationID.uuidString] = nil
        defaults.set(map, forKey: Self.key)
    }

    /// Mapa gravado.
    private var all: [String: String] {
        defaults.dictionary(forKey: Self.key) as? [String: String] ?? [:]
    }

    /// `UserDefaults` da suíte.
    private var defaults: UserDefaults {
        suiteName.flatMap(UserDefaults.init(suiteName:)) ?? .standard
    }
}
