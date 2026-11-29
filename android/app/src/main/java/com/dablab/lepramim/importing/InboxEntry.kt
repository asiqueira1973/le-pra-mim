package com.dablab.lepramim.importing

import android.content.Context
import java.io.File
import java.time.Instant
import java.util.UUID
import org.json.JSONObject

/**
 * O que o Compartilhar grava na caixa de entrada (regra R4): `{url, html?, titulo?, recebidoEm}`
 * em JSON, um arquivo por compartilhamento. `recebidoEm` em milissegundos desde 1970 (no
 * arquivo, ISO-8601 como no iOS).
 */
data class InboxEntry(
    val url: String,
    val html: String?,
    val titulo: String?,
    val recebidoEm: Long,
) {
    companion object {
        /** HTML acima disto é cortado (RK10), para não estourar memória. */
        const val MAXIMUM_HTML_BYTES = 5 * 1024 * 1024

        /** Cria a entrada, cortando o HTML em 5 MB (R4, RK10). */
        fun of(url: String, html: String?, titulo: String?, recebidoEm: Long) =
            InboxEntry(url, html?.let(::truncate), titulo, recebidoEm)

        /** Corta o texto em até 5 MB de UTF-8 sem partir um caractere no meio. */
        fun truncate(html: String): String {
            var bytes = 0
            var i = 0
            while (i < html.length) {
                val cp = html.codePointAt(i)
                val size = when {
                    cp < 0x80 -> 1
                    cp < 0x800 -> 2
                    cp < 0x10000 -> 3
                    else -> 4
                }
                if (bytes + size > MAXIMUM_HTML_BYTES) return html.substring(0, i)
                bytes += size
                i += Character.charCount(cp)
            }
            return html
        }

        /** Converte para o JSON gravado no arquivo. */
        internal fun toJson(entry: InboxEntry): String = JSONObject().apply {
            put("url", entry.url)
            entry.html?.let { put("html", it) }
            entry.titulo?.let { put("titulo", it) }
            put("recebidoEm", Instant.ofEpochMilli(entry.recebidoEm).toString())
        }.toString()

        /** Lê o JSON de um arquivo; ilegível ou sem `url`/`recebidoEm` → nulo. */
        internal fun fromJson(json: String): InboxEntry? = try {
            val o = JSONObject(json)
            val url = o.getString("url")
            val received = when (val raw = o.get("recebidoEm")) {
                is Number -> raw.toLong()
                else -> Instant.parse(raw.toString()).toEpochMilli()
            }
            InboxEntry(
                url = url,
                html = if (o.isNull("html")) null else o.optString("html"),
                titulo = if (o.isNull("titulo")) null else o.optString("titulo"),
                recebidoEm = received,
            )
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Gravação e leitura dos arquivos da caixa de entrada (R4). Sem App Group no Android, a pasta é
 * `filesDir/Inbox/` do próprio app; quem grava é a `ShareActivity`.
 */
object InboxFolder {
    /** Pasta `Inbox/` do app. */
    fun folder(context: Context): File = File(context.filesDir, "Inbox")

    /**
     * Grava um compartilhamento (R4): chamado pela `ShareActivity` depois do
     * `SharedLinkExtractor.firstWebURL`. Não extrai nem gera.
     * @return verdadeiro se gravou (SH1); falso se falhou (SH2).
     */
    fun write(
        context: Context, url: String, titulo: String?, html: String? = null,
        recebidoEm: Long = System.currentTimeMillis(),
    ): Boolean = runCatching { write(folder(context), InboxEntry.of(url, html, titulo, recebidoEm)) }.isSuccess

    /**
     * Grava uma entrada como `<recebidoEm em ms>-<uuid>.json` (R4). O nome começa pelo instante para
     * a ordem de chegada sobreviver a empates. Grava num temporário e renomeia (atômico).
     * @return o arquivo gravado.
     */
    fun write(dir: File, entry: InboxEntry): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw java.io.IOException("sem pasta Inbox")
        val name = "${entry.recebidoEm}-${UUID.randomUUID()}.json"
        val tmp = File(dir, ".$name.tmp")
        tmp.writeText(InboxEntry.toJson(entry), Charsets.UTF_8)
        val file = File(dir, name)
        if (!tmp.renameTo(file)) { tmp.delete(); throw java.io.IOException("falha ao gravar") }
        return file
    }

    /** Arquivos `.json` pendentes da caixa de entrada, em ordem de chegada. */
    fun entries(context: Context): List<File> = pending(folder(context)).map { it.first }

    /**
     * Lê as entradas em ordem de chegada (`recebidoEm`, depois nome do arquivo). Arquivo ilegível
     * volta com entrada nula, para ser descartado.
     */
    fun pending(dir: File): List<Pair<File, InboxEntry?>> {
        val files = dir.listFiles { f -> f.isFile && f.extension == "json" && !f.name.startsWith(".") }.orEmpty()
        return files.map { file ->
            file to runCatching { InboxEntry.fromJson(file.readText(Charsets.UTF_8)) }.getOrNull()
        }.sortedWith(compareBy<Pair<File, InboxEntry?>> { it.second?.recebidoEm ?: Long.MIN_VALUE }.thenBy { it.first.name })
    }

    /** Apaga um arquivo já processado (seção 20.1: `Inbox/` é limpo após processar). */
    fun remove(file: File) {
        file.delete()
    }
}
