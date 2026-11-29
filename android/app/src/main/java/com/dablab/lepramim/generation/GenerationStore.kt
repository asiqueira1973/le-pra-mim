package com.dablab.lepramim.generation

import androidx.room.withTransaction
import com.dablab.lepramim.data.AppDatabase
import com.dablab.lepramim.data.AudioStorage
import com.dablab.lepramim.data.EstadoLeitura
import com.dablab.lepramim.data.FormatoAudio
import com.dablab.lepramim.data.GeracaoAudio
import com.dablab.lepramim.data.ItemBiblioteca
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.RegistroGasto
import com.dablab.lepramim.data.ReplacementRegistry
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.data.StatusTrecho
import com.dablab.lepramim.data.Trecho
import com.dablab.lepramim.domain.ChunkCost
import com.dablab.lepramim.player.TimelineChunk
import com.dablab.lepramim.providers.AudioCodec
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Trecho recusado (E9), para "Ver trecho"/"Pular trecho". */
data class FailedChunk(val id: String, val text: String)

/** Retrato do item para o player (T10/T11) e a exportação: metadados, posição e trechos. */
data class PlayerSnapshot(
    val itemId: String,
    val title: String,
    /** Domínio ou nome do arquivo ("fonte" da T10). */
    val source: String?,
    val urlOrigem: String?,
    val cover: ByteArray?,
    val origem: OrigemItem,
    val idioma: String?,
    val createdAt: Long,
    val position: Double,
    val state: EstadoLeitura,
    val totalCharacters: Int,
    val generation: GenerationInfo?,
    val errorCode: String?,
    val errorMessage: String?,
    val failedChunk: FailedChunk?,
    val chunks: List<TimelineChunk>,
    /** Há uma troca de voz em andamento (R14): o player espera a voz nova. */
    val replacing: Boolean,
) {
    // ByteArray quebra o equals gerado; a capa não muda durante a reprodução.
    override fun equals(other: Any?) = other is PlayerSnapshot && other.itemId == itemId &&
        other.generation == generation && other.chunks == chunks && other.errorCode == errorCode &&
        other.position == position && other.state == state && other.replacing == replacing &&
        other.title == title && other.failedChunk == failedChunk
    override fun hashCode() = itemId.hashCode()
}

/**
 * Único ponto de escrita de gerações, trechos e gastos (seção 7.5). Toda rotina pública é serializada
 * por um [Mutex] (o equivalente do `ModelActor` do iOS) e grava numa transação Room.
 * Depois de cada escrita chama [LibraryRepository.bump] para as listas recarregarem.
 */
