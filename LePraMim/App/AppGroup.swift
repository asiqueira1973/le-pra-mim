import Foundation

/// Identificador e pastas do App Group compartilhado entre o app e a Share
/// Extension (spec, seção 4). O identificador vem do Info.plist
/// (`AppGroupIdentifier`), preenchido pelo `project.yml`, para não ficar
/// repetido no código.
enum AppGroup {
    /// Devolve o identificador do App Group lido do Info.plist do target atual.
    /// Sem a chave, cai no valor padrão do projeto.
    static var identifier: String {
        Bundle.main.object(forInfoDictionaryKey: "AppGroupIdentifier") as? String
            ?? "group.com.dablab.lepramim"
    }
}
