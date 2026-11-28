import Foundation

/// `URLProtocol` falso (seção 20.5): responde às requisições dos provedores
/// sem rede, com respostas gravadas no teste, e registra o que foi pedido.
final class FakeURLProtocol: URLProtocol, @unchecked Sendable {
    /// Resposta simulada: status, corpo e headers; ou um erro de transporte.
    struct Stub {
        var status = 200
        var body = Data()
        var headers: [String: String] = [:]
        var error: URLError?
        /// Redireciona para esta URL em vez de responder.
        var redirectTo: URL?
    }

    private static let lock = NSLock()
    nonisolated(unsafe) private static var handler: (@Sendable (URLRequest) -> Stub)?
    nonisolated(unsafe) private static var recorded: [URLRequest] = []

    /// Configuração de `URLSession` que passa por este protocolo.
    static func configuration(_ handler: @escaping @Sendable (URLRequest) -> Stub) -> URLSessionConfiguration {
        lock.withLock {
            self.handler = handler
            recorded = []
        }
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [FakeURLProtocol.self]
        return configuration
    }

    /// Requisições feitas desde a última configuração.
    static var requests: [URLRequest] { lock.withLock { recorded } }

    /// Atende qualquer requisição.
    override static func canInit(with request: URLRequest) -> Bool { true }

    /// Sem canonicalização.
    override static func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    /// Responde com o stub do handler.
    override func startLoading() {
        let stub = Self.lock.withLock { () -> Stub in
            Self.recorded.append(request)
            return Self.handler?(request) ?? Stub(status: 404)
        }
        if let error = stub.error {
            client?.urlProtocol(self, didFailWithError: error)
            return
        }
        if let target = stub.redirectTo, let url = request.url,
           let redirect = HTTPURLResponse(url: url, statusCode: 302, httpVersion: "HTTP/1.1",
                                          headerFields: ["Location": target.absoluteString]) {
            var next = request
            next.url = target
            client?.urlProtocol(self, wasRedirectedTo: next, redirectResponse: redirect)
            client?.urlProtocol(self, didReceive: redirect, cacheStoragePolicy: .notAllowed)
            client?.urlProtocolDidFinishLoading(self)
            return
        }
        guard let url = request.url,
              let response = HTTPURLResponse(url: url, statusCode: stub.status, httpVersion: "HTTP/1.1", headerFields: stub.headers)
        else { return }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: stub.body)
        client?.urlProtocolDidFinishLoading(self)
    }

    /// Nada a cancelar.
    override func stopLoading() {}
}

/// Corpo JSON a partir de um literal.
func json(_ text: String) -> Data { Data(text.utf8) }
