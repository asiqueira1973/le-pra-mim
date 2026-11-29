package com.dablab.lepramim.generation

import android.content.Context
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.domain.ProviderConfig
import com.dablab.lepramim.domain.VoiceSelection
import com.dablab.lepramim.providers.KeyStore
import com.dablab.lepramim.providers.ProviderError
import com.dablab.lepramim.providers.SpeechProvider
import com.dablab.lepramim.providers.SpeechProviders
import com.dablab.lepramim.providers.SynthesisContext
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

/**
 * Fila de geração (R7): uma geração ativa por vez no app; dentro dela, até 2 trechos em paralelo. Os
 * trechos ficam prontos em qualquer ordem; o player só avança em ordem.
 *
 * O estado da fila vive num despachante de uma thread só (o equivalente do `actor` do iOS). As ações
 * públicas são enfileiradas nesse despachante, na ordem em que foram chamadas, e devolvem o [Job]
 * (quem precisa esperar faz `.join()`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GenerationQueue(
    private val store: GenerationStore,
    /** Monta o provedor da geração (no app, `SpeechProviders.make`). Pode lançar [ProviderError.ChaveRecusada]. */
    private val makeProvider: (GenerationInfo) -> SpeechProvider,
    /** Estilo, estabilidade e similaridade do provedor, lidos quando a geração começa (seção 3.6). */
    private val config: (Provedor) -> ProviderConfig = { ProviderConfig() },
    private val retry: RetryPolicy = RetryPolicy(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    /** Construtor do app: provedores reais, chaves do [KeyStore] e ajustes das [Preferences]. */
    constructor(context: Context, store: GenerationStore, prefs: Preferences, keys: KeyStore) : this(
        store = store,
        makeProvider = { info ->
            SpeechProviders.make(context.applicationContext, VoiceSelection.of(info.provedor, info.modelo, info.vozId, info.vozNome), keys)
        },
        config = { prefs.config(it) },
    )

    companion object {
        /** Trechos em paralelo dentro de uma geração (R7). */
        const val PARALLEL_CHUNKS = 2
        /** Quanto esperar os trechos em andamento quando o segundo plano expira (R12). */
        const val EXPIRY_GRACE_MS = 5_000L
    }

    private val confined = Dispatchers.Default.limitedParallelism(1)

    private val _events = MutableSharedFlow<GenerationEvent>(extraBufferCapacity = 256)
    /** Trecho pronto, geração começou/parou, fila vazia. */
    val events: SharedFlow<GenerationEvent> = _events

    /** Gerações esperando a vez, em ordem de pedido. */
    private val waiting = ArrayDeque<String>()
    /** Geração em andamento. */
    @Volatile var activeId: String? = null
        private set
    private var runner: Job? = null
    /** Pausa pedida pela pessoa para a geração ativa. */
    private var pauseRequested = false
    /** O sistema encerrou o segundo plano: termina os trechos em andamento e para sem mudar o status. */
    private var expiring = false

    /** Nenhuma geração ativa nem esperando. */
    val isIdle: Boolean get() = activeId == null

    private fun act(block: suspend () -> Unit): Job = scope.launch(confined) { block() }

    /** Põe a geração na fila e começa se não houver outra ativa (R7). */
    fun enqueue(generationId: String): Job = act { enqueueNow(generationId) }

    private fun enqueueNow(generationId: String) {
        if (activeId == generationId || generationId in waiting) return
        waiting.addLast(generationId)
        startNextIfIdle()
    }

    /** Abertura do app (R11): devolve trechos interrompidos a `pendente` e enfileira o que rodava ou esperava. */
    fun resumeOnLaunch(): Job = act { resumeOnLaunchNow() }

    private suspend fun resumeOnLaunchNow() {
        runCatching { store.resumePending() }.getOrDefault(emptyList()).forEach { enqueueNow(it) }
    }

    /** Ao voltar ao app: se a fila está parada, retoma como na abertura (R11). Com geração ativa, não mexe. */
    fun resumeIfIdle(): Job = act { if (runner == null) resumeOnLaunchNow() }

    /**
     * O sistema encerrou o trabalho em segundo plano (R12, tempo do serviço esgotado): interrompe sem mudar
     * o status — a geração continua `gerando` e retoma pela R11.
     */
    fun suspendForBackgroundExpiry(): Job = act {
        waiting.clear()
        // Não interrompe as requisições em andamento: o áudio já está sendo cobrado e é salvo (princípio 4).
        // Só não começa trecho novo; a geração fica `gerando` e retoma pela R11.
        expiring = true
        // O Android dá poucos segundos depois do aviso de tempo esgotado: espera até 5 s e então interrompe.
        try {
            val job = runner
            if (job != null && withTimeoutOrNull(EXPIRY_GRACE_MS) { job.join() } == null) job.cancelAndJoin()
        } finally { expiring = false }
    }

    /**
     * "Pausar geração" (12.1). Na ativa, não começa trecho novo; as requisições em andamento terminam e são
     * salvas (princípio 4).
     */
    fun pause(generationId: String): Job = act {
        if (activeId == generationId) pauseRequested = true
        else {
            waiting.remove(generationId)
            store.pause(generationId)
        }
    }

    /** "Retomar"/"Tentar de novo" (12.1). Se a pausa ainda não terminou, só desfaz o pedido de pausa. */
    fun resume(generationId: String): Job = act { resumeNow(generationId) }

    private suspend fun resumeNow(generationId: String) {
        if (activeId == generationId && pauseRequested) {
            pauseRequested = false
            return
        }
        store.resume(generationId)
        enqueueNow(generationId)
    }

    /** "Cancelar" (C3): interrompe a ativa e apaga trechos e arquivos. */
    fun cancel(generationId: String): Job = act {
        waiting.remove(generationId)
        if (activeId == generationId) runner?.cancelAndJoin()
        store.cancel(generationId)
    }

    /** "Pular trecho" (E9) e retoma a geração. */
    suspend fun skipChunk(trechoId: String, generationId: String) {
        store.skipChunk(trechoId)
        resume(generationId).join()
    }

    /** Espera a fila esvaziar (testes). */
    suspend fun waitUntilIdle() {
        while (true) {
            val r = withContext(confined) { runner } ?: return
            r.join()
            // Dá a vez ao `finishRun` (que pode começar a próxima).
            withContext(confined) {}
        }
    }

    /** Começa a próxima geração da fila, se nenhuma estiver ativa. */
    private fun startNextIfIdle() {
        if (runner != null) return
        val next = waiting.removeFirstOrNull() ?: return
        activeId = next
        pauseRequested = false
        val job = scope.launch(confined, start = CoroutineStart.LAZY) { run(next) }
        runner = job
        job.invokeOnCompletion { scope.launch(confined) { finishRun(job) } }
        job.start()
    }

    /** Limpa a ativa e passa para a próxima; avisa quando a fila esvazia. */
    private fun finishRun(job: Job) {
        if (runner !== job) return
        runner = null
        activeId = null
        startNextIfIdle()
        if (runner == null) _events.tryEmit(GenerationEvent.Idle)
    }

    private fun emit(e: GenerationEvent) { _events.tryEmit(e) }

    /** Executa uma geração até concluir, pausar, falhar ou ser cancelada. */
    private suspend fun run(generationId: String) {
        try {
            val start = store.info(generationId) ?: return
            if (start.status == StatusGeracao.CONCLUIDA) return
            store.setGenerating(generationId)
            val provider = makeProvider(start)
            val cfg = config(start.provedor)
            emit(GenerationEvent.Progress(store.info(generationId) ?: start))
            when (val stop = runChunks(generationId, start, provider, cfg)) {
                Stop.Finished, Stop.Expired -> emit(GenerationEvent.Stopped(store.info(generationId), byError = false))
                Stop.UserPaused -> {
                    store.pause(generationId)
                    emit(GenerationEvent.Stopped(store.info(generationId), byError = false))
                }
                is Stop.Error -> {
                    val outcome = GenerationMessages.outcome(stop.error, start.provedor)
                    if (outcome.pause) store.pause(generationId, stop.failedChunk, outcome.code, outcome.message)
                    else store.fail(generationId, outcome.code, outcome.message)
                    emit(GenerationEvent.Stopped(store.info(generationId), byError = true))
                }
            }
        } catch (e: CancellationException) {
            emit(GenerationEvent.Stopped(null, byError = false))
            throw e
        } catch (e: ProviderError) {
            // Provedor pago sem chave: mesma reação do 401 (E7).
            withContext(NonCancellable) {
                val provedor = runCatching { store.info(generationId)?.provedor }.getOrNull() ?: Provedor.VOZ_APARELHO
                val outcome = GenerationMessages.outcome(e, provedor)
                runCatching { store.fail(generationId, outcome.code, outcome.message) }
                emit(GenerationEvent.Stopped(runCatching { store.info(generationId) }.getOrNull(), byError = true))
            }
        } catch (e: Exception) {
            emit(GenerationEvent.Stopped(runCatching { store.info(generationId) }.getOrNull(), byError = false))
        }
    }

    /** Como terminou a rodada de trechos. */
    private sealed class Stop {
        object Finished : Stop()
        object UserPaused : Stop()
        /** Segundo plano expirou (R12): a geração fica `gerando` e retoma pela R11. */
        object Expired : Stop()
        data class Error(val failedChunk: String, val error: ProviderError) : Stop()
    }

    /** Resultado de um trecho. */
    private sealed class ChunkResult {
        object Ready : ChunkResult()
        data class Failed(val chunk: String, val error: ProviderError) : ChunkResult()
        data class Cancelled(val chunk: String) : ChunkResult()
    }

    /**
     * Gera os trechos pendentes com até 2 em paralelo. O primeiro erro para de lançar trechos novos (os em
     * andamento terminam); 401/403 e sem saldo cancelam também os em andamento (R8).
     */
    private suspend fun runChunks(generationId: String, info: GenerationInfo, provider: SpeechProvider, cfg: ProviderConfig): Stop =
        coroutineScope {
            val jobs = store.pendingJobs(generationId).iterator()
            val results = Channel<ChunkResult>(Channel.UNLIMITED)
            val children = mutableListOf<Job>()
            var inFlight = 0
            var firstError: ChunkResult.Failed? = null

            fun launchNext(): Boolean {
                if (!jobs.hasNext()) return false
                val job = jobs.next()
                inFlight += 1
                // ATOMIC: o trecho sempre começa e sempre devolve um resultado, mesmo cancelado.
                children += launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
                    results.trySend(process(job, info, provider, cfg))
                }
                return true
            }

            repeat(PARALLEL_CHUNKS) { launchNext() }
            while (inFlight > 0) {
                val result = results.receive()
                inFlight -= 1
                var keepGoing = true
                when (result) {
                    ChunkResult.Ready -> store.info(generationId)?.let { emit(GenerationEvent.Progress(it)) }
                    is ChunkResult.Failed -> {
                        if (firstError == null) firstError = result
                        // Só o primeiro erro vira `falhou`; os outros voltam a `pendente` (12.2).
                        else store.returnChunkToPending(result.chunk)
                        if (result.error is ProviderError.ChaveRecusada || result.error is ProviderError.SemSaldo) keepGoing = false
                    }
                    is ChunkResult.Cancelled -> Unit
                }
                if (!keepGoing) children.forEach { it.cancel() }
                if (isActive && firstError == null && !pauseRequested && !expiring) launchNext()
            }
            val error = firstError
            when {
                error != null -> Stop.Error(error.chunk, error.error)
                pauseRequested -> Stop.UserPaused
                expiring && jobs.hasNext() -> Stop.Expired
                else -> Stop.Finished
            }
        }

    /**
     * Gera um trecho: marca `gerando`, sintetiza com a [RetryPolicy] (R8, contando tentativas), grava em
     * `Audio/<geração>/<ordem>.<formato>` e marca pronto com o gasto do trecho (R10). Áudio que chega depois
     * de um cancelamento é salvo do mesmo jeito (já foi cobrado, princípio 4).
     */
    private suspend fun process(job: ChunkJob, info: GenerationInfo, provider: SpeechProvider, cfg: ProviderConfig): ChunkResult {
        try {
            store.markChunkGenerating(job.id)
            val base = File(store.audio.generationDir(info.id), job.order.toString())
            val context = SynthesisContext(
                voiceId = info.vozId, model = info.modelo, language = info.language,
                previousText = job.previousText, nextText = job.nextText, outputWithoutExtension = base,
                styleInstructions = cfg.styleInstructions, stability = cfg.stability, similarity = cfg.similarity,
            )
            val audio = retry.run(onRetry = { store.incrementAttempts(job.id) }) { provider.synthesize(job.text, context) }
            withContext(NonCancellable) {
                val relative = store.audio.relativePath(info.id, job.order, audio.format)
                val target = store.audio.file(relative)
                if (audio.file.absoluteFile != target.absoluteFile) audio.file.renameTo(target)
                val cost = Estimates.gastoDoTrecho(job.text.length, info.provedor, info.modelo)
                store.markChunkReady(job.id, relative, audio.format, audio.durationSeconds, cost)
            }
            return ChunkResult.Ready
        } catch (e: CancellationException) {
            withContext(NonCancellable) { runCatching { store.returnChunkToPending(job.id) } }
            return ChunkResult.Cancelled(job.id)
        } catch (e: ProviderError) {
            return ChunkResult.Failed(job.id, e)
        } catch (e: Exception) {
            // Erro que não é do provedor (ex.: falha de gravação): tratado como instável, sem repetir.
            return ChunkResult.Failed(job.id, ProviderError.Instavel)
        }
    }
}
