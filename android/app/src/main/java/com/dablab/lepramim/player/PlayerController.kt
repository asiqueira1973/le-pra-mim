package com.dablab.lepramim.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.dablab.lepramim.data.EstadoLeitura
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.ListenTodayStore
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.domain.AudioExportPolicy
import com.dablab.lepramim.generation.GenerationEvent
import com.dablab.lepramim.generation.GenerationMessages
import com.dablab.lepramim.generation.GenerationQueue
import com.dablab.lepramim.generation.GenerationStore
import com.dablab.lepramim.generation.PlayerSnapshot
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Player do item (épico 8.8): ExoPlayer sobre os arquivos dos trechos prontos, em ordem, com a linha do
 * tempo global (R21), a transcrição (R20) e o acompanhamento da escuta (R13). Toca enquanto a geração
 * acontece: começa no trecho 0 e, se o seguinte não estiver pronto, espera (G2) e continua sozinho.
 *
 * Singleton dos [com.dablab.lepramim.app.AppServices]. O ExoPlayer é dele; o [PlaybackService] só embrulha
 * esse player numa `MediaSession` (tela de bloqueio, notificação, fones) através de [sessionPlayer].
 * Tudo roda na thread principal: chame os métodos dela (as telas já estão lá).
 */
class PlayerController(
    private val context: Context,
    private val store: GenerationStore,
    private val library: LibraryRepository,
    private val prefs: Preferences,
    private val listenToday: ListenTodayStore,
    queue: GenerationQueue?,
) {
    companion object {
        /** Velocidades permitidas (critério 8.8). */
        val RATES = Preferences.RATES
        /** Intervalo do relógio do player. */
        private const val TICK_MS = 500L
        /** "Anterior" depois de 3 s volta ao início do item (R25). */
        private const val PREVIOUS_RESTART_SECONDS = 3.0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** Serializa as operações que leem o banco (abrir, atualizar, fila). */
    private val opLock = Mutex()

    private val _state = MutableStateFlow(PlayerState())
    /** Estado para as telas T10/T11. */
    val state: StateFlow<PlayerState> = _state

    /** Retrato atual do item carregado. */
    var snapshot: PlayerSnapshot? = null
        private set
    private var timeline = PlaybackTimeline.EMPTY
    private var transcript = TranscriptTimeline(PlaybackTimeline.EMPTY)
    private var currentTime = 0.0
    private var isPlaying = false
    private var isWaiting = false
    private var rate = 1.0
    private val cursor = ListenTodayCursor()
    private var tracker = PlaybackTracker(EstadoLeitura.NAO_OUVIDO)
    private val listeningClock = ListeningClock()
    /** Trecho tocando agora e índice do trecho que é o item 0 da lista do ExoPlayer. */
    private var currentIndex = 0
    private var baseIndex = 0
    private var controllerFuture: ListenableFuture<MediaController>? = null

    /** Um item da fila "Ouvir hoje" começou (selo "Novo" e último tocado, nos serviços). */
    var onQueueItemStarted: ((String) -> Unit)? = null

    /** Item carregado. */
    val itemId: String? get() = snapshot?.itemId

    /** ExoPlayer do app (criado na thread principal no primeiro uso). */
    val exo: ExoPlayer by lazy {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .also { it.addListener(listener) }
    }

    /** Player que a `MediaSession` expõe: comandos remotos passam pelas regras do player (R21, R25). */
    val sessionPlayer: Player by lazy { SessionPlayer(exo, this) }

    init {
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                handleTick()
            }
        }
        queue?.let { q ->
            scope.launch {
                q.events.collect { e ->
                    when (e) {
                        is GenerationEvent.Progress -> if (e.info.itemId != null && e.info.itemId == itemId) refresh().join()
                        is GenerationEvent.Stopped -> if (itemId != null) refresh().join()
                        GenerationEvent.Idle -> Unit
                    }
                }
            }
        }
    }

    // MARK: - Estado derivado

    /** O ExoPlayer está de fato tocando (testes: a tela não diz "pausado" com som saindo). */
    val isAudioRunning: Boolean get() = exo.isPlaying

    /** Ouvido até o fim e parado: o mini player some. */
    val isFinished: Boolean
        get() = timeline.isComplete && timeline.endTime > 0 && !isPlaying && currentTime >= timeline.endTime - 0.25

    /** Troca de voz em andamento (R14). */
    val isReplacing: Boolean get() = snapshot?.replacing == true

    /** Nenhum trecho pronto ainda, ou troca de voz: "Preparando o áudio…". */
    val isPreparing: Boolean
        get() = isReplacing || (snapshot?.generation != null && timeline.chunks.firstOrNull()?.isReady != true)

    /** Fila "Ouvir hoje" tocando (R25). */
    val isQueueActive: Boolean get() = cursor.isActive

    // MARK: - Abrir e atualizar

    /**
     * Abre o item avulso (sai do modo fila): lê os trechos, volta à posição salva e, se `autoplay`, começa a
     * tocar assim que houver trecho pronto. Velocidade: a atual se já tocava, senão a padrão (T12).
     */
    fun open(itemId: String, autoplay: Boolean = true): Job = scope.launch {
        opLock.withLock {
            val wasPlaying = isPlaying
            setQueue(null)
            loadItem(itemId, autoplay, fromStartIfFinished = false)
            setRate(if (wasPlaying) rate else prefs.defaultRate)
        }
    }

    /** Carrega um item. Na fila, item já ouvido toca do início (R25). */
    private suspend fun loadItem(itemId: String, autoplay: Boolean, fromStartIfFinished: Boolean) {
        if (snapshot?.itemId != itemId) {
            pause()
            exo.clearMediaItems()
            snapshot = null
            isWaiting = false
        }
        val fresh = runCatching { store.playerSnapshot(itemId) }.getOrNull() ?: return publish()
        apply(fresh)
        tracker = PlaybackTracker(fresh.state)
        val fromStart = fromStartIfFinished && fresh.state == EstadoLeitura.CONCLUIDO
        currentTime = if (fromStart) 0.0 else minOf(fresh.position, timeline.endTime)
        rebuildQueue(currentTime)
        if (autoplay) play() else publish()
    }

    /**
     * A geração avançou (aviso da fila): relê os trechos e, se estava esperando o próximo, continua sozinho.
     * R14: quando começa uma troca de voz, a voz antiga para; quando o trecho 0 da nova fica pronto, a
     * posição volta a 0 e o player começa sozinho com ela.
     */
    fun refresh(): Job = scope.launch { opLock.withLock { refreshNow() } }

    private suspend fun refreshNow() {
        val id = itemId ?: return
        val fresh = runCatching { store.playerSnapshot(id) }.getOrNull()
        if (fresh == null) return close()
        if (itemId != id) return
        val wasWaiting = isWaiting || (isPlaying && isPreparing && exo.mediaItemCount == 0)
        val wasReplacing = isReplacing
        val oldIds = timeline.chunks.map { it.id }.toSet()
        val queuedIds = (baseIndex until baseIndex + exo.mediaItemCount).mapNotNull { timeline.chunks.getOrNull(it)?.id }
        apply(fresh)
        if (fresh.replacing && !wasReplacing) pause()
        val freshIds = fresh.chunks.map { it.id }.toSet()
        val swapped = wasReplacing && !fresh.replacing && oldIds != freshIds
        if (!freshIds.containsAll(queuedIds) || swapped) {
            // Trechos sumiram (cancelada, C3, ou trocada, R14): o áudio foi apagado — recomeça do que existe.
            pause()
            if (swapped) tracker = PlaybackTracker(fresh.state)
            currentTime = if (swapped) 0.0 else minOf(currentTime, timeline.endTime)
            rebuildQueue(currentTime)
            if (swapped) play() else publish()
            return
        }
        if (exo.mediaItemCount > 0 && exo.playbackState != Player.STATE_ENDED) appendReadyChunks()
        if (wasWaiting && timeline.chunks.getOrNull(currentIndex)?.isReady == true) {
            rebuildQueue(currentTime)
            isWaiting = false
            play()
            return
        }
        publish()
    }

    // MARK: - Controles

    /** Toca (ou continua). Sem trecho pronto na posição, fica esperando (G2/"Preparando"). */
    fun play() {
        // Durante a troca de voz não volta para a voz antiga (R14).
        if (snapshot == null || isReplacing) return publish()
        if (isFinished) {
            currentTime = 0.0
            rebuildQueue(0.0)
        }
        if (exo.mediaItemCount == 0 || exo.playbackState == Player.STATE_ENDED) rebuildQueue(currentTime)
        if (exo.mediaItemCount == 0) {
            isWaiting = !timeline.isComplete
            isPlaying = !timeline.isComplete
            return publish()
        }
        ensureSession()
        exo.setPlaybackSpeed(rate.toFloat())
        if (exo.playbackState == Player.STATE_IDLE) exo.prepare()
        exo.play()
        isPlaying = true
        isWaiting = false
        listeningClock.reset()
        publish()
    }

    /** Pausa e salva a posição (critério 8.8). */
    fun pause() {
        syncTime()
        exo.pause()
        listeningClock.reset()
        val wasPlaying = isPlaying
        isPlaying = false
        isWaiting = false
        if (wasPlaying) savePosition(null)
        publish()
    }

    /** Alterna tocar/pausar. */
    fun togglePlayPause() = if (isPlaying) pause() else play()

    /** ±15 s atravessando trechos (R21). */
    fun skip(delta: Double) {
        syncTime()
        seek(timeline.skip(currentTime, delta))
    }

    /** Vai para o instante global (barra, toque numa frase, tela de bloqueio). */
    fun seek(time: Double) {
        val target = minOf(maxOf(0.0, time), timeline.endTime)
        currentTime = target
        val resume = isPlaying
        rebuildQueue(target)
        if (resume) play()
        savePosition(null)
        publish()
    }

    /** Tocar numa frase leva ao início dela (R20). */
    fun seekToSentence(index: Int) {
        transcript.sentences.getOrNull(index)?.let { seek(it.start) }
    }

    /** Troca a velocidade sem alterar o tom (0,75× a 2×, critério 8.8). */
    fun setRate(newRate: Double) {
        rate = RATES.firstOrNull { it == newRate } ?: newRate.coerceIn(RATES.first(), RATES.last())
        exo.setPlaybackSpeed(rate.toFloat())
        publish()
    }

    /** Fecha o player (troca de item, apagar, arquivar): salva e limpa a tela de bloqueio. */
    fun close() {
        setQueue(null)
        pause()
        exo.stop()
        exo.clearMediaItems()
        snapshot = null
        timeline = PlaybackTimeline.EMPTY
        transcript = TranscriptTimeline(PlaybackTimeline.EMPTY)
        currentTime = 0.0
        publish()
    }

    // MARK: - Fila "Ouvir hoje" (R25)

    /**
     * "Tocar tudo" (sem `startAt`) ou tocar num item da T24: toca a fila a partir dele, na ordem do
     * [ListenTodayStore]. Sem nenhum item com áudio dali em diante, não mexe no que já toca.
     */
    fun playListenToday(startAt: String? = null): Job = scope.launch {
        opLock.withLock {
            val ids = listenToday.ids
            val index = startAt?.let { ids.indexOf(it) }?.takeIf { it >= 0 } ?: 0
            if (index !in ids.indices) return@withLock
            val wasPlaying = isPlaying
            val target = ListenTodayCursor.playableIndex(ids, index, 1) { isPlayable(it) } ?: return@withLock
            setQueue(ids)
            startQueueItem(target)
            setRate(if (wasPlaying) rate else prefs.defaultRate)
        }
    }

    /** Próximo item da fila (fim do item, fones, tela de bloqueio). No fim da fila, para e sai do modo fila. */
    fun next(): Job = scope.launch { opLock.withLock { nextInQueue() } }

    private suspend fun nextInQueue() {
        val ids = cursor.ids ?: return
        val target = ListenTodayCursor.playableIndex(ids, cursor.nextIndex, 1) { isPlayable(it) }
        if (target != null) startQueueItem(target) else endQueue()
    }

    /** Item anterior; passados 3 s do item, ou sem anterior com áudio, volta ao início do atual. */
    fun previous(): Job = scope.launch {
        opLock.withLock {
            val ids = cursor.ids ?: return@withLock
            syncTime()
            val start = (cursor.queueIndex ?: cursor.nextIndex) - 1
            val target = if (currentTime <= PREVIOUS_RESTART_SECONDS) {
                ListenTodayCursor.playableIndex(ids, start, -1) { isPlayable(it) }
            } else null
            if (target != null) startQueueItem(target) else seek(0.0)
        }
    }

    /** A fila mudou na T24 enquanto toca (reordenar, remover, limpar): o item atual continua. */
    fun queueChanged(ids: List<String>) {
        cursor.changed(ids, itemId)
        publish()
    }

    /** Tem áudio ou ainda vai ter (gerando, na fila, troca de voz). */
    private suspend fun isPlayable(itemId: String): Boolean {
        val s = runCatching { store.playerSnapshot(itemId) }.getOrNull() ?: return false
        val g = s.generation ?: return false
        if (s.replacing || s.chunks.any { it.isReady }) return true
        return g.status == StatusGeracao.GERANDO || g.status == StatusGeracao.PENDENTE || g.status == StatusGeracao.CONCLUIDA
    }

    /** Toca o item da fila na posição `index`. */
    private suspend fun startQueueItem(index: Int) {
        val ids = cursor.ids ?: return
        val id = ids.getOrNull(index) ?: return
        cursor.started(index)
        loadItem(id, autoplay = true, fromStartIfFinished = true)
        onQueueItemStarted?.invoke(id)
    }

    /** Fim da fila: para de verdade e sai do modo fila. */
    private fun endQueue() {
        pause()
        setQueue(null)
    }

    private fun setQueue(ids: List<String>?) {
        cursor.set(ids)
        publish()
    }

    // MARK: - Interno

    /** Aplica um retrato novo: linha do tempo e transcrição. */
    private fun apply(fresh: PlayerSnapshot) {
        snapshot = fresh
        val complete = fresh.generation?.status == StatusGeracao.CONCLUIDA
        val newTimeline = PlaybackTimeline(fresh.chunks, complete, fresh.totalCharacters)
        if (newTimeline != timeline) {
            timeline = newTimeline
            transcript = TranscriptTimeline(newTimeline, fresh.idioma)
        }
    }

    /** Metadados da tela de bloqueio: título, fonte (artista) e capa. */
    private fun mediaItem(index: Int): MediaItem? {
        val chunk = timeline.chunks.getOrNull(index) ?: return null
        val file = chunk.file ?: return null
        val s = snapshot
        val meta = MediaMetadata.Builder()
            .setTitle(s?.title)
            .setArtist(s?.source)
            .setIsPlayable(true)
            .apply { s?.cover?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) } }
            .build()
        return MediaItem.Builder().setMediaId(chunk.id).setUri(Uri.fromFile(file)).setMediaMetadata(meta).build()
    }

    /** Refaz a lista do ExoPlayer a partir do instante global: trecho atual (no deslocamento) e os prontos seguintes. */
    private fun rebuildQueue(time: Double) {
        val keepPlaying = exo.playWhenReady
        exo.clearMediaItems()
        baseIndex = 0
        if (timeline.chunks.isEmpty()) return
        val (index, offset) = timeline.locate(time)
        currentIndex = index
        if (!timeline.chunks[index].isReady) return
        val items = mutableListOf<MediaItem>()
        var i = index
        while (true) {
            val item = (if (timeline.chunks.getOrNull(i)?.isReady == true) mediaItem(i) else null) ?: break
            items += item
            i += 1
        }
        baseIndex = index
        exo.setMediaItems(items, 0, (offset * 1000).toLong())
        exo.prepare()
        exo.playWhenReady = keepPlaying && isPlaying
    }

    /** Acrescenta à lista os trechos prontos e consecutivos depois dos já colocados. */
    private fun appendReadyChunks() {
        var next = baseIndex + exo.mediaItemCount
        while (timeline.chunks.getOrNull(next)?.isReady == true) {
            mediaItem(next)?.let { exo.addMediaItem(it) } ?: break
            next += 1
        }
    }

    /** Lê o instante global do ExoPlayer. */
    private fun syncTime() {
        if (exo.mediaItemCount == 0 || exo.playbackState == Player.STATE_ENDED) return
        currentIndex = baseIndex + exo.currentMediaItemIndex
        currentTime = timeline.start(currentIndex) + exo.currentPosition / 1000.0
    }

    /** Relógio: atualiza o instante global, aplica a R13 e salva a cada 5 s. */
    private fun handleTick() {
        if (!isPlaying || !exo.isPlaying) return
        syncTime()
        // Tempo de relógio tocando (não de mídia: a 2× conta o real).
        val played = listeningClock.delta(SystemClock.elapsedRealtime())
        val update = tracker.advance(played, currentTime, timeline.displayDuration, timeline.isComplete)
        record(update)
        publish()
    }

    /**
     * A lista do ExoPlayer acabou: sem o próximo trecho pronto, espera (G2); com a geração concluída,
     * conclui (R13) e, na fila "Ouvir hoje", passa para o próximo item (R25).
     */
    private fun handleListEnded() {
        if (exo.mediaItemCount == 0 || snapshot == null) return
        val finished = baseIndex + exo.mediaItemCount - 1
        currentIndex = finished + 1
        currentTime = timeline.start(minOf(currentIndex, timeline.chunks.size))
        if (currentIndex >= timeline.chunks.size && timeline.isComplete) {
            isPlaying = false
            isWaiting = false
            exo.pause()
            listeningClock.reset()
            savePosition(tracker.reachedEnd())
            if (cursor.isActive) next()
        } else if (isPlaying) {
            isWaiting = true
            // Pode ter ficado pronto entre o último aviso e o fim da lista.
            refresh()
        }
        publish()
    }

    /** Trecho que não abre (arquivo ilegível): tratado como fim dele; segue para o próximo. */
    private fun handleError() {
        if (snapshot == null) return
        val failed = baseIndex + exo.currentMediaItemIndex
        currentIndex = failed + 1
        currentTime = timeline.start(minOf(currentIndex, timeline.chunks.size))
        val resume = isPlaying
        rebuildQueue(currentTime)
        if (resume) play() else publish()
    }

    /** Grava o que o acompanhamento pediu (estado, posição, tempo ouvido). */
    private fun record(update: TrackerUpdate) {
        val id = itemId ?: return
        val position = currentTime
        scope.launch {
            runCatching {
                if (update.listened > 0) library.addListening(id, update.listened)
                if (update.savePosition || update.state != null) library.updatePlayback(id, position, update.state)
            }
        }
    }

    /** Salva a posição (e o estado, se mudou). */
    private fun savePosition(state: EstadoLeitura?) {
        val id = itemId ?: return
        val position = currentTime
        scope.launch { runCatching { library.updatePlayback(id, position, state) } }
    }

    /** Liga a `MediaSession` (tela de bloqueio, notificação e fones) conectando um controlador ao serviço. */
    private fun ensureSession() {
        if (controllerFuture != null) return
        runCatching {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            controllerFuture = MediaController.Builder(context, token).buildAsync()
        }
    }

    /** Publica o estado para as telas. */
    private fun publish() {
        val s = snapshot
        val g = s?.generation
        val phase = when {
            s == null -> PlayerPhase.NONE
            isPreparing -> PlayerPhase.PREPARING
            isWaiting -> PlayerPhase.WAITING
            else -> PlayerPhase.READY
        }
        val generating = g != null && (g.status == StatusGeracao.PENDENTE || g.status == StatusGeracao.GERANDO)
        _state.value = PlayerState(
            itemId = s?.itemId, title = s?.title ?: "", source = s?.source, urlOrigem = s?.urlOrigem, cover = s?.cover,
            origem = s?.origem, idioma = s?.idioma, createdAt = s?.createdAt, totalCharacters = s?.totalCharacters ?: 0,
            isPlaying = isPlaying, position = currentTime, duration = timeline.displayDuration,
            progress = timeline.progress(currentTime), rate = rate, phase = phase,
            sentences = transcript.sentences, currentSentence = transcript.index(currentTime),
            generation = g, generationProgressText = if (generating) GenerationMessages.progresso(g!!.ready, g.total) else null,
            errorCode = s?.errorCode, errorMessage = s?.errorMessage, failedChunk = s?.failedChunk,
            replacing = s?.replacing == true, isFinished = isFinished,
            canExport = AudioExportPolicy.canExport(g?.status, g?.provedor),
            queueLabel = if (s != null) cursor.label else null, isQueueActive = cursor.isActive,
        )
    }

    // Para o SessionPlayer: valores globais e ações vindas da tela de bloqueio e dos fones.
    internal val globalPositionMs: Long get() { syncTime(); return (currentTime * 1000).toLong() }
    internal val globalDurationMs: Long get() = if (snapshot == null) C.TIME_UNSET else (timeline.displayDuration * 1000).toLong()
    internal val reportsPlaying: Boolean get() = isPlaying

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) handleListEnded()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Fones desconectados ou foco perdido de vez (outro app tocando): pausa e salva.
            if (!playWhenReady && isPlaying && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST &&
                reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
            ) pause()
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            // Interrupção (ligação, alarme): pausa e não retoma sozinho (critério 8.8).
            if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS && isPlaying) pause()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) { syncTime(); publish() }
        }

        override fun onPlayerError(error: PlaybackException) = handleError()
    }
}
