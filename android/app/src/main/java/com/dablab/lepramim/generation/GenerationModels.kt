package com.dablab.lepramim.generation

import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao

/** Dados para criar uma geração (escolha de provedor e voz na T5). */
data class GenerationRequest(
    val provedor: Provedor,
    val modelo: String?,
    val vozId: String,
    val vozNome: String,
    val custoEstimadoMin: Double? = null,
    val custoEstimadoMax: Double? = null,
    val creditosEstimados: Int? = null,
)

/** Erros do [GenerationStore]. */
sealed class GenerationStoreException(msg: String) : Exception(msg) {
    object ItemNaoEncontrado : GenerationStoreException("item não encontrado")
    object TrechoNaoEncontrado : GenerationStoreException("trecho não encontrado")
    object GeracaoNaoEncontrada : GenerationStoreException("geração não encontrada")
    /** O item já tem geração; trocar a voz segue a R14. */
    object ItemJaTemGeracao : GenerationStoreException("item já tem geração")
}

/** Retrato de uma geração para a fila e as telas (sem entidades do Room). */
data class GenerationInfo(
    val id: String,
    /** Item dono, ou o que a geração vai substituir (R14). */
    val itemId: String?,
    val title: String,
    val language: String?,
    val provedor: Provedor,
    val modelo: String?,
    val vozId: String,
    val vozNome: String,
    val status: StatusGeracao,
    val total: Int,
    val ready: Int,
)

/** Um trecho a gerar, com o texto dos vizinhos para a continuidade (R19). */
data class ChunkJob(
    val id: String,
    val order: Int,
    val text: String,
    val previousText: String?,
    val nextText: String?,
)

/** Avisos da fila para o resto do app (player, listas, segundo plano, notificação). */
sealed class GenerationEvent {
    /** A geração começou ou um trecho ficou pronto. */
    data class Progress(val info: GenerationInfo) : GenerationEvent()

    /**
     * A geração parou: concluída, pausada, falhou ou cancelada (`info` nulo).
     * `byError` distingue a pausa por erro (N1) da pausa pedida pela pessoa.
     */
    data class Stopped(val info: GenerationInfo?, val byError: Boolean) : GenerationEvent()

    /** A fila esvaziou: nenhuma geração ativa nem esperando (para o serviço em primeiro plano, R12). */
    object Idle : GenerationEvent()
}
