package com.dablab.lepramim.importing

import com.dablab.lepramim.data.OrigemItem
import kotlinx.coroutines.delay

/**
 * Fonte de artigos falsa para o lote e a caixa de entrada: com HTML, usa o próprio HTML como
 * título; sem HTML, devolve um documento pelo caminho do link, falha nos que contêm "quebrado" e
 * simula aparelho sem internet (E1) quando `offline`. Registra a ordem.
 */
class FakeArticleSource(private val offline: Boolean = false) : ArticleSource {
    val order = mutableListOf<String>()
    var downloads = 0
    var onExtract: (() -> Unit)? = null

    /** Documento com o caminho do link como título (ou E1/E2 conforme o cenário). */
    override suspend fun extract(url: String): ImportedText {
        downloads++
        order += url
        onExtract?.invoke()
        if (offline) throw ImportException.SemConexao
        if (url.contains("quebrado")) throw ImportException.PaginaNaoCarregou
        val name = url.substringAfterLast('/')
        return ImportedText(name, "Texto de $name.", OrigemItem.COMPARTILHAMENTO, urlOrigem = url, dominio = URLCleaner.domain(url))
    }

    /** Espera um pouco, como uma extração de verdade, para o teste de reentrada ter passadas sobrepostas. */
    override suspend fun extract(html: String, url: String, fallbackTitle: String?, origem: OrigemItem): ImportedText {
        delay(50)
        order += url
        val title = if (html == "sem-titulo") URLCleaner.domain(url)!! else html
        return ImportedText(title, "Texto de $html. " + ImportFixtures.paragraphs[0], origem,
            urlOrigem = url, dominio = URLCleaner.domain(url))
    }
}

/** Sink em memória: guarda o que seria salvo no repositório. */
class MemorySink : ImportedItemSink {
    data class Saved(val id: String, val document: ImportedText, val criadoEm: Long?)
    val saved = mutableListOf<Saved>()

    /** Guarda e devolve um id sequencial. */
    override suspend fun save(document: ImportedText, criadoEm: Long?): String {
        val id = "item-${saved.size + 1}"
        saved += Saved(id, document, criadoEm)
        return id
    }
}
