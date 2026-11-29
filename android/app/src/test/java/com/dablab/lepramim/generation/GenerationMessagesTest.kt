package com.dablab.lepramim.generation

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.providers.ProviderError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mensagens da geração (seção 15) e reação a cada erro (tabela 6.2). */
class GenerationMessagesTest {
    private val g = Provedor.GEMINI

    /** G1, N1 e E1 batem com a seção 15. */
    @Test fun messages() {
        assertEquals("Gerando áudio — parte 4 de 12", GenerationMessages.progresso(4, 12))
        assertEquals("Geração pausada: Dom Casmurro", GenerationMessages.notificacaoPausada("Dom Casmurro"))
        assertEquals("Sem conexão. Verifique a internet e tente de novo.", GenerationMessages.outcome(ProviderError.SemConexao, g).message)
    }

    /** Tabela 6.2: código, pausa/falha e copy (E7, E8, E9, E11, E13, E1). */
    @Test fun outcomeTable() {
        val key = GenerationMessages.outcome(ProviderError.ChaveRecusada(g), g)
        assertFalse(key.pause)
        assertEquals("chave_recusada", key.code)
        assertEquals("A chave da Google Gemini foi recusada. Confira a chave em Ajustes > Voz > Google Gemini.", key.message)

        val text = GenerationMessages.outcome(ProviderError.TextoRecusado, Provedor.ELEVENLABS)
        assertEquals(GenerationMessages.Outcome(true, "texto_recusado", "A ElevenLabs recusou um trecho deste texto."), text)

        val model = GenerationMessages.outcome(ProviderError.ModeloIndisponivel, g)
        assertEquals("modelo_indisponivel", model.code)
        assertEquals("O modelo escolhido não está mais disponível na Google Gemini. Escolha outro em Ajustes > Voz > Google Gemini.", model.message)

        for (e in listOf(ProviderError.Limite(3.0), ProviderError.Instavel, ProviderError.RespostaInvalida)) {
            val o = GenerationMessages.outcome(e, Provedor.OPENAI)
            assertTrue(o.pause)
            assertEquals(GenerationErrorCode.TENTATIVAS_ESGOTADAS, o.code)
            assertEquals("A OpenAI não respondeu depois de 3 tentativas. A geração foi pausada e nada do que já ficou pronto foi perdido.", o.message)
        }

        assertEquals("sem_conexao", GenerationMessages.outcome(ProviderError.SemConexao, g).code)
    }

    /** Sem saldo na geração: pausa (nada se perde) com a E13 e não repete. */
    @Test fun outOfCreditPausesGeneration() {
        val outcome = GenerationMessages.outcome(ProviderError.SemSaldo(g), g)
        assertTrue(outcome.pause)
        assertEquals("sem_saldo", outcome.code)
        assertEquals("Sua conta na Google Gemini está sem saldo ou sem cota para gerar voz. Confira o faturamento na sua conta.", outcome.message)
        assertFalse(ProviderError.SemSaldo(g).isRetryable)
    }

    /** Fora da geração: E7, E13, E1 e E10 (também para erro que não é de provedor). */
    @Test fun outsideGeneration() {
        assertEquals("A ElevenLabs não respondeu. Tente de novo em instantes.",
            GenerationMessages.messageOutsideGeneration(ProviderError.TextoRecusado, Provedor.ELEVENLABS))
        assertEquals("A Google Gemini não respondeu. Tente de novo em instantes.",
            GenerationMessages.messageOutsideGeneration(IllegalStateException("x"), g))
        assertEquals(GenerationMessages.chaveRecusada(Provedor.OPENAI),
            GenerationMessages.messageOutsideGeneration(ProviderError.ChaveRecusada(Provedor.OPENAI), g))
        assertEquals("pulado", GenerationErrorCode.PULADO)
    }
}
