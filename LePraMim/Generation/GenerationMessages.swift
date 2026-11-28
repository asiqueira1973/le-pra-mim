import Foundation

/// Códigos de erro gravados em `GeracaoAudio.erroCodigo` e `Trecho.erroCodigo`.
enum GenerationErrorCode {
    static let chaveRecusada = "chave_recusada"
    static let tentativasEsgotadas = "tentativas_esgotadas"
    static let textoRecusado = "texto_recusado"
    static let semConexao = "sem_conexao"
    static let modeloIndisponivel = "modelo_indisponivel"
    static let semSaldo = "sem_saldo"
    /// Trecho pulado pela pessoa (E9 "Pular trecho"): fica cinza na transcrição.
    static let pulado = "pulado"
}

/// Mensagens da geração, com a copy da seção 15. Nunca contêm a chave.
enum GenerationMessages {
    /// E7 — chave recusada.
    static func chaveRecusada(_ provedor: Provedor) -> String {
        "A chave da \(provedor.displayName) foi recusada. Confira a chave em Ajustes > Voz > \(provedor.displayName)."
    }

    /// E8 — tentativas esgotadas.
    static func tentativasEsgotadas(_ provedor: Provedor) -> String {
        "A \(provedor.displayName) não respondeu depois de 3 tentativas. "
            + "A geração foi pausada e nada do que já ficou pronto foi perdido."
    }

    /// E9 — texto recusado.
    static func textoRecusado(_ provedor: Provedor) -> String {
        "A \(provedor.displayName) recusou um trecho deste texto."
    }

    /// E11 — modelo indisponível (RK2). Aprovada em 28/11/2026.
    static func modeloIndisponivel(_ provedor: Provedor) -> String {
        "O modelo escolhido não está mais disponível na \(provedor.displayName). "
            + "Escolha outro em Ajustes > Voz > \(provedor.displayName)."
    }

    /// G1 — progresso: "Gerando áudio — parte 4 de 12".
    static func progresso(_ prontos: Int, de total: Int) -> String {
        "Gerando áudio — parte \(prontos) de \(total)"
    }

    /// N1 — notificação de geração pausada.
    static func notificacaoPausada(_ titulo: String) -> String {
        "Geração pausada: \(titulo)"
    }

    /// Código e mensagem para o erro do provedor que encerrou as tentativas (R8).
    /// - Returns: `pause` falso quando a geração deve falhar (401/403).
    static func outcome(for error: ProviderError, provedor: Provedor) -> (pause: Bool, code: String, message: String) {
        switch error {
        case .chaveRecusada:
            (false, GenerationErrorCode.chaveRecusada, chaveRecusada(provedor))
        case .textoRecusado:
            (true, GenerationErrorCode.textoRecusado, textoRecusado(provedor))
        case .semConexao:
            (true, GenerationErrorCode.semConexao, ImportError.semConexao.message)
        case .modeloIndisponivel:
            (true, GenerationErrorCode.modeloIndisponivel, modeloIndisponivel(provedor))
        case .semSaldo:
            // Pausa: com saldo de volta, "Retomar" segue de onde parou (E13).
            (true, GenerationErrorCode.semSaldo, error.message(provedor: provedor))
        case .limite, .instavel, .respostaInvalida:
            (true, GenerationErrorCode.tentativasEsgotadas, tentativasEsgotadas(provedor))
        }
    }
}
