package com.dablab.lepramim.generation

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.providers.ProviderError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Testes da política de tentativas (R8, seção 6.2). */
class RetryPolicyTest {
    /** Registra as esperas sem esperar de verdade. */
    private class RecordingSleeper : RetrySleeper {
        val delays = mutableListOf<Double>()
        override suspend fun sleep(seconds: Double) { delays += seconds }
    }

    /** R8: 2 s, 6 s, 18 s e o último erro depois de 3 novas tentativas; cada nova tentativa avisa. */
    @Test fun retriesThreeTimesWithBackoffThenThrows() = runTest {
        val sleeper = RecordingSleeper()
        val retries = mutableListOf<Int>()
        var calls = 0
        try {
            RetryPolicy(sleeper).run(onRetry = { retries += it }) { calls++; throw ProviderError.Instavel }
            fail("deveria lançar")
        } catch (e: ProviderError) {
            assertEquals(ProviderError.Instavel, e)
        }
        assertEquals(4, calls)
        assertEquals(listOf(2.0, 6.0, 18.0), sleeper.delays)
        assertEquals(listOf(1, 2, 3), retries)
    }

    /** R8: o Retry-After maior que a espera padrão vale; menor, não. */
    @Test fun honorsLargerRetryAfter() = runTest {
        val sleeper = RecordingSleeper()
        var calls = 0
        val result = RetryPolicy(sleeper).run {
            calls++
            when (calls) {
                1 -> throw ProviderError.Limite(30.0)
                2 -> throw ProviderError.Limite(1.0)
                else -> "ok"
            }
        }
        assertEquals("ok", result)
        assertEquals(listOf(30.0, 6.0), sleeper.delays)
    }

    /** R8: chave recusada, texto recusado, sem internet, modelo e sem saldo não repetem. */
    @Test fun nonRetryableErrorsThrowImmediately() = runTest {
        val errors = listOf(
            ProviderError.ChaveRecusada(Provedor.GEMINI), ProviderError.TextoRecusado, ProviderError.SemConexao,
            ProviderError.ModeloIndisponivel, ProviderError.RespostaInvalida, ProviderError.SemSaldo(Provedor.OPENAI),
        )
        for (error in errors) {
            val sleeper = RecordingSleeper()
            var calls = 0
            try {
                RetryPolicy(sleeper).run { calls++; throw error }
            } catch (e: ProviderError) {
                assertEquals(error, e)
            }
            assertEquals(1, calls)
            assertTrue(sleeper.delays.isEmpty())
            assertFalse(RetryPolicy.isRetryable(error))
        }
        assertTrue(RetryPolicy.isRetryable(ProviderError.Limite(null)))
        assertTrue(RetryPolicy.isRetryable(ProviderError.Instavel))
    }
}
