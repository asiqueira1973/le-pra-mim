package com.dablab.lepramim.generation

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.providers.ProviderError

/** Códigos de erro gravados em `GeracaoAudio.erroCodigo` e `Trecho.erroCodigo` (tabela 6.2). */
object GenerationErrorCode {
    const val CHAVE_RECUSADA = "chave_recusada"
    const val TENTATIVAS_ESGOTADAS = "tentativas_esgotadas"
    const val TEXTO_RECUSADO = "texto_recusado"
    const val SEM_CONEXAO = "sem_conexao"
    const val MODELO_INDISPONIVEL = "modelo_indisponivel"
    const val SEM_SALDO = "sem_saldo"
    /** Trecho pulado pela pessoa (E9 "Pular trecho"): fica cinza na transcrição. */
    const val PULADO = "pulado"
}

/** Mensagens da geração, com a copy da seção 15 (adaptada ao Android). Nunca contêm a chave. */
object GenerationMessages {
    /** Como a geração reage ao erro que encerrou as tentativas (R8): pausar ou falhar, código e mensagem. */
    data class Outcome(val pause: Boolean, val code: String, val message: String)

    /** E1 — sem internet. */
    const val SEM_CONEXAO = "Sem conexão. Verifique a internet e tente de novo."

    /** E7 — chave recusada. */
    fun chaveRecusada(p: Provedor): String =
        "A chave da ${p.displayName} foi recusada. Confira a chave em Ajustes > Voz > ${p.displayName}."

    /** E8 — tentativas esgotadas. */
    fun tentativasEsgotadas(p: Provedor): String =
        "A ${p.displayName} não respondeu depois de 3 tentativas. " +
            "A geração foi pausada e nada do que já ficou pronto foi perdido."

    /** E9 — texto recusado. */
    fun textoRecusado(p: Provedor): String = "A ${p.displayName} recusou um trecho deste texto."

    /** E10 — provedor fora do ar (fora da geração: Ajustes, amostra). */
    fun naoRespondeu(p: Provedor): String = "A ${p.displayName} não respondeu. Tente de novo em instantes."

    /** E11 — modelo indisponível (RK2). */
    fun modeloIndisponivel(p: Provedor): String =
        "O modelo escolhido não está mais disponível na ${p.displayName}. " +
            "Escolha outro em Ajustes > Voz > ${p.displayName}."

    /** E13 — conta sem saldo ou sem cota. */
    fun semSaldo(p: Provedor): String =
        "Sua conta na ${p.displayName} está sem saldo ou sem cota para gerar voz. Confira o faturamento na sua conta."

    /** G1 — progresso: "Gerando áudio — parte 4 de 12". */
    fun progresso(prontos: Int, total: Int): String = "Gerando áudio — parte $prontos de $total"

    /** N1 — notificação de geração pausada. */
    fun notificacaoPausada(titulo: String): String = "Geração pausada: $titulo"

    /**
     * Código e mensagem para o erro do provedor que encerrou as tentativas (R8, tabela 6.2):
     * chave recusada falha (sem pausa, E7); sem saldo pausa sem repetir (E13); texto recusado E9;
     * sem conexão E1; modelo indisponível E11; limite/instável/resposta inválida E8.
     */
    fun outcome(error: ProviderError, provedor: Provedor): Outcome = when (error) {
        is ProviderError.ChaveRecusada -> Outcome(false, GenerationErrorCode.CHAVE_RECUSADA, chaveRecusada(provedor))
        ProviderError.TextoRecusado -> Outcome(true, GenerationErrorCode.TEXTO_RECUSADO, textoRecusado(provedor))
        ProviderError.SemConexao -> Outcome(true, GenerationErrorCode.SEM_CONEXAO, SEM_CONEXAO)
        ProviderError.ModeloIndisponivel -> Outcome(true, GenerationErrorCode.MODELO_INDISPONIVEL, modeloIndisponivel(provedor))
        // Pausa: com saldo de volta, "Retomar" segue de onde parou (E13).
        is ProviderError.SemSaldo -> Outcome(true, GenerationErrorCode.SEM_SALDO, semSaldo(error.provedor))
        is ProviderError.Limite, ProviderError.Instavel, ProviderError.RespostaInvalida ->
            Outcome(true, GenerationErrorCode.TENTATIVAS_ESGOTADAS, tentativasEsgotadas(provedor))
    }

    /**
     * Mensagem fora da geração (Ajustes, amostra, seção 15): E7 chave recusada (com o provedor
     * recusado), E13 sem saldo, E1 sem internet e E10 nos demais casos — inclusive erros que não
     * são de provedor.
     */
    fun messageOutsideGeneration(error: Throwable, provedor: Provedor): String = when (error) {
        is ProviderError.ChaveRecusada -> chaveRecusada(error.provedor)
        is ProviderError.SemSaldo -> semSaldo(error.provedor)
        ProviderError.SemConexao -> SEM_CONEXAO
        else -> naoRespondeu(provedor)
    }
}
