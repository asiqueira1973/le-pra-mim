package com.dablab.lepramim.player

import com.dablab.lepramim.data.EstadoLeitura

/** O que o player precisa gravar depois de um avanço de reprodução. */
data class TrackerUpdate(
    /** Novo estado de leitura, se mudou (R13). */
    val state: EstadoLeitura? = null,
    /** Hora de salvar a posição (a cada 5 s). */
    val savePosition: Boolean = false,
    /** Segundos realmente ouvidos a somar na sessão do dia. */
    val listened: Double = 0.0,
)

/**
 * Regras de acompanhamento da escuta:
 * - R13: `em_andamento` ao passar de 10 s tocados; `concluido` ao chegar a 95% da duração (só com a geração
 *   concluída) ou ao fim; voltar ao início não desmarca `concluido`.
 * - Posição salva a cada 5 s tocando (e ao pausar, buscar e chegar ao fim, por quem chama).
 * - Tempo realmente tocado, não a posição, vai para a `SessaoEscuta`.
 */
class PlaybackTracker(state: EstadoLeitura) {
    companion object {
        const val IN_PROGRESS_AFTER = 10.0
        const val COMPLETED_FRACTION = 0.95
        const val SAVE_INTERVAL = 5.0
    }

    var state: EstadoLeitura = state
        private set
    var playedSeconds = 0.0
        private set
    private var sinceSave = 0.0

    /**
     * Registra `delta` segundos tocados que levaram a `position`, numa duração `duration`. Com a geração
     * ainda em andamento (`isComplete` falso) a duração é estimada e os 95% não concluem.
     */
    fun advance(delta: Double, position: Double, duration: Double, isComplete: Boolean = true): TrackerUpdate {
        if (delta <= 0) return TrackerUpdate()
        playedSeconds += delta
        sinceSave += delta
        var newState: EstadoLeitura? = null
        if (state == EstadoLeitura.NAO_OUVIDO && playedSeconds > IN_PROGRESS_AFTER) {
            state = EstadoLeitura.EM_ANDAMENTO; newState = state
        }
        if (state != EstadoLeitura.CONCLUIDO && isComplete && duration > 0 && position >= duration * COMPLETED_FRACTION) {
            state = EstadoLeitura.CONCLUIDO; newState = state
        }
        var save = false
        if (sinceSave >= SAVE_INTERVAL) { sinceSave = 0.0; save = true }
        return TrackerUpdate(newState, save, delta)
    }

    /** Chegou ao fim do áudio: `concluido` (R13). Nulo se já estava. */
    fun reachedEnd(): EstadoLeitura? {
        if (state == EstadoLeitura.CONCLUIDO) return null
        state = EstadoLeitura.CONCLUIDO
        return state
    }
}

/**
 * Relógio do tempo ouvido: tempo de relógio entre tiques enquanto o player toca (não tempo de mídia — a 2×
 * conta o real), com teto de 1 s por tique para pausas longas não inflarem.
 */
class ListeningClock {
    companion object { const val MAX_DELTA = 1.0 }
    private var last: Long? = null

    /** Segundos desde o último tique (0 no primeiro). `nowMillis` em milissegundos. */
    fun delta(nowMillis: Long): Double {
        val previous = last
        last = nowMillis
        if (previous == null) return 0.0
        return minOf(maxOf(0.0, (nowMillis - previous) / 1000.0), MAX_DELTA)
    }

    /** Recomeça (ao pausar ou trocar de item). */
    fun reset() { last = null }
}
