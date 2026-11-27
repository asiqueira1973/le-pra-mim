import SwiftData

/// Plano de migração do schema (spec, seção 7). Começa só com a V1 e sem
/// estágios; cada nova versão entra aqui com um `MigrationStage`.
enum LePraMimMigrationPlan: SchemaMigrationPlan {
    /// Versões do schema, da mais antiga para a mais nova.
    static var schemas: [any VersionedSchema.Type] { [SchemaV1.self] }

    /// Estágios entre versões; vazio enquanto só existe a V1.
    static var stages: [MigrationStage] { [] }
}
