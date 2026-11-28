/// Quando o áudio de um item pode ser exportado (R15, seção 20.4).
enum AudioExportPolicy {
    /// Só com geração `concluida` e provedor diferente da voz do iPhone: as
    /// vozes do sistema são da Apple e servem só para reprodução no app.
    static func canExport(status: StatusGeracao?, provedor: Provedor?) -> Bool {
        status == .concluida && provedor != nil && provedor != .vozIphone
    }

    /// Mesmo critério, a partir da geração do item.
    static func canExport(_ generation: GeracaoAudio?) -> Bool {
        canExport(status: generation?.status, provedor: generation?.provedor)
    }
}
