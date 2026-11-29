package com.dablab.lepramim.importing

import android.content.Context
import com.dablab.lepramim.data.LibraryException
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.NewBadgeStore
import com.dablab.lepramim.data.OrigemItem
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** Resultado de uma passada pela caixa de entrada (R4). */
data class InboxResult(
    /** Ids dos itens criados, em ordem de chegada. */
    val created: List<String> = emptyList(),
    /** Compartilhamentos descartados e o erro de cada um (E2, E5…), para a Biblioteca avisar. */
    val failed: List<ImportException> = emptyList(),
    /** Quantos ficaram para a próxima vez por falta de internet (E1). */
    val deferred: Int = 0,
) {
    /** Mensagem do primeiro erro (copy da seção 15), ou nulo se nada falhou. */
    val firstErrorMessage: String? get() = failed.firstOrNull()?.userMessage
}

/**
 * Processa a caixa de entrada do Compartilhar (regra R4): ao ficar ativo, o app lê cada JSON de
 * `Inbox/` em ordem de chegada, extrai o artigo, salva o item com origem `compartilhamento` e o
 * selo "Novo", e apaga o arquivo.
 */
class InboxProcessor internal constructor(
    private val dir: File,
    private val source: ArticleSource,
    private val sink: ImportedItemSink,
    private val markNew: (String) -> Unit,
) {
    /** Cria o processador sobre `filesDir/Inbox`, o repositório, os selos e o extrator. */
    constructor(context: Context, library: LibraryRepository, newBadges: NewBadgeStore, extractor: ArticleSource) :
        this(InboxFolder.folder(context), extractor, library.asSink(), newBadges::mark)

    private val mutex = Mutex()

    /**
     * Processa todas as entradas pendentes (R4). Sem internet (E1) e sem HTML, a entrada fica para a
     * próxima vez; outros erros descartam a entrada e entram em `failed`. Texto curto (E3) é salvo
     * mesmo assim: a pessoa revisa ao abrir o item. Se já houver uma passada em andamento (o app
     * ficou ativo duas vezes seguidas), devolve resultado vazio em vez de ler as mesmas entradas de
     * novo e duplicar itens.
     */
    suspend fun process(): InboxResult {
        if (!mutex.tryLock()) return InboxResult()
        try {
            val created = mutableListOf<String>()
            val failed = mutableListOf<ImportException>()
            var deferred = 0
            val pending = withContext(Dispatchers.IO) { InboxFolder.pending(dir) }
            for ((file, entry) in pending) {
                if (entry == null || entry.url.isBlank()) {
                    withContext(Dispatchers.IO) { InboxFolder.remove(file) }
                    failed += ImportException.PaginaNaoCarregou
                    continue
                }
                try {
                    var document = if (entry.html != null) {
                        source.extract(entry.html, entry.url, entry.titulo, OrigemItem.COMPARTILHAMENTO)
                    } else {
                        source.extract(entry.url)
                    }
                    document = document.copy(origem = OrigemItem.COMPARTILHAMENTO)
                    val shared = entry.titulo?.trim()
                    if (!shared.isNullOrEmpty() && document.titulo == document.dominio) {
                        document = document.copy(titulo = shared)
                    }
                    val id = sink.save(document, entry.recebidoEm)
                    markNew(id)
                    created += id
                    withContext(Dispatchers.IO) { InboxFolder.remove(file) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val importError = if (e is LibraryException.TextoGrandeDemais) {
                        ImportException.TextoGrandeDemais
                    } else {
                        ImportException.from(e)
                    }
                    if (importError == ImportException.SemConexao && entry.html == null) {
                        deferred += 1
                    } else {
                        withContext(Dispatchers.IO) { InboxFolder.remove(file) }
                        failed += importError
                    }
                }
            }
            return InboxResult(created, failed, deferred)
        } finally {
            mutex.unlock()
        }
    }
}
