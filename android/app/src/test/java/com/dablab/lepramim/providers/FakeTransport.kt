package com.dablab.lepramim.providers

import java.util.Collections

/**
 * Transporte HTTP falso para os testes (equivale ao `FakeURLProtocol` do iOS): registra as
 * requisições e responde pelo [handler]. Nada vai para a rede.
 */
class FakeTransport(private val handler: (HttpRequest) -> HttpResponse) : HttpTransport {
    /** Requisições recebidas, em ordem. */
    val requests: MutableList<HttpRequest> = Collections.synchronizedList(mutableListOf())

    /** Registra e responde. */
    override suspend fun execute(request: HttpRequest): HttpResponse {
        requests += request
        return handler(request)
    }

    companion object {
        /** Resposta com status, corpo e headers. */
        fun response(status: Int = 200, body: String = "", headers: Map<String, String> = emptyMap()) =
            HttpResponse(status, headers.mapKeys { it.key.lowercase() }, body.toByteArray())

        /** Resposta com corpo binário. */
        fun bytes(body: ByteArray, status: Int = 200) = HttpResponse(status, emptyMap(), body)
    }
}

/** Caminho + query de uma URL registrada. */
val HttpRequest.pathAndQuery: String get() = java.net.URL(url).let { it.path + (it.query?.let { q -> "?$q" } ?: "") }

/** Só o caminho. */
val HttpRequest.path: String get() = java.net.URL(url).path

/** Só a query, ou nula. */
val HttpRequest.query: String? get() = java.net.URL(url).query