class GenerationStore(
    private val db: AppDatabase,
    val audio: AudioStorage,
    private val library: LibraryRepository,
    private val registry: ReplacementRegistry,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    private suspend fun <T> write(block: suspend () -> T): T = lock.withLock {
        val result = db.withTransaction { block() }
        result
    }

    // MARK: - Criação e conclusão

    /**
     * Cria a geração `pendente` do item com seus trechos `pendente`, em `ordem` 0..n-1 (a ordem sai do
     * índice do rascunho). Recusa item que já tem geração (0..1 por item, seção 7.3); a troca é da R14.
     * Devolve o id da geração.
     */
    suspend fun createGeneration(itemId: String, request: GenerationRequest, chunks: List<Chunker.Draft>): String {
        val id = write {
            db.items().get(itemId) ?: throw GenerationStoreException.ItemNaoEncontrado
            if (db.generations().forItem(itemId) != null) throw GenerationStoreException.ItemJaTemGeracao
            insertGeneration(itemId, request, chunks)
        }
        library.bump()
        return id
    }

    /**
     * "Gerar de novo com outra voz" (R14): cria a geração nova **sem item**; o vínculo fica no
     * [ReplacementRegistry] até o trecho 0 ficar pronto. Devolve o id da geração nova.
     */
    suspend fun createReplacementGeneration(itemId: String, request: GenerationRequest, chunks: List<Chunker.Draft>): String {
        val id = write {
            db.items().get(itemId) ?: throw GenerationStoreException.ItemNaoEncontrado
            insertGeneration(null, request, chunks)
        }
        registry.register(id, itemId)
        library.bump()
        return id
    }

    private suspend fun insertGeneration(itemId: String?, request: GenerationRequest, chunks: List<Chunker.Draft>): String {
        val generation = GeracaoAudio(
            id = UUID.randomUUID().toString(), itemId = itemId, provedor = request.provedor, modelo = request.modelo,
            vozId = request.vozId, vozNome = request.vozNome, totalTrechos = chunks.size,
            custoEstimadoMin = request.custoEstimadoMin, custoEstimadoMax = request.custoEstimadoMax,
            creditosEstimados = request.creditosEstimados, iniciadaEm = now(),
        )
        db.generations().insert(generation)
        db.chunks().insertAll(chunks.mapIndexed { order, d ->
            Trecho(UUID.randomUUID().toString(), generation.id, order, d.texto, d.inicio, d.fim)
        })
        return generation.id
    }

    /**
     * Marca um trecho como pronto numa única transação (seção 7.5, R10): arquivo, formato e duração;
     * `trechosProntos += 1`; soma `caracteresEnviados` (exceto pulado) e `duracaoTotalSegundos`; cria um
     * [RegistroGasto] se o provedor for pago e o trecho não for pulado; conclui a geração quando todos ficam
     * prontos; no trecho 0 completa a troca de voz (R14). Repetir para trecho já pronto não conta duas vezes.
     * O registro da troca só sai depois do commit.
     */
    suspend fun markChunkReady(
        trechoId: String, arquivoAudio: String, formato: FormatoAudio, duracaoSegundos: Double, cost: ChunkCost,
        skipped: Boolean = false,
    ) {
        val replacedGeneration = lock.withLock { markChunkReadyLocked(trechoId, arquivoAudio, formato, duracaoSegundos, cost, skipped) }
        replacedGeneration?.let { registry.remove(it) }
        library.bump()
    }

    /** Corpo do [markChunkReady], já com o lock. Devolve o id da geração se completou uma troca. */
    private suspend fun markChunkReadyLocked(
        trechoId: String, arquivoAudio: String, formato: FormatoAudio, duracaoSegundos: Double, cost: ChunkCost,
        skipped: Boolean,
    ): String? = db.withTransaction {
        val chunk = db.chunks().get(trechoId) ?: throw GenerationStoreException.TrechoNaoEncontrado
        var generation = db.generations().get(chunk.geracaoId) ?: throw GenerationStoreException.GeracaoNaoEncontrada
        if (chunk.status == StatusTrecho.PRONTO) return@withTransaction null
        val t = now()
        db.chunks().update(chunk.copy(
            status = StatusTrecho.PRONTO, arquivoAudio = arquivoAudio, formato = formato, duracaoSegundos = duracaoSegundos,
            erroCodigo = if (skipped) GenerationErrorCode.PULADO else null,
        ))
        generation = generation.copy(
            trechosProntos = generation.trechosProntos + 1,
            caracteresEnviados = generation.caracteresEnviados + if (skipped) 0 else chunk.texto.length,
            duracaoTotalSegundos = generation.duracaoTotalSegundos + duracaoSegundos,
        )
        if (generation.provedor.isPaid && !skipped) {
            db.spends().insert(RegistroGasto(
                UUID.randomUUID().toString(), generation.provedor, generation.modelo, chunk.texto.length,
                cost.usd, cost.creditos, t,
            ))
        }
        if (generation.trechosProntos >= generation.totalTrechos) {
            generation = generation.copy(status = StatusGeracao.CONCLUIDA, concluidaEm = t)
        }
        var replaced = false
        if (chunk.ordem == 0) {
            val linked = completeReplacementIfNeeded(generation)
            if (linked != null) { generation = linked; replaced = true }
        }
        db.generations().update(generation)
        if (replaced) generation.id else null
    }

    /**
     * R14: no trecho 0 da geração nova, apaga a antiga e os arquivos dela, liga a nova ao item e volta a
     * posição de escuta a 0. Roda dentro da transação do [markChunkReady]. Devolve a geração já ligada,
     * ou nulo se não era troca.
     */
    private suspend fun completeReplacementIfNeeded(generation: GeracaoAudio): GeracaoAudio? {
        if (generation.itemId != null) return null
        val itemId = registry.itemFor(generation.id) ?: return null
        val item = db.items().get(itemId) ?: return null
        db.generations().forItem(itemId)?.let { old ->
            deleteFiles(old.id)
            db.generations().delete(old)
        }
        db.items().update(item.copy(posicaoSegundos = 0.0))
        return generation.copy(itemId = itemId)
    }

    /** Amostra de voz paga (R10, T13): registra o gasto; a voz do aparelho não registra. */
    suspend fun recordSpend(provedor: Provedor, modelo: String?, caracteres: Int, cost: ChunkCost) {
        if (!provedor.isPaid) return
        write { db.spends().insert(RegistroGasto(UUID.randomUUID().toString(), provedor, modelo, caracteres, cost.usd, cost.creditos, now())) }
    }

    // MARK: - Transições de estado (12.1, 12.2)

    /** Retrato da geração (inclui o item que ela vai substituir), ou nulo se ela não existe mais. */
    suspend fun info(generationId: String): GenerationInfo? {
        val g = db.generations().get(generationId) ?: return null
        val item = (g.itemId ?: registry.itemFor(generationId))?.let { db.items().get(it) }
        return GenerationInfo(
            g.id, item?.id, item?.titulo ?: "", item?.idioma, g.provedor, g.modelo, g.vozId, g.vozNome, g.status,
            g.totalTrechos, g.trechosProntos,
        )
    }

    /** Trechos `pendente` em ordem, com o texto dos vizinhos (R19). */
    suspend fun pendingJobs(generationId: String): List<ChunkJob> {
        val ordered = db.chunks().forGeneration(generationId)
        return ordered.mapIndexedNotNull { i, c ->
            if (c.status != StatusTrecho.PENDENTE) null
            else ChunkJob(c.id, c.ordem, c.texto, ordered.getOrNull(i - 1)?.texto, ordered.getOrNull(i + 1)?.texto)
        }
    }

    /** pendente/pausada → gerando (12.1, a fila liberou). Limpa o erro. Não mexe em `concluida`. */
    suspend fun setGenerating(generationId: String) = mutate(generationId) { g ->
        if (g.status == StatusGeracao.CONCLUIDA) null
        else g.copy(status = StatusGeracao.GERANDO, erroCodigo = null, erroMensagem = null)
    }

    /** Trecho pendente → gerando (12.2, requisição enviada). */
    suspend fun markChunkGenerating(trechoId: String) = mutateChunk(trechoId) {
        if (it.status == StatusTrecho.PENDENTE) it.copy(status = StatusTrecho.GERANDO) else null
    }

    /** Soma uma tentativa ao trecho (R8). */
    suspend fun incrementAttempts(trechoId: String) = mutateChunk(trechoId) { it.copy(tentativas = it.tentativas + 1) }

    /** Trecho gerando → pendente (12.2): interrompido, ou segundo erro na mesma rodada. */
    suspend fun returnChunkToPending(trechoId: String) = mutateChunk(trechoId) {
        if (it.status == StatusTrecho.GERANDO) it.copy(status = StatusTrecho.PENDENTE) else null
    }

    /**
     * Pausa a geração (12.1). Por erro, o trecho fica `falhou` com o código (R8). Pela pessoa, sem erro.
     * Só sai de `pendente` ou `gerando`: `falhou` não vira `pausada`.
     */
    suspend fun pause(generationId: String, failedChunk: String? = null, code: String? = null, message: String? = null) {
        write {
            val g = db.generations().get(generationId) ?: return@write
            if (g.status != StatusGeracao.PENDENTE && g.status != StatusGeracao.GERANDO) return@write
            failedChunk?.let { db.chunks().get(it) }?.let { db.chunks().update(it.copy(status = StatusTrecho.FALHOU, erroCodigo = code)) }
            db.generations().update(g.copy(status = StatusGeracao.PAUSADA, erroCodigo = code, erroMensagem = message))
        }
        library.bump()
    }

    /** Falha a geração inteira (12.1: 401/403 ou sem chave, R8). Trechos `gerando` viram `falhou`. */
    suspend fun fail(generationId: String, code: String, message: String) {
        write {
            val g = db.generations().get(generationId) ?: return@write
            if (g.status == StatusGeracao.CONCLUIDA) return@write
            db.chunks().forGeneration(generationId).filter { it.status == StatusTrecho.GERANDO }
                .forEach { db.chunks().update(it.copy(status = StatusTrecho.FALHOU, erroCodigo = code)) }
            db.generations().update(g.copy(status = StatusGeracao.FALHOU, erroCodigo = code, erroMensagem = message))
        }
        library.bump()
    }

    /** "Retomar"/"Tentar de novo" (12.1): pausada/falhou → gerando; trechos `falhou`/`gerando` → `pendente`. */
    suspend fun resume(generationId: String) {
        write {
            val g = db.generations().get(generationId) ?: return@write
            if (g.status != StatusGeracao.PAUSADA && g.status != StatusGeracao.FALHOU) return@write
            db.chunks().forGeneration(generationId)
                .filter { it.status == StatusTrecho.FALHOU || it.status == StatusTrecho.GERANDO }
                .forEach { db.chunks().update(it.copy(status = StatusTrecho.PENDENTE, erroCodigo = null)) }
            db.generations().update(g.copy(status = StatusGeracao.GERANDO, erroCodigo = null, erroMensagem = null))
        }
        library.bump()
    }

    /**
     * "Cancelar" (12.1, C3): apaga os arquivos já gerados e remove a geração (trechos em cascata). O item
     * fica só com texto (ou com a geração antiga, se era uma troca de voz que não chegou ao trecho 0).
     * Não mexe em `concluida`.
     */
    suspend fun cancel(generationId: String) {
        val removed = write {
            val g = db.generations().get(generationId) ?: return@write false
            if (g.status == StatusGeracao.CONCLUIDA) return@write false
            deleteFiles(g.id)
            db.generations().delete(g)
            true
        }
        if (removed) registry.remove(generationId)
        library.bump()
    }

    /** "Pular trecho" (E9): grava 0,5 s de silêncio `.m4a` no lugar do trecho e o marca pronto como pulado, sem gasto. */
    suspend fun skipChunk(trechoId: String) {
        val replaced = lock.withLock {
            val chunk = db.chunks().get(trechoId) ?: return@withLock null
            if (chunk.status == StatusTrecho.PRONTO) return@withLock null
            val relative = audio.relativePath(chunk.geracaoId, chunk.ordem, FormatoAudio.M4A)
            audio.generationDir(chunk.geracaoId)
            val file = audio.file(relative)
            AudioCodec.writeSilence(file, 0.5)
            val duration = runCatching { AudioCodec.durationSeconds(file) }.getOrDefault(0.5)
            markChunkReadyLocked(trechoId, relative, FormatoAudio.M4A, duration, ChunkCost.FREE, skipped = true)
        }
        replaced?.let { registry.remove(it) }
        library.bump()
    }

    /** "Remover áudio" (seção 7.4): apaga do disco os arquivos e depois a geração. O texto do item fica. */
    suspend fun removeAudio(itemId: String) {
        write {
            db.items().get(itemId) ?: throw GenerationStoreException.ItemNaoEncontrado
            val g = db.generations().forItem(itemId) ?: return@write
            deleteFiles(g.id)
            db.generations().delete(g)
        }
        library.bump()
    }

    /**
     * "Remover todos os áudios" (T18, C4): apaga todas as gerações e arquivos; os textos ficam. Quem chama
     * cancela antes a geração em andamento na fila. Devolve quantas gerações foram removidas.
     */
    suspend fun removeAllAudio(): Int {
        val all = write {
            val all = db.generations().all()
            all.forEach { deleteFiles(it.id) }
            db.generations().deleteAll()
            all
        }
        all.forEach { registry.remove(it.id) }
        library.bump()
        return all.size
    }

    // MARK: - Abertura do app e faxina

    /**
     * Retomada ao abrir o app (R11): trechos `gerando` voltam para `pendente`. Devolve as gerações `gerando`
     * e `pendente`, na ordem em que foram pedidas; `pausada` só retoma por ação da pessoa.
     */
    suspend fun resumePending(): List<String> = write {
        db.chunks().resetGenerating()
        db.generations().withStatus(listOf(StatusGeracao.GERANDO.raw, StatusGeracao.PENDENTE.raw)).map { it.id }
    }

    /**
     * Na abertura: apaga (com arquivos) gerações sem item que não são troca registrada, e trocas cujo item
     * sumiu. Devolve quantas foram removidas.
     */
    suspend fun removeOrphanGenerations(): Int {
        val removed = write {
            val pending = registry.all().keys
            db.generations().orphans().filter { g ->
                val itemExists = registry.itemFor(g.id)?.let { db.items().get(it) } != null
                !(g.id in pending && itemExists)
            }.onEach { g ->
                deleteFiles(g.id)
                db.generations().delete(g)
            }.map { it.id }
        }
        removed.forEach { registry.remove(it) }
        if (removed.isNotEmpty()) library.bump()
        return removed.size
    }

    // MARK: - Leituras

    /** Retrato do item e da geração atual dele para o player e a exportação, ou nulo se o item sumiu. */
    suspend fun playerSnapshot(itemId: String): PlayerSnapshot? {
        val item = db.items().get(itemId) ?: return null
        val generation = db.generations().forItem(itemId)
        val chunks = generation?.let { db.chunks().forGeneration(it.id) } ?: emptyList()
        val timeline = chunks.map { c ->
            val ready = c.status == StatusTrecho.PRONTO
            TimelineChunk(
                id = c.id, order = c.ordem, text = c.texto,
                duration = if (ready) c.duracaoSegundos else null,
                file = if (ready) c.arquivoAudio?.let { audio.file(it) } else null,
                skipped = c.erroCodigo == GenerationErrorCode.PULADO,
            )
        }
        val failed = chunks.firstOrNull { it.status == StatusTrecho.FALHOU }
        return snapshotOf(item, generation, timeline, failed, isBeingReplaced(itemId))
    }

    private suspend fun snapshotOf(
        item: ItemBiblioteca, generation: GeracaoAudio?, chunks: List<TimelineChunk>, failed: Trecho?, replacing: Boolean,
    ) = PlayerSnapshot(
        itemId = item.id, title = item.titulo, source = item.dominio ?: item.nomeArquivo, urlOrigem = item.urlOrigem,
        cover = item.imagemCapa, origem = item.origem, idioma = item.idioma, createdAt = item.criadoEm,
        position = item.posicaoSegundos, state = item.estadoLeitura, totalCharacters = item.contagemCaracteres,
        generation = generation?.let { info(it.id) }, errorCode = generation?.erroCodigo,
        errorMessage = generation?.erroMensagem, failedChunk = failed?.let { FailedChunk(it.id, it.texto) },
        chunks = chunks, replacing = replacing,
    )

    /**
     * O item tem uma troca de voz ainda gerando ou na fila (R14). Troca pausada por erro ou cancelada
     * não conta: a voz antiga volta a tocar.
     */
    suspend fun isBeingReplaced(itemId: String): Boolean = registry.all().filterValues { it == itemId }.keys.any { gid ->
        val g = db.generations().get(gid)
        g != null && g.itemId == null && (g.status == StatusGeracao.GERANDO || g.status == StatusGeracao.PENDENTE)
    }

    /** Gerações do item que não terminaram: a atual (se não concluída) e a troca de voz em andamento (R14). */
    suspend fun unfinishedGenerations(itemId: String): List<String> {
        val ids = mutableListOf<String>()
        db.generations().forItem(itemId)?.takeIf { it.status != StatusGeracao.CONCLUIDA }?.let { ids += it.id }
        registry.all().filterValues { it == itemId }.keys.forEach { gid ->
            db.generations().get(gid)?.takeIf { it.status != StatusGeracao.CONCLUIDA }?.let { ids += gid }
        }
        return ids
    }

    /** Geração atual do item (nula se só texto). */
    suspend fun generationForItem(itemId: String): GeracaoAudio? = db.generations().forItem(itemId)

    /** Quantos itens têm áudio (T18). */
    suspend fun itemsWithAudioCount(): Int = db.generations().itemsWithAudioCount()

    // MARK: - Interno

    /** Aplica uma mudança à geração (nulo = nada a fazer). */
    private suspend fun mutate(generationId: String, change: (GeracaoAudio) -> GeracaoAudio?) {
        val changed = write {
            val g = db.generations().get(generationId) ?: return@write false
            val updated = change(g) ?: return@write false
            db.generations().update(updated); true
        }
        if (changed) library.bump()
    }

    /** Aplica uma mudança ao trecho (nulo = nada a fazer). */
    private suspend fun mutateChunk(trechoId: String, change: (Trecho) -> Trecho?) {
        write {
            val c = db.chunks().get(trechoId) ?: return@write
            change(c)?.let { db.chunks().update(it) }
        }
    }

    /** Apaga do disco os arquivos dos trechos da geração (a pasta inteira). */
    private fun deleteFiles(generationId: String) = audio.deleteGeneration(generationId)
}
