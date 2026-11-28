import Foundation

/// Identificador e pastas do App Group compartilhado entre o app e a Share
/// Extension (spec, seção 4). O identificador vem do Info.plist
/// (`AppGroupIdentifier`), preenchido pelo `project.yml`, para não ficar
/// repetido no código. Só Foundation: este arquivo também compila na extensão.
enum AppGroup {
    /// Devolve o identificador do App Group lido do Info.plist do target atual.
    /// Sem a chave, cai no valor padrão do projeto.
    static var identifier: String {
        Bundle.main.object(forInfoDictionaryKey: "AppGroupIdentifier") as? String
            ?? "group.com.dablab.lepramim"
    }

    /// Pasta raiz do App Group para o identificador informado. Se o sistema não
    /// devolver o container (ex.: target sem a capability), cai em
    /// Application Support, para nunca ficar sem onde gravar.
    static func containerURL(groupIdentifier: String = identifier) -> URL {
        if let url = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: groupIdentifier) {
            return url
        }
        return URL.applicationSupportDirectory
    }

    /// Container do App Group só se o sistema o resolver (sem o fallback). A
    /// Share Extension usa isto para mostrar SH2 em vez de gravar num lugar que
    /// o app nunca lê (R4).
    static func sharedContainerURL(groupIdentifier: String = identifier) -> URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: groupIdentifier)
    }

    /// Pasta `Inbox/` onde a Share Extension grava o que recebe (R4).
    static func inboxFolderURL(groupIdentifier: String = identifier) -> URL {
        containerURL(groupIdentifier: groupIdentifier).appending(path: "Inbox", directoryHint: .isDirectory)
    }
}
