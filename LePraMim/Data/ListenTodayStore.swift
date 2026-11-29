import Foundation

/// A fila "Ouvir hoje" (R25, épico 8.14): ids dos itens, na ordem de escuta.
/// É uma lista de interface, não dado do item: fica no `UserDefaults` do App
/// Group, como o `NewBadgeStore`, sem mudar o schema publicado.
struct ListenTodayStore {
    private static let key = "ouvirHoje"
    private let defaults: UserDefaults

    /// Usa o `UserDefaults` do App Group (ou outro, nos testes).
    init(defaults: UserDefaults = UserDefaults(suiteName: AppGroup.identifier) ?? .standard) {
        self.defaults = defaults
    }

    /// Ids na ordem da fila.
    var ids: [UUID] {
        (defaults.stringArray(forKey: Self.key) ?? []).compactMap(UUID.init(uuidString:))
    }

    /// Diz se o item está na fila.
    func contains(_ id: UUID) -> Bool { ids.contains(id) }

    /// Põe o item no fim da fila; se já estiver, não duplica.
    func add(_ id: UUID) {
        guard !contains(id) else { return }
        save(ids + [id])
    }

    /// Tira o item da fila (remover, apagar ou arquivar).
    func remove(_ id: UUID) { save(ids.filter { $0 != id }) }

    /// Reordena (arrastar na T24), com a semântica do `onMove` do SwiftUI.
    func move(fromOffsets source: IndexSet, toOffset destination: Int) {
        var list = ids
        let moving = source.sorted().map { list[$0] }
        for index in source.sorted(by: >) { list.remove(at: index) }
        let before = source.filter { $0 < destination }.count
        list.insert(contentsOf: moving, at: destination - before)
        save(list)
    }

    /// Reordenar pela posição na tela da T24: aplica o arrasto à lista que a
    /// tela mostra e grava essa ordem (ids escondidos — apagados ou
    /// arquivados — saem), para a posição na tela e na fila baterem.
    func move(visible: [UUID], fromOffsets source: IndexSet, toOffset destination: Int) {
        save(visible)
        move(fromOffsets: source, toOffset: destination)
    }

    /// "Limpar lista" (OH6): esvazia a fila; os itens ficam na Biblioteca.
    func clear() { save([]) }

    /// Tira da fila os ids que não existem mais ou foram arquivados.
    /// - Parameter valid: ids de itens ativos da Biblioteca.
    func prune(keeping valid: Set<UUID>) {
        let kept = ids.filter(valid.contains)
        if kept != ids { save(kept) }
    }

    /// Grava a lista.
    private func save(_ list: [UUID]) {
        defaults.set(list.map(\.uuidString), forKey: Self.key)
    }
}
