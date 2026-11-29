package com.dablab.lepramim.player

import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.generation.FailedChunk
import com.dablab.lepramim.generation.GenerationInfo

/** Fase do player (T10/T11). */
enum class PlayerPhase {
    /** Nenhum item carregado. */
    NONE,
    /** Nenhum trecho pronto ainda, ou troca de voz em andamento (R14): "Preparando o áudio…". */
    PREPARING,
    /** Tocando e o próximo trecho ainda não ficou pronto: G2 "Gerando o próximo trecho…". */
    WAITING,
    /** Áudio disponível (tocando ou pausado). */
    READY,
}

/** Tudo o que as telas T10 (player) e T11 (mini player) mostram. */
data class PlayerState(
    val itemId: String? = null,
    val title: String = "",
    /** Domínio ou nome do arquivo (também o "artista" na tela de bloqueio). */
    val source: String? = null,
    val urlOrigem: String? = null,
    val cover: ByteArray? = null,
    val origem: OrigemItem? = null,
    val idioma: String? = null,
    val createdAt: Long? = null,
    val totalCharacters: Int = 0,
    /** O player diz "tocando" (inclui esperar o próximo trecho tocando, G2). */
    val isPlaying: Boolean = false,
    /** Instante global, em segundos. */
    val position: Double = 0.0,
    /** Duração da barra: estimada (R6) até concluir, real depois; cresce se o áudio passar da estimativa. */
    val duration: Double = 0.0,
    /** Fração 0…1 da barra. */
    val progress: Double = 0.0,
    val rate: Double = 1.0,
    val phase: PlayerPhase = PlayerPhase.NONE,
    /** Frases da transcrição (R20); `skipped` = cinza (E9). */
    val sentences: List<TranscriptSentence> = emptyList(),
    /** Frase tocando agora. */
    val currentSentence: Int? = null,
    /** Geração atual do item (nula = só texto). */
    val generation: GenerationInfo? = null,
    /** G1 "Gerando áudio — parte n de total" enquanto `pendente`/`gerando`. */
    val generationProgressText: String? = null,
    /** Código e mensagem gravados (E1, E7, E8, E9, E11, E13) quando `pausada`/`falhou`. */
    val errorCode: String? = null,
    val errorMessage: String? = null,
    /** Trecho recusado (E9): "Ver trecho"/"Pular trecho". */
    val failedChunk: FailedChunk? = null,
    /** Troca de voz em andamento (R14). */
    val replacing: Boolean = false,
    /** Ouvido até o fim e parado (o mini player some). */
    val isFinished: Boolean = false,
    /** "Exportar áudio" disponível (R15). */
    val canExport: Boolean = false,
    /** OH7 "Ouvir hoje · n de total" quando o item tocando é da fila. */
    val queueLabel: String? = null,
    /** Fila "Ouvir hoje" tocando (próximo/anterior mudam de item). */
    val isQueueActive: Boolean = false,
)
