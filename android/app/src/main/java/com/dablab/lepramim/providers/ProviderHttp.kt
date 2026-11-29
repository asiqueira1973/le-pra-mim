package com.dablab.lepramim.providers

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.dablab.lepramim.data.Provedor
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Uma requisição HTTP a um provedor. A chave vai só num header; [toString] nunca mostra os
 * headers, para a chave não aparecer em log nem em mensagem de erro (seção 20.2).
 */
class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String>,
    val body: ByteArray?,
) {
    /** Texto seguro para depuração: método e URL (a URL nunca leva a chave). */
    override fun toString(): String = "HttpRequest($method $url)"
}

/** Resposta HTTP já lida. Headers com nome em minúsculas. */
class HttpResponse(val status: Int, val headers: Map<String, String>, val body: ByteArray) {
    /** Valor de um header (nome sem diferenciar maiúsculas). */
    fun header(name: String): String? = headers[name.lowercase()]

    /** Corpo como texto UTF-8. */
    val text: String get() = String(body, Charsets.UTF_8)

    /** Texto seguro para depuração: só o status. */
    override fun toString(): String = "HttpResponse($status)"
}

/**
 * Transporte HTTP (seção 4: sem SDK). A implementação real usa [UrlConnectionTransport]; os
 * testes injetam um falso. Lança [ProviderError] em falha de transporte.
 */
fun interface HttpTransport {
    /** Executa a requisição e devolve a resposta com qualquer status. */
    suspend fun execute(request: HttpRequest): HttpResponse
}

/**
 * Diz se o aparelho está com rede, para separar "sem conexão" (E1) de instabilidade (R8).
 * Instalado com o `Context` por [SpeechProviders]/[ProviderDirectory]; sem instalar, vale nulo
 * (desconhecido) e só a falha de DNS conta como sem conexão.
 */
object NetworkStatus {
    @Volatile private var connectivity: ConnectivityManager? = null

    /** Guarda o `ConnectivityManager` do app (chamado uma vez, com o contexto da aplicação). */
    fun install(context: Context) {
        if (connectivity == null) {
            connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
        }
    }

    /** `true`/`false` se souber; nulo sem `Context` instalado ou se o sistema não responder. */
    fun isOnline(): Boolean? {
        val cm = connectivity ?: return null
        return runCatching {
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrNull()
    }
}

/**
 * Transporte com `HttpURLConnection` (seção 4): timeout de 60 s (R8), sem cache (seção 20.2) e
 * sem seguir redirecionamento — o header da chave nunca vai a outro host; o 3xx volta para quem
 * chamou, que o trata como resposta inválida. Cancelar a coroutine desconecta na hora.
 */
object UrlConnectionTransport : HttpTransport {
    /** Timeout de conexão e de leitura (R8). */
    const val TIMEOUT_MS = 60_000

