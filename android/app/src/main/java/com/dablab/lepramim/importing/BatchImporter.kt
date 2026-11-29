package com.dablab.lepramim.importing

import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.NewBadgeStore
import com.dablab.lepramim.data.OrigemItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Progresso do lote para a T23: link atual (1…total, B5), importados e falhas (B6). */
data class BatchProgress(
    val current: Int = 0,
    val total: Int = 0,
    val imported: Int = 0,
    val failed: Int = 0,
    val isRunning: Boolean = false,
    val isFinished: Boolean = false,
)

/**
 * Importação em lote (regra R24, T23): um link por vez, cada um vira item `link` só com texto
 * (princípio 5: nada de áudio automático) e selo "Novo".
 */
class BatchImporter internal constructor(
    private val source: ArticleSource,
    private val sink: ImportedItemSink,
    private val markNew: (String) -> Unit,
) {
    /** Cria o importador com o repositório, o extrator de artigos e os selos "Novo". */
    constructor(library: LibraryRepository, extractor: ArticleSource, newBadges: NewBadgeStore) :
        this(extractor, library.asSink(), newBadges::mark)

    private val _progress = MutableStateFlow(BatchProgress())

    /** Estado observado pela T23 (B5 durante, B6 no fim). */
    val progress: StateFlow<BatchProgress> = _progress

    @Volatile private var cancelRequested = false

    /**
     * Importa os links em ordem (R24). Texto curto (E3) é salvo mesmo assim; erro (sem rede,
     * página que não abre, texto grande demais) conta como falha e segue. Para antes do próximo
     * link se a pessoa cancelou.
     */
    suspend fun run(links: List<String>) {
        _progress.value = BatchProgress(total = links.size, isRunning = true)
        try {
            for ((index, url) in links.withIndex()) {
                if (cancelRequested) return
                _progress.update { it.copy(current = index + 1) }
                try {
                    val document = source.extract(url).copy(origem = OrigemItem.LINK)
                    val id = sink.save(document, null)
                    markNew(id)
                    _progress.update { it.copy(imported = it.imported + 1) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _progress.update { it.copy(failed = it.failed + 1) }
                }
            }
        } finally {
            _progress.update { it.copy(isRunning = false, isFinished = true) }
        }
    }

    /** "Cancelar": termina o link em andamento e para (o que entrou fica). */
    fun cancel() {
        cancelRequested = true
    }
}
