import Foundation

/// Limites de texto da regra R2 (spec, seção 11).
enum TextLimits {
    /// Mínimo de caracteres úteis (sem espaços) para salvar um item.
    static let minimumUsefulCharacters = 1
    /// Abaixo disto, um link mostra o aviso E3 com "Salvar mesmo assim".
    static let shortLinkWarning = 300
    /// Acima disto, com provedor pago, mostra o aviso A-CUSTO.
    static let longTextCostWarning = 30_000
    /// Acima disto, o texto é recusado com E5.
    static let maximumCharacters = 200_000
}