    /** Executa a requisição em `Dispatchers.IO`. Erro de rede vira [ProviderError] (sem a chave). */
    override suspend fun execute(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        val connection = try {
            URL(request.url).openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw ProviderHttp.mapTransport(e, NetworkStatus.isOnline())
        }
        val handle = coroutineContext[Job]?.invokeOnCompletion { cause -> if (cause != null) connection.disconnect() }
        try {
            connection.requestMethod = request.method
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Cache-Control", "no-store")
            request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            val body = request.body
            if (body != null) {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            val stream: InputStream? = if (status >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            val headers = connection.headerFields.orEmpty()
                .filterKeys { it != null }
                .mapKeys { it.key.lowercase() }
                .mapValues { it.value.firstOrNull().orEmpty() }
            HttpResponse(status, headers, bytes)
        } catch (e: IOException) {
            // Cancelada (desconectamos acima): não é instabilidade nem conta tentativa (R8).
            coroutineContext.ensureActive()
            throw ProviderHttp.mapTransport(e, NetworkStatus.isOnline())
        } finally {
            handle?.dispose()
            connection.disconnect()
        }
    }
}

/**
 * Cliente REST de um provedor (seção 4). Só fala com o [host] oficial e coloca a chave só no
 * header pedido pelo provedor; a URL nunca leva a chave (seção 20.2).
 */
class ProviderHttp(
    val provedor: Provedor,
    val host: String,
    private val transport: HttpTransport = UrlConnectionTransport,
) {
    /**
     * Faz a requisição ao host oficial com a chave no header e converte o status em erro (R8).
     * @param path caminho com query (sem host).
     * @param authHeader nome do header da chave (`x-goog-api-key`, `xi-api-key`, `Authorization`).
     * @param authPrefix prefixo do valor (`"Bearer "` na OpenAI).
     * @throws ProviderError conforme o status (R8, E7, E9, E1, E13).
     */
    suspend fun send(
        method: String = "GET", path: String, authHeader: String, secret: String,
        authPrefix: String = "", body: ByteArray? = null,
    ): HttpResponse {
        val response = sendUnchecked(method, path, authHeader, secret, authPrefix, body)
        errorFor(response.status, response.header("Retry-After"), response.body, provedor)?.let { throw it }
        return response
    }

    /**
     * Igual a [send], mas devolve qualquer status sem convertê-lo em erro (ElevenLabs lê o
     * corpo do 401). Só lança erros de transporte e host inválido.
     */
    suspend fun sendUnchecked(
        method: String = "GET", path: String, authHeader: String, secret: String,
        authPrefix: String = "", body: ByteArray? = null,
    ): HttpResponse {
        val url = "https://$host$path"
        val parsedHost = runCatching { URL(url).host }.getOrNull()
        if (parsedHost != host) throw ProviderError.RespostaInvalida
        val headers = buildMap {
            put(authHeader, authPrefix + secret)
            if (body != null) put("Content-Type", "application/json")
        }
        return transport.execute(HttpRequest(method, url, headers, body))
    }

    companion object {
        private val GEMINI_ZERO_LIMIT = Regex("""limit:\s*0\b""")
        private val GEMINI_ZERO_QUOTA = Regex(""""quotavalue"\s*:\s*"0"""")

        /**
         * Converte o status HTTP no erro da R8 (nulo para 2xx): 401/403 → E7, 402 → E13,
         * 429 → limite com `Retry-After`, 400 → texto recusado (E9), 404 → modelo indisponível
         * (E11), 5xx → instável; o resto (inclusive 3xx recusado) → resposta inválida. O corpo
         * distingue "sem saldo" (E13) de limite e de chave recusada.
         */
        fun errorFor(status: Int, retryAfterHeader: String?, body: ByteArray, provedor: Provedor): ProviderError? =
            when (status) {
                in 200..299 -> null
                401, 403 -> if (isOutOfCredit(body)) ProviderError.SemSaldo(provedor) else ProviderError.ChaveRecusada(provedor)
                402 -> ProviderError.SemSaldo(provedor)
                429 -> if (isOutOfCredit(body)) ProviderError.SemSaldo(provedor) else ProviderError.Limite(retryAfter(retryAfterHeader))
                400 -> ProviderError.TextoRecusado
                404 -> ProviderError.ModeloIndisponivel
                in 500..599 -> ProviderError.Instavel
                else -> ProviderError.RespostaInvalida
            }

        /**
         * A resposta diz que a conta está sem saldo ou sem cota (E13) — OpenAI
         * `insufficient_quota`, ElevenLabs `quota_exceeded`, Gemini cota zero — e não só que
         * passou do limite por minuto.
         */
        fun isOutOfCredit(body: ByteArray): Boolean {
            val text = runCatching { String(body, Charsets.UTF_8) }.getOrNull()?.lowercase() ?: return false
            if (text.contains("insufficient_quota") || text.contains("quota_exceeded")) return true
            return GEMINI_ZERO_LIMIT.containsMatchIn(text) || GEMINI_ZERO_QUOTA.containsMatchIn(text)
        }

        /** Lê o header `Retry-After` em segundos, se houver (R8). */
        fun retryAfter(header: String?): Double? = header?.trim()?.toDoubleOrNull()

        /**
         * Erro de transporte → [ProviderError]: sem rede (DNS falhou, sem rota, ou o sistema diz
         * que está offline) → E1; timeout e demais → instável (R8). A mensagem original, que
         * pode citar a URL, é descartada.
         */
        fun mapTransport(error: Throwable, online: Boolean?): ProviderError = when {
            online == false -> ProviderError.SemConexao
            error is UnknownHostException || error is NoRouteToHostException -> ProviderError.SemConexao
            error is SocketTimeoutException -> ProviderError.Instavel
            else -> ProviderError.Instavel
        }

        /**
         * Codifica um segmento de caminho: mantém o que o iOS deixa (`urlPathAllowed` menos `/` e
         * `?`) e codifica o resto em UTF-8 (`%XX`). Usado no id de voz da ElevenLabs.
         */
        fun encodePathSegment(value: String): String = percentEncode(value) { c ->
            c.isAsciiAlnum() || c in "-._~!$&'()*+,;=:@"
        }

        /** Codifica para query só deixando letras e números ASCII (tokens de página, como no iOS). */
        fun encodeQueryToken(value: String): String = percentEncode(value) { it.isAsciiAlnum() }

        private fun Char.isAsciiAlnum() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

        private fun percentEncode(value: String, allowed: (Char) -> Boolean): String {
            val out = StringBuilder()
            for (byte in value.toByteArray(Charsets.UTF_8)) {
                val c = (byte.toInt() and 0xFF).toChar()
                if (byte >= 0 && allowed(c)) out.append(c) else out.append("%%%02X".format(byte.toInt() and 0xFF))
            }
            return out.toString()
        }
    }
}
