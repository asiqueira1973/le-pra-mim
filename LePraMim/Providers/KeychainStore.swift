import Foundation
import Security

/// Erros do Keychain.
enum KeychainError: Error, Equatable {
    /// O sistema recusou a operação (código do `OSStatus`).
    case falha(OSStatus)
}

/// Guarda a chave de API de cada provedor no Keychain (princípio 2, seção 20.2).
/// - `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`: a geração continua com
///   o aparelho bloqueado e a chave não vai para backup nem para outro aparelho.
/// - `kSecAttrService = "lepramim.<provedor>"`.
/// A chave só sai daqui para montar o header da requisição ao host oficial.
/// Nunca é impressa, registrada, nem copiada para outro armazenamento.
struct KeychainStore: KeyAvailability {
    /// Conta fixa dentro do serviço de cada provedor.
    private static let account = "apiKey"

    /// Serviço do Keychain do provedor (seção 20.2).
    static func service(for provedor: Provedor) -> String {
        "lepramim.\(provedor.rawValue)"
    }

    /// Grava (ou troca) a chave do provedor.
    /// - Throws: `KeychainError` se o sistema recusar.
    func save(_ secret: String, for provedor: Provedor) throws {
        let data = Data(secret.utf8)
        let query = baseQuery(provedor)
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        ]
        let updateStatus = SecItemUpdate(query as CFDictionary, attributes as CFDictionary)
        if updateStatus == errSecItemNotFound {
            let addStatus = SecItemAdd(query.merging(attributes) { $1 } as CFDictionary, nil)
            guard addStatus == errSecSuccess else { throw KeychainError.falha(addStatus) }
        } else if updateStatus != errSecSuccess {
            throw KeychainError.falha(updateStatus)
        }
    }

    /// Lê a chave do provedor, ou nulo se não houver.
    func read(for provedor: Provedor) -> String? {
        var query = baseQuery(provedor)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(bytes: data, encoding: .utf8)
    }

    /// Apaga a chave do provedor ("Remover chave", critério 8.5).
    func delete(for provedor: Provedor) {
        SecItemDelete(baseQuery(provedor) as CFDictionary)
    }

    /// Há chave gravada para o provedor (`KeyAvailability`).
    func hasKey(for provedor: Provedor) -> Bool {
        read(for: provedor) != nil
    }

    /// Só os 4 últimos caracteres, com "••••" antes (T13, critério 8.5).
    func masked(for provedor: Provedor) -> String? {
        read(for: provedor).map(Self.mask)
    }

    /// Máscara de uma chave: "••••" + 4 últimos caracteres.
    static func mask(_ secret: String) -> String {
        "••••" + String(secret.suffix(4))
    }

    /// Acessibilidade gravada no item (para o teste conferir a seção 20.2).
    func accessibility(for provedor: Provedor) -> String? {
        var query = baseQuery(provedor)
        query[kSecReturnAttributes as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let attributes = result as? [String: Any] else { return nil }
        return attributes[kSecAttrAccessible as String] as? String
    }

    /// Consulta base: senha genérica, serviço do provedor, conta fixa.
    private func baseQuery(_ provedor: Provedor) -> [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service(for: provedor),
            kSecAttrAccount as String: Self.account
        ]
    }
}
