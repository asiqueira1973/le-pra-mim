package com.dablab.lepramim.data

import java.io.File

/**
 * Pasta `Audio/` com os arquivos dos trechos: `Audio/<id da geração>/<ordem>.<formato>`.
 * `arquivoAudio` no banco é sempre o caminho relativo a esta pasta.
 */
class AudioStorage(val root: File) {
    init { root.mkdirs() }

    /** Caminho relativo do arquivo de um trecho. */
    fun relativePath(generationId: String, ordem: Int, formato: FormatoAudio) = "$generationId/$ordem.${formato.raw}"

    /** Arquivo absoluto a partir do caminho relativo. */
    fun file(relative: String) = File(root, relative)

    /** Pasta de uma geração (criada se preciso). */
    fun generationDir(generationId: String) = File(root, generationId).apply { mkdirs() }

    /** Apaga a pasta de uma geração com todos os arquivos. */
    fun deleteGeneration(generationId: String) { File(root, generationId).deleteRecursively() }

    /** Espaço ocupado pela pasta, em bytes (T18). */
    fun totalBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Todos os arquivos, como caminhos relativos (para o AudioJanitor). */
    fun allRelativeFiles(): List<String> =
        root.walkTopDown().filter { it.isFile }.map { it.relativeTo(root).path }.toList()

    /** Remove pastas vazias. */
    fun removeEmptyDirs() {
        root.listFiles()?.filter { it.isDirectory && (it.listFiles()?.isEmpty() == true) }?.forEach { it.delete() }
    }
}
