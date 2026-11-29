package com.dablab.lepramim.generation

import com.dablab.lepramim.providers.ProviderError
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Espera entre tentativas; o real usa `delay`, os testes registram. */
fun interface RetrySleeper {
    /** Espera os segundos informados. */
    suspend fun sleep(seconds: Double)
}

/** Espera de verdade. */
object DelaySleeper : RetrySleeper {
    override suspend fun sleep(seconds: Double) = delay((seconds * 1000).toLong())
}

/** Política de erros e tentativas (regra R8). */
class RetryPolicy(private val sleeper: RetrySleeper = DelaySleeper) {
    companion object {
        /** Esperas antes de cada nova tentativa (R8): a primeira chamada mais três. */
        val DELAYS = listOf(2.0, 6.0, 18.0)

        /**
         * Diz se o erro merece nova tentativa: 429 e `instavel` (5xx, timeout, resposta sem áudio).
         * Chave recusada, sem saldo, texto recusado, sem internet e modelo inexistente não repetem.
         */
        fun isRetryable(error: Throwable): Boolean = (error as? ProviderError)?.isRetryable == true
    }

    /**
     * Roda a operação com até 3 novas tentativas, esperando 2 s, 6 s e 18 s, ou o `Retry-After` do
     * provedor se for maior (R8). `onRetry` é avisado antes de cada nova tentativa (conta `tentativas`).
     * Lança o último erro se as tentativas acabarem ou o erro não repetir. Cancelado, não conta tentativa.
     */
    suspend fun <T> run(onRetry: suspend (Int) -> Unit = {}, operation: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return operation()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (!isRetryable(e) || attempt >= DELAYS.size) throw e
                coroutineContext.ensureActive()
                var wait = DELAYS[attempt]
                val retryAfter = (e as? ProviderError.Limite)?.retryAfter
                if (retryAfter != null && retryAfter > wait) wait = retryAfter
                attempt += 1
                onRetry(attempt)
                sleeper.sleep(wait)
            }
        }
    }
}
