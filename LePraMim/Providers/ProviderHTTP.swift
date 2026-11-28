import Foundation

/// Erros de chamada a um provedor de voz, com a copy da seção 15.
enum ProviderError: Error, Equatable, Sendable {
    /// 401/403: chave recusada (E7). Interrompe tudo, sem novas tentativas (R8).
    case chaveRecusada(Provedor)
    /// Conta sem saldo ou sem cota para voz (E13): OpenAI `insufficient_quota`,
    /// Gemini cota zero, ElevenLabs `quota_exceeded`. Não repete (R8).
    case semSaldo(Provedor)
    /// 429: limite do provedor; `retryAfter` em segundos, se veio (R8).
    case limite(retryAfter: Double?)
    /// 5xx, timeout ou resposta sem áudio (R8).
    case instavel
    /// 400 com o texto recusado (E9).
    case textoRecusado
    /// Sem internet (E1).
    case semConexao
    /// Resposta fora do formato esperado.
    case respostaInvalida
    /// 404: o modelo escolhido não existe mais (RK2). Não repete; a fila
    /// recarrega o catálogo e pede nova escolha (épico 8.7).
    case modeloIndisponivel

    /// Mensagem mostrada fora da geração (Ajustes, amostra), seção 15: E7 para
    /// chave recusada, E1 sem internet e E10 nos demais casos. Na geração, as
    /// mensagens são E8/E9 (R8). A chave nunca aparece aqui.
    func message(provedor: Provedor) -> String {
        switch self {
        case .chaveRecusada(let rejected):
            "A chave da \(rejected.displayName) foi recusada. Confira a chave em Ajustes > Voz > \(rejected.displayName)."
        case .semSaldo(let account):
            "Sua conta na \(account.displayName) está sem saldo ou sem cota para gerar voz. Confira o faturamento na sua conta."
        case .semConexao:
            ImportError.semConexao.message
        case .limite, .instavel, .textoRecusado, .respostaInvalida, .modeloIndisponivel:
            "A \(provedor.displayName) não respondeu. Tente de novo em instantes."
        }
    }
}

/// Cliente REST dos provedores (seção 4: `URLSession` com async/await, sem SDK).
/// Usa configuração efêmera — sem cache em disco de resposta (seção 20.2) — e
/// coloca a chave só no header pedido pelo provedor. A URL nunca leva a chave.
struct ProviderHTTP: Sendable {
    let provedor: Provedor
    /// Host oficial do provedor (seção 4); qualquer outro é recusado.
    let host: String
    private let session: URLSession

    /// Cria o cliente; testes passam uma configuração com `URLProtocol` falso.
    init(provedor: Provedor, host: String, configuration: URLSessionConfiguration = .ephemeral) {
        self.provedor = provedor
        self.host = host
        configuration.timeoutIntervalForRequest = 60
        configuration.urlCache = nil
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        // Sem redirecionamento: o URLSession reenviaria o header da chave ao
        // novo endereço, e nenhum outro host pode receber a chave (seção 20.2).
        self.session = URLSession(configuration: configuration, delegate: RefuseRedirects(), delegateQueue: nil)
    }

    /// Faz a requisição ao host oficial com a chave no header informado.
    /// - Parameters:
    ///   - path: caminho com query (sem host).
    ///   - authHeader: nome do header da chave (`x-goog-api-key`, `xi-api-key`).
    ///   - secret: a chave da pessoa, lida do Keychain por quem chama.
    ///   - authPrefix: prefixo do valor do header (`"Bearer "` na OpenAI).
    /// - Returns: o corpo e a resposta HTTP 2xx.
    /// - Throws: `ProviderError` conforme o status (R8, E7, E9, E1).
    func send(_ method: String = "GET", path: String, authHeader: String, secret: String,
              authPrefix: String = "", body: Data? = nil) async throws -> (Data, HTTPURLResponse) {
        let (data, http) = try await sendUnchecked(method, path: path, authHeader: authHeader, secret: secret,
                                                   authPrefix: authPrefix, body: body)
        if let error = Self.error(for: http, body: data, provedor: provedor) { throw error }
        return (data, http)
    }

