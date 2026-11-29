package com.dablab.lepramim.player

/**
 * Posição na fila "Ouvir hoje" enquanto ela toca (R25): ids na ordem, índice do item atual e do próximo.
 * Lógica pura, separada do player para teste.
 */
class ListenTodayCursor {
    /** Fila tocando agora; nulo quando toca um item avulso. */
    var ids: List<String>? = null
        private set
    /** Posição do item atual (nula se ele saiu da fila). */
    var queueIndex: Int? = null
        private set
    /** Posição do próximo item a tocar. */
    var nextIndex = 0
        private set

    /** Modo fila ligado (próximo/anterior mudam de item). */
    val isActive: Boolean get() = ids != null

    /** OH7 "Ouvir hoje · <n> de <total>", só quando o item tocando é da fila. */
    val label: String?
        get() {
            val list = ids ?: return null
            val i = queueIndex ?: return null
            return if (i in list.indices) "Ouvir hoje · ${i + 1} de ${list.size}" else null
        }

    /** Liga (ids) ou desliga (nulo) o modo fila. */
    fun set(list: List<String>?) {
        ids = list
        queueIndex = null
        nextIndex = 0
    }

    /** O item de posição `index` começou a tocar. */
    fun started(index: Int) {
        queueIndex = index
        nextIndex = index + 1
    }

    /**
     * A fila mudou na T24 (reordenar, remover, limpar) enquanto toca. O item atual continua; se ele saiu da
     * fila, o próximo é o primeiro item que vinha depois dele e continua na fila. Fila vazia sai do modo fila.
     */
    fun changed(newIds: List<String>, currentItemId: String?) {
        val current = ids ?: return
        if (newIds.isEmpty()) return set(null)
        val index = currentItemId?.let { newIds.indexOf(it) } ?: -1
        if (index >= 0) {
            queueIndex = index
            nextIndex = index + 1
        } else {
            queueIndex = null
            val following = current.drop(minOf(nextIndex, current.size)).firstOrNull { it in newIds }
            nextIndex = following?.let { newIds.indexOf(it) } ?: newIds.size
        }
        ids = newIds
    }

    companion object {
        /** Primeiro índice com áudio tocável a partir de `start`, andando `step`; nulo se nenhum. */
        suspend fun playableIndex(ids: List<String>, start: Int, step: Int, isPlayable: suspend (String) -> Boolean): Int? {
            var index = start
            while (index in ids.indices) {
                if (isPlayable(ids[index])) return index
                index += step
            }
            return null
        }
    }
}
