package com.dablab.lepramim.data

import com.dablab.lepramim.domain.TextLimits
import java.text.Normalizer
import java.util.Calendar
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Erros de gravação de item (R2). */
sealed class LibraryException(msg: String) : Exception(msg) {
    /** Texto sem nenhum caractere útil. */
    object TextoVazio : LibraryException("texto vazio")
    /** Texto acima de 200.000 caracteres (copy E5). */
    object TextoGrandeDemais : LibraryException("texto grande demais")
}

/** Filtro da Biblioteca (T2). */
enum class LibraryFilter(val title: String) {
    TODOS("Todos"), NAO_OUVIDOS("Não ouvidos"), EM_ANDAMENTO("Ouvindo"), CONCLUIDOS("Concluídos");

    fun matches(e: EstadoLeitura) = when (this) {
        TODOS -> true
        NAO_OUVIDOS -> e == EstadoLeitura.NAO_OUVIDO
        EM_ANDAMENTO -> e == EstadoLeitura.EM_ANDAMENTO
        CONCLUIDOS -> e == EstadoLeitura.CONCLUIDO
    }
}

/**
 * Único ponto que escreve itens e sessões de escuta (seção 7.5). As telas leem por aqui e
 * observam `version` para recarregar (muda a cada escrita de item ou progresso de geração).
 */
class LibraryRepository(
    private val db: AppDatabase,
    private val audio: AudioStorage,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _version = MutableStateFlow(0L)
    /** Contador que sobe a cada mudança da biblioteca (equivale ao `libraryVersion` do iOS). */
    val version: StateFlow<Long> = _version

    /** Avisa as listas que algo mudou (também chamado pelo GenerationStore). */
    fun bump() { _version.value = _version.value + 1 }

    /** Cria um item novo (ainda não gravado) com id e datas. */
    fun newItem(
        titulo: String, texto: String, origem: OrigemItem, autor: String? = null, urlOrigem: String? = null,
        dominio: String? = null, nomeArquivo: String? = null, tipoDocumento: TipoDocumento? = null,
        idioma: String? = null, imagemCapa: ByteArray? = null, criadoEm: Long = now(),
    ) = ItemBiblioteca(
        id = UUID.randomUUID().toString(), titulo = titulo, autor = autor, origem = origem, urlOrigem = urlOrigem,
        dominio = dominio, nomeArquivo = nomeArquivo, tipoDocumento = tipoDocumento, texto = texto,
        contagemCaracteres = texto.length, idioma = idioma, imagemCapa = imagemCapa, criadoEm = criadoEm, atualizadoEm = criadoEm,
    )

    /**
     * Grava o item (insere se novo). R2: recusa texto sem caractere útil e acima de 200.000.
     * Recalcula `contagemCaracteres` e carimba `atualizadoEm`. Devolve o item gravado.
     */
    suspend fun save(item: ItemBiblioteca): ItemBiblioteca {
        if (item.texto.count { !it.isWhitespace() } < TextLimits.MINIMUM_USEFUL_CHARACTERS) throw LibraryException.TextoVazio
        if (item.texto.length > TextLimits.MAXIMUM_CHARACTERS) throw LibraryException.TextoGrandeDemais
        val saved = item.copy(contagemCaracteres = item.texto.length, atualizadoEm = now())
        if (db.items().get(item.id) == null) db.items().insert(saved) else db.items().update(saved)
        bump()
        return saved
    }

    /** Apaga o item: arquivos de áudio, geração e trechos somem; sessões ficam com item nulo; gastos ficam. */
    suspend fun delete(itemId: String) {
        val item = db.items().get(itemId) ?: return
        db.generations().forItem(itemId)?.let { audio.deleteGeneration(it.id) }
        db.items().delete(item)
        bump()
    }

    /** Grava a posição tocada (nunca negativa), o estado de leitura se veio, e `ultimaEscutaEm`. */
    suspend fun updatePlayback(itemId: String, position: Double, state: EstadoLeitura? = null) {
        val item = db.items().get(itemId) ?: return
        db.items().update(item.copy(posicaoSegundos = maxOf(0.0, position), estadoLeitura = state ?: item.estadoLeitura, ultimaEscutaEm = now()))
        if (state != null && state != item.estadoLeitura) bump()
    }

    /** Soma segundos ouvidos na sessão do item no dia (meia-noite local); cria se for a primeira. */
    suspend fun addListening(itemId: String, seconds: Double) {
        if (seconds <= 0) return
        val day = startOfDay(now())
        val s = db.sessions().find(itemId, day)
        if (s == null) db.sessions().insert(SessaoEscuta(UUID.randomUUID().toString(), itemId, day, seconds, now()))
        else db.sessions().update(s.copy(segundosOuvidos = s.segundosOuvidos + seconds))
    }

    suspend fun item(id: String): ItemBiblioteca? = db.items().get(id)

    /** Itens não arquivados, mais novo primeiro, filtrados pelo estado e pela busca (sem maiúsculas nem acentos). */
    suspend fun items(filter: LibraryFilter = LibraryFilter.TODOS, search: String = ""): List<ItemBiblioteca> {
        val q = fold(search.trim())
        return db.items().active().filter { filter.matches(it.estadoLeitura) }.filter { item ->
            q.isEmpty() || listOfNotNull(item.titulo, item.dominio, item.nomeArquivo).any { fold(it).contains(q) }
        }
    }

    suspend fun activeItems() = db.items().active()
    suspend fun archivedItems() = db.items().archived()

    suspend fun archive(itemId: String) {
        val item = db.items().get(itemId) ?: return
        db.items().update(item.copy(arquivado = true, arquivadoEm = now())); bump()
    }

    suspend fun unarchive(itemId: String) {
        val item = db.items().get(itemId) ?: return
        db.items().update(item.copy(arquivado = false, arquivadoEm = null)); bump()
    }

    /** Endereços já na biblioteca, inclusive arquivados (R24: pular repetidos). */
    suspend fun existingSourceURLs(): Set<String> = db.items().sourceUrls().toSet()

    companion object {
        /** Minúsculas e sem acentos, para a busca. */
        fun fold(s: String): String =
            Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

        /** Meia-noite local do instante. */
        fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
            timeInMillis = millis; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
