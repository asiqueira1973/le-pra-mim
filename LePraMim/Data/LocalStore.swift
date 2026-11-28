import Foundation
import SwiftData

/// Onde o app e a Share Extension guardam dados: o container do App Group
/// (spec, seção 4).
enum LocalStore {
    /// Nome do arquivo do SwiftData dentro do App Group.
    static let storeFileName = "LePraMim.store"

    /// Pasta raiz do App Group (ver `AppGroup.containerURL`).
    static func containerURL(groupIdentifier: String = AppGroup.identifier) -> URL {
        AppGroup.containerURL(groupIdentifier: groupIdentifier)
    }

    /// Caminho do arquivo do SwiftData. O app e a extensão chegam ao mesmo
    /// caminho porque leem o mesmo identificador de App Group (critério 8.1).
    static func storeURL(groupIdentifier: String = AppGroup.identifier) -> URL {
        containerURL(groupIdentifier: groupIdentifier).appending(path: storeFileName)
    }

    /// Pasta `Audio/` com um arquivo por trecho (seção 4).
    static func audioFolderURL(groupIdentifier: String = AppGroup.identifier) -> URL {
        containerURL(groupIdentifier: groupIdentifier).appending(path: "Audio", directoryHint: .isDirectory)
    }

    /// Pasta `Inbox/` onde a Share Extension grava o que recebe (R4).
    static func inboxFolderURL(groupIdentifier: String = AppGroup.identifier) -> URL {
        AppGroup.inboxFolderURL(groupIdentifier: groupIdentifier)
    }

    /// Cria o `ModelContainer` com a `SchemaV1` e o plano de migração.
    /// - Parameter inMemory: `true` para testes e para o modo `-demoData`
    ///   (seção 22.2), que nunca toca o disco.
    /// - Returns: o container pronto para uso.
    static func makeContainer(inMemory: Bool = false) throws -> ModelContainer {
        let schema = Schema(versionedSchema: SchemaV1.self)
        let configuration: ModelConfiguration
        if inMemory {
            configuration = ModelConfiguration(schema: schema, isStoredInMemoryOnly: true)
        } else {
            configuration = ModelConfiguration(schema: schema, url: storeURL())
        }
        return try ModelContainer(for: schema, migrationPlan: LePraMimMigrationPlan.self, configurations: configuration)
    }
}
