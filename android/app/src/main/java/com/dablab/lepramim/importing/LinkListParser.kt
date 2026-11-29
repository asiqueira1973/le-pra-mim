package com.dablab.lepramim.importing

/** Lista de links pronta para importar (T23, R24). */
data class LinkListResult(
    /** Links a importar, já limpos (R1), na ordem do arquivo (no máximo 20). */
    val links: List<String>,
    /** Links diferentes encontrados no arquivo (B1). */
    val found: Int,
    /** Quantos já estavam na biblioteca e serão pulados (B3). */
    val alreadyInLibrary: Int,
    /** Havia mais de 20 links novos (B2). */
    val truncated: Boolean,
)

/** Reconhece e lê arquivos com um link por linha (regra R24). */
object LinkListParser {
    /** Máximo de links por arquivo (R24, decisão de 28/11/2026). */
    const val LIMIT = 20

    /**
     * Diz se o texto é uma lista de links: todas as linhas não vazias são um link `http(s)`. Em
     * `.csv`, vale a primeira coluna e uma linha de cabeçalho no topo é aceita; em `.txt`, a linha
     * inteira (R24).
     */
    fun isLinkList(text: String, isCSV: Boolean): Boolean {
        val lines = nonEmptyLines(text)
        if (lines.isEmpty()) return false
        val hasHeader = isCSV && lines.size > 1 && link(lines[0], isCSV = true) == null
        val body = if (hasHeader) lines.drop(1) else lines
        return body.isNotEmpty() && body.all { link(it, isCSV) != null }
    }

    /**
     * Lê a lista (R24): limpa cada link (R1), tira repetidos, pula os que já estão na biblioteca
     * (`urlOrigem`, comparado também depois da R1) e fica com os primeiros 20 novos.
     */
    fun parse(text: String, existing: Set<String>, isCSV: Boolean): LinkListResult {
        val known = existing + existing.map(URLCleaner::clean)
        val seen = HashSet<String>()
        val unique = mutableListOf<String>()
        for (line in nonEmptyLines(text)) {
            val url = link(line, isCSV) ?: continue
            val clean = URLCleaner.clean(url)
            if (seen.add(clean)) unique += clean
        }
        val new = unique.filter { it !in known }
        return LinkListResult(
            links = new.take(LIMIT), found = unique.size,
            alreadyInLibrary = unique.size - new.size, truncated = new.size > LIMIT,
        )
    }

    /**
     * Link `http(s)` da linha: em `.txt`, a linha inteira (vírgula e ponto e vírgula fazem parte do
     * endereço); em `.csv`, a primeira coluna — entre aspas, tudo até a aspa que fecha; sem aspas,
     * até a primeira `,` ou `;`.
     */
    fun link(line: String, isCSV: Boolean): String? {
        val candidate = if (isCSV) firstCSVCell(line) else TextCleaner.trimSpaces(line)
        return candidate.takeIf { !it.contains(' ') && URLCleaner.isWebAddress(it) }
    }

    /** Primeira coluna de uma linha CSV, respeitando aspas. */
    private fun firstCSVCell(line: String): String {
        val trimmed = TextCleaner.trimSpaces(line)
        val quote = trimmed.firstOrNull()
        if (quote == '"' || quote == '\'') return trimmed.drop(1).takeWhile { it != quote }
        val cell = trimmed.split(',', ';').firstOrNull { it.isNotEmpty() } ?: trimmed
        return TextCleaner.trimSpaces(cell)
    }

    /** Linhas com conteúdo, sem espaços nas pontas (aceita fim de linha do Windows). */
    private fun nonEmptyLines(text: String): List<String> =
        text.replace("\r\n", "\n").split("\n").map(TextCleaner::trimSpaces).filter { it.isNotEmpty() }
}

/** Copy da T23 (seção 15, B1–B6), no singular e no plural. */
object BatchCopy {
    /** B1 — "<n> links encontrados". */
    fun found(count: Int): String = if (count == 1) "1 link encontrado" else "$count links encontrados"

    /** B2 — limite de 20. */
    const val LIMIT = "Só os primeiros 20 serão importados."

    /** B3 — já na biblioteca. */
    fun alreadyInLibrary(count: Int): String =
        if (count == 1) "1 já está na biblioteca e será pulado." else "$count já estão na biblioteca e serão pulados."

    /** B4 — botão. */
    const val IMPORT_BUTTON = "Importar"

    /** B5 — progresso. */
    fun progress(current: Int, total: Int): String = "Importando $current de $total…"

    /** B6 — resultado; a segunda frase só aparece com falhas. */
    fun result(imported: Int, failed: Int): String {
        val first = if (imported == 1) "1 item importado." else "$imported itens importados."
        if (failed <= 0) return first
        return first + " " + (if (failed == 1) "1 link não abriu." else "$failed links não abriram.")
    }
}
