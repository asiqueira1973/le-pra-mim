package com.dablab.lepramim.domain

import com.dablab.lepramim.data.GeracaoAudio
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao

/** Quando o áudio de um item pode ser exportado (R15, seção 20.4). */
object AudioExportPolicy {
    /**
     * Só com geração `concluida` e provedor diferente da voz do aparelho: as vozes do sistema
     * servem só para reprodução no app.
     */
    fun canExport(status: StatusGeracao?, provedor: Provedor?): Boolean =
        status == StatusGeracao.CONCLUIDA && provedor != null && provedor != Provedor.VOZ_APARELHO

    /** Mesmo critério, a partir da geração do item. */
    fun canExport(generation: GeracaoAudio?): Boolean = canExport(generation?.status, generation?.provedor)
}
