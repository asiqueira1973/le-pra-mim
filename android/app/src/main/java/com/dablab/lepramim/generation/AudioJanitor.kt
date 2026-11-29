package com.dablab.lepramim.generation

import com.dablab.lepramim.data.AppDatabase
import com.dablab.lepramim.data.AudioStorage
import java.io.File

/**
 * Faxina da pasta `Audio/` (seção 7.5, 3.4): remove arquivos que não têm trecho correspondente — órfãos de
 * falha, cancelamento ou app encerrado no meio de uma gravação — e pastas vazias.
 * Só pode rodar sem geração ativa (na abertura, antes da fila retomar): um arquivo recém-gravado ainda sem
 * `markChunkReady` pareceria órfão.
 */
object AudioJanitor {
    /** Compara os arquivos com os `arquivo_audio` de todos os trechos e apaga os que não aparecem. Devolve quantos. */
    suspend fun sweep(db: AppDatabase, audio: AudioStorage): Int {
        val referenced = db.chunks().allAudioFiles().map { it.replace(File.separatorChar, '/') }.toSet()
        val orphans = audio.allRelativeFiles().filter { it.replace(File.separatorChar, '/') !in referenced }
        orphans.forEach { audio.file(it).delete() }
        audio.removeEmptyDirs()
        return orphans.size
    }
}
