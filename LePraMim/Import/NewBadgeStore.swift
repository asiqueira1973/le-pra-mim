import Foundation

/// Itens com o selo "Novo" (vindos do Compartilhar, épico 8.2). O selo some
/// ao abrir o item (A11). É preferência de interface, não dado do item: fica
/// no `UserDefaults` do App Group (seção 7, "onde ficam as preferências"), sem
/// mudar o schema.
struct NewBadgeStore {
    private static let key = "itensNovos"
    private let defaults: UserDefaults

    /// Usa o `UserDefaults` do App Group (ou outro, nos testes).
    init(defaults: UserDefaults = UserDefaults(suiteName: AppGroup.identifier) ?? .standard) {
        self.defaults = defaults
    }

    /// Ids dos itens com selo.
    var ids: Set<UUID> {
        Set((defaults.stringArray(forKey: Self.key) ?? []).compactMap(UUID.init(uuidString:)))
    }

    /// Diz se o item mostra o selo "Novo".
    func isNew(_ id: UUID) -> Bool { ids.contains(id) }

    /// Põe o selo no item.
    func mark(_ id: UUID) { save(ids.union([id])) }

    /// Tira o selo (ao abrir o item, A11, ou ao apagar).
    func clear(_ id: UUID) { save(ids.subtracting([id])) }

    /// Grava a lista de ids.
    private func save(_ ids: Set<UUID>) {
        defaults.set(ids.map(\.uuidString).sorted(), forKey: Self.key)
    }
}
