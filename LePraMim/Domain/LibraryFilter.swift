/// Filtros da Biblioteca (T2, critério 8.9).
enum LibraryFilter: String, CaseIterable, Identifiable, Sendable {
    case todos
    case naoOuvidos
    case emAndamento
    case concluidos

    var id: String { rawValue }

    /// Rótulo do controle segmentado (T2).
    var title: String {
        switch self {
        case .todos: "Todos"
        case .naoOuvidos: "Não ouvidos"
        case .emAndamento: "Em andamento"
        case .concluidos: "Concluídos"
        }
    }

    /// Diz se o estado de leitura passa no filtro.
    func matches(_ state: EstadoLeitura) -> Bool {
        switch self {
        case .todos: true
        case .naoOuvidos: state == .naoOuvido
        case .emAndamento: state == .emAndamento
        case .concluidos: state == .concluido
        }
    }
}