    /// Igual a `send`, mas devolve qualquer status HTTP sem convertê-lo em
    /// erro, para quem precisa ler o corpo de um 401 (ElevenLabs).
    /// - Throws: só erros de transporte (E1, instável) e cancelamento.
    func sendUnchecked(_ method: String = "GET", path: String, authHeader: String, secret: String,
                       authPrefix: String = "", body: Data? = nil) async throws -> (Data, HTTPURLResponse) {
        guard let url = URL(string: "https://\(host)\(path)"), url.host() == host else {
            throw ProviderError.respostaInvalida
        }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.setValue(authPrefix + secret, forHTTPHeaderField: authHeader)
        if let body {
            request.httpBody = body
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch let error as URLError where error.code == .cancelled {
            // Requisição cancelada (cancelar geração, segundo plano expirou):
            // não é instabilidade e não pode contar tentativa (R8).
            throw CancellationError()
        } catch {
            throw Self.mapTransport(error)
        }
        guard let http = response as? HTTPURLResponse else { throw ProviderError.respostaInvalida }
        return (data, http)
    }

    /// Converte o status HTTP no erro da R8 (nulo para 2xx): 401/403 → E7,
    /// 429 → limite com `Retry-After`, 400 → texto recusado (E9), 404 →
    /// modelo indisponível (RK2), 5xx → instável; o resto, resposta inválida.
    /// O corpo distingue "sem saldo" (E13) de limite e de chave recusada.
    static func error(for response: HTTPURLResponse, body: Data = Data(), provedor: Provedor) -> ProviderError? {
        switch response.statusCode {
        case 200..<300: nil
        case 401, 403:
            if isOutOfCredit(body) { .semSaldo(provedor) } else { .chaveRecusada(provedor) }
        case 402: .semSaldo(provedor)
        case 429:
            if isOutOfCredit(body) { .semSaldo(provedor) } else { .limite(retryAfter: retryAfter(response)) }
        case 400: .textoRecusado
        case 404: .modeloIndisponivel
        case 500..<600: .instavel
        default: .respostaInvalida
        }
    }

    /// A resposta diz que a conta está sem saldo ou sem cota (E13), e não só
    /// que passou do limite por minuto.
    static func isOutOfCredit(_ body: Data) -> Bool {
        guard let text = String(bytes: body, encoding: .utf8)?.lowercased() else { return false }
        if text.contains("insufficient_quota") || text.contains("quota_exceeded") { return true }
        // Gemini: cota do plano igual a zero ("limit: 0" ou "quotaValue": "0").
        return text.range(of: #"limit:\s*0\b"#, options: .regularExpression) != nil
            || text.range(of: #""quotavalue"\s*:\s*"0""#, options: .regularExpression) != nil
    }

    /// Erro de transporte: sem internet → E1; timeout e demais → instável (R8).
    static func mapTransport(_ error: any Error) -> ProviderError {
        let offline: Set<URLError.Code> = [.notConnectedToInternet, .networkConnectionLost, .dataNotAllowed]
        if let urlError = error as? URLError, offline.contains(urlError.code) { return .semConexao }
        return .instavel
    }

    /// Lê o header `Retry-After` em segundos, se houver (R8).
    static func retryAfter(_ response: HTTPURLResponse) -> Double? {
        response.value(forHTTPHeaderField: "Retry-After").flatMap(Double.init)
    }
}

/// Recusa todo redirecionamento: a resposta 3xx volta para quem chamou, que a
/// trata como resposta inválida, e a chave nunca segue para outro endereço
/// (seção 20.2).
private final class RefuseRedirects: NSObject, URLSessionTaskDelegate {
    /// Não segue o redirecionamento.
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest) async -> URLRequest? {
        nil
    }
}
