package com.dablab.lepramim.export

import android.content.Context
import com.dablab.lepramim.generation.GenerationStore
import com.dablab.lepramim.domain.AudioExportPolicy
import com.dablab.lepramim.generation.PlayerSnapshot
import com.dablab.lepramim.providers.AudioCodec
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Erros da exportação. */
sealed class ExportException(msg: String) : Exception(msg) {
    /** R15: geração não concluída ou voz do aparelho. */
    object NaoPermitido : ExportException("exportação não permitida")
    /** Nenhum trecho com áudio. */
    object SemAudio : ExportException("sem áudio")
}

/**
 * Exportar áudio (R15, seção 14): decodifica os trechos em ordem e regrava num único `.m4a` AAC 64 kbps
 * mono em `cacheDir/export/`, com o título como nome. A tela compartilha pelo FileProvider
 * (authority `${applicationId}.files`, caminho `export/`) e apaga o arquivo ao voltar da folha.
 * Divergência do iOS: o `MediaMuxer` do Android não grava metadados de título e artista no `.m4a`.
 */
object AudioExporter {
    /** Tamanho máximo do nome do arquivo (R15). */
    const val MAX_NAME_LENGTH = 80

    private val FORBIDDEN = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|', '\n', '\r', ' ', ' ')

    /** Nome do arquivo: título sem `/ \ : * ? " < > |` e quebras, aparado, até 80 caracteres, com `.m4a`. */
    fun fileName(title: String): String {
        val cleaned = title.filter { it !in FORBIDDEN }.trim()
        val base = cleaned.take(MAX_NAME_LENGTH).trim()
        return (base.ifEmpty { "Lê pra Mim" }) + ".m4a"
    }

    /** Pasta das exportações (dentro do cache, coberta pelo FileProvider). */
    fun folder(context: Context) = File(context.cacheDir, "export")

    /**
     * Exporta a geração do item a partir do retrato do player. Lança [ExportException.NaoPermitido] (R15)
     * ou [ExportException.SemAudio]. Se falhar no meio, nada fica no aparelho (seção 20.1).
     */
    suspend fun export(context: Context, snapshot: PlayerSnapshot): File = withContext(Dispatchers.IO) {
        if (!AudioExportPolicy.canExport(snapshot.generation?.status, snapshot.generation?.provedor)) throw ExportException.NaoPermitido
        val files = snapshot.chunks.mapNotNull { it.file }.filter { it.exists() }
        if (files.isEmpty()) throw ExportException.SemAudio
        val dir = folder(context)
        // Exportações anteriores (folha fechada sem aviso) não ficam acumuladas.
        dir.deleteRecursively()
        dir.mkdirs()
        val out = File(dir, fileName(snapshot.title))
        try {
            AudioCodec.concatToM4a(files, out)
            out
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
    }

    /** Exporta a geração atual do item (lê o retrato no [GenerationStore]). */
    suspend fun export(context: Context, store: GenerationStore, itemId: String): File {
        val snapshot = store.playerSnapshot(itemId) ?: throw ExportException.SemAudio
        return export(context, snapshot)
    }

    /** Apaga o arquivo exportado ("ao fechar a folha", R15). */
    fun cleanUp(exported: File) { exported.delete() }

    /** Apaga todas as exportações que sobraram (abertura do app). */
    fun clearAll(context: Context) { folder(context).deleteRecursively() }
}
