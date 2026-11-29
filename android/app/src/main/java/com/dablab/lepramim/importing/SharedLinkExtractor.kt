package com.dablab.lepramim.importing

/**
 * Tira o link de um texto compartilhado (regra R23). Sem `NSDataDetector` no Android, procura
 * endereços com esquema `http(s)://` (e `www.`, que o detector do iOS também reconhece).
 */
object SharedLinkExtractor {
    // Para em espaço, `<`, `>` e aspas (como o detector de links); a pontuação final sai depois.
    private val candidate = Regex(
        "(?i)(?<![\\p{L}\\p{N}@])(?:https?://|(?<![./:\\-])www\\.)[^\\s<>\"“”«»]+",
    )
    private val trailing = ".,;:!?\"'”»"

    /**
     * Primeiro link `http`/`https` do texto, ou nulo (R23): precisa de host; tira `.`, `,`, `;`,
     * `:`, `!`, `?` e aspas do fim, e `)` só quando não fecha um `(` do próprio endereço.
     */
    fun firstWebURL(text: String): String? {
        for (match in candidate.findAll(text)) {
            val raw = match.value
            val address = if (raw.startsWith("www.", ignoreCase = true)) "http://$raw" else raw
            val trimmed = trimmed(address)
            val parts = URLCleaner.parts(trimmed) ?: continue
            if ((parts.scheme == "http" || parts.scheme == "https") && parts.host.isNotEmpty()) return trimmed
        }
        return null
    }

    /**
     * Link web de um item vindo do Compartilhar, que cada app entrega de um jeito: texto
     * (`CharSequence`), bytes de texto (`ByteArray`) ou URI (`android.net.Uri`, `java.net.URI`).
     * Arquivo local (`file://`, `content://`) não conta — todos passam pela mesma regra (R23).
     */
    fun webURL(sharedItem: Any?): String? = when (sharedItem) {
        null -> null
        is CharSequence -> firstWebURL(sharedItem.toString())
        is ByteArray -> runCatching { firstWebURL(String(sharedItem, Charsets.UTF_8)) }.getOrNull()
        is java.net.URI, is java.net.URL, is android.net.Uri -> sharedItem.toString().let { s ->
            if (s.startsWith("http://", true) || s.startsWith("https://", true)) firstWebURL(s) else null
        }
        else -> null
    }

    /** Remove a pontuação final do endereço; `)` só sai quando há mais `)` que `(`. */
    private fun trimmed(url: String): String {
        var address = url
        while (address.isNotEmpty()) {
            val last = address.last()
            address = when {
                last in trailing -> address.dropLast(1)
                last == ')' && address.count { it == ')' } > address.count { it == '(' } -> address.dropLast(1)
                else -> break
            }
        }
        return address
    }
}
