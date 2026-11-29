package com.dablab.lepramim.app

import android.content.Context
import com.dablab.lepramim.data.AppDatabase
import com.dablab.lepramim.data.AudioStorage
import com.dablab.lepramim.data.LibraryRepository
import com.dablab.lepramim.data.ListenTodayStore
import com.dablab.lepramim.data.NewBadgeStore
import com.dablab.lepramim.data.ReplacementRegistry
import com.dablab.lepramim.domain.Preferences
import java.io.File
import com.dablab.lepramim.export.AudioExporter
import com.dablab.lepramim.generation.AudioJanitor
import com.dablab.lepramim.generation.BackgroundRunner
import com.dablab.lepramim.generation.GenerationEvent
import com.dablab.lepramim.generation.GenerationInfo
import com.dablab.lepramim.generation.GenerationNotifier
import com.dablab.lepramim.generation.GenerationQueue
import com.dablab.lepramim.generation.GenerationStore
import com.dablab.lepramim.player.PlayerController
import com.dablab.lepramim.providers.KeyStore
import com.dablab.lepramim.data.StatusGeracao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Contêiner dos serviços do app (equivale ao AppServices do iOS). */
class AppServices(val context: Context) {
    val prefs = Preferences(context)
    val db = AppDatabase.open(context)
    val audio = AudioStorage(File(context.filesDir, "Audio"))
    val library = LibraryRepository(db, audio)
    val listenToday = ListenTodayStore(prefs)
    val newBadges = NewBadgeStore(prefs)
    val replacements = ReplacementRegistry(prefs)

    // MARK: - Geração, player e exportação (agente C)

    /** Chaves dos provedores (armazenamento seguro do Android). */
    val keys by lazy { KeyStore(context) }
    /** Único ponto de escrita de gerações, trechos e gastos (seção 7.5). */
    val generations = GenerationStore(db, audio, library, replacements)
    /** Fila de geração (R7, R8, R11). */
    val queue by lazy { GenerationQueue(context, generations, prefs, keys) }
    /** Notificações da geração (canais "geracao" e "avisos", N1). */
    val generationNotifier by lazy { GenerationNotifier(context) }
    private val background by lazy { BackgroundRunner(context, generationNotifier) }
    /** Player do app (ExoPlayer + MediaSession no PlaybackService). Criar na thread principal. */
    val player by lazy { PlayerController(context, generations, library, prefs, listenToday, queue) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var didLaunch = false
    private var eventsWired = false
    private val _activeGeneration = MutableStateFlow<GenerationInfo?>(null)
    /** Geração em andamento (Biblioteca e player). */
    val activeGeneration: StateFlow<GenerationInfo?> = _activeGeneration

    /**
     * Chamar quando o app fica ativo (onStart da Activity), na thread principal. Na primeira vez:
     * removeOrphanGenerations → AudioJanitor.sweep → queue.resumeOnLaunch (R11) → reabre o último item no
     * mini player, parado na posição salva (seção 3.5). Nas seguintes: resumeIfIdle. (A caixa de entrada do
     * Compartilhar, R4, é processada à parte, depois disto.)
     */
    suspend fun onAppBecameActive() {
        wireGenerationEvents()
        if (!didLaunch) {
            didLaunch = true
            runCatching { generations.removeOrphanGenerations() }
            // Itens apagados ou arquivados por fora saem da fila (R25).
            runCatching { listenToday.prune(library.activeItems().map { it.id }.toSet()) }
            runCatching { AudioJanitor.sweep(db, audio) }
            runCatching { AudioExporter.clearAll(context) }
            queue.resumeOnLaunch().join()
            restoreLastPlayed()
        } else {
            queue.resumeIfIdle()
        }
    }

    /** Liga os avisos da fila ao segundo plano (R12), às listas e à notificação N1. */
    private fun wireGenerationEvents() {
        if (eventsWired) return
        eventsWired = true
        player.onQueueItemStarted = { id ->
            newBadges.clear(id)
            prefs.lastPlayedItemId = id
            library.bump()
        }
        appScope.launch {
            queue.events.collect { e ->
                when (e) {
                    is GenerationEvent.Progress -> {
                        _activeGeneration.value = e.info
                        background.begin(e.info)
                    }
                    is GenerationEvent.Stopped -> {
                        _activeGeneration.value = null
                        // N1 é "Geração pausada": só para pausa por erro, não para falha (E7).
                        val info = e.info
                        if (e.byError && info != null && info.status == StatusGeracao.PAUSADA) generationNotifier.notifyPaused(info.title)
                    }
                    GenerationEvent.Idle -> background.end()
                }
                library.bump()
            }
        }
    }

    /** Abre o item no player e lembra dele para a próxima abertura; tira o selo "Novo" (A11). */
    fun openInPlayer(itemId: String, autoplay: Boolean = true) {
        newBadges.clear(itemId)
        prefs.lastPlayedItemId = itemId
        player.open(itemId, autoplay)
        library.bump()
    }

    /** Reabre o último item no mini player, parado na posição salva (critério 8.8). */
    suspend fun restoreLastPlayed() {
        val id = prefs.lastPlayedItemId ?: return
        if (player.itemId != null || library.item(id) == null) return
        player.open(id, autoplay = false).join()
    }

    /**
     * Enfileira uma geração recém-criada ("Criar áudio"). Numa troca de voz do item aberto (R14), o player
     * para a voz antiga já. A tela pede a permissão de notificação antes, se
     * `generationNotifier.shouldAskPermission(prefs, total)` (A8).
     */
    suspend fun enqueue(generationId: String) {
        wireGenerationEvents()
        queue.enqueue(generationId).join()
        if (player.itemId != null) player.refresh().join()
    }

    /** Para as gerações do item (a atual e uma troca em andamento, R14) e o player, antes de apagar ou remover áudio. */
    private suspend fun cancelGenerations(itemId: String) {
        runCatching { generations.unfinishedGenerations(itemId) }.getOrDefault(emptyList()).forEach { queue.cancel(it).join() }
        if (player.itemId == itemId) player.close()
    }

    /** Apagar (C2): para a geração e o player do item e apaga texto e áudio. */
    suspend fun deleteItem(itemId: String) {
        cancelGenerations(itemId)
        library.delete(itemId)
        newBadges.clear(itemId)
        if (listenToday.contains(itemId)) { listenToday.remove(itemId); player.queueChanged(listenToday.ids) }
        if (prefs.lastPlayedItemId == itemId) prefs.lastPlayedItemId = null
        library.bump()
    }

    /** "Remover áudio": para a geração e o player do item; o texto fica. */
    suspend fun removeAudio(itemId: String) {
        cancelGenerations(itemId)
        runCatching { generations.removeAudio(itemId) }
    }

    /** Arquivar / desarquivar (T2, T19). Arquivar para o player do item e tira do Ouvir hoje (R25). */
    suspend fun setArchived(itemId: String, archived: Boolean) {
        if (archived) library.archive(itemId) else library.unarchive(itemId)
        if (archived && player.itemId == itemId) player.close()
        if (archived && listenToday.contains(itemId)) { listenToday.remove(itemId); player.queueChanged(listenToday.ids) }
    }

    /** "Remover todos os áudios" (C4): para a fila e o player e apaga as gerações. */
    suspend fun removeAllAudio(): Int {
        queue.activeId?.let { queue.cancel(it).join() }
        player.close()
        return runCatching { generations.removeAllAudio() }.getOrDefault(0)
    }
}
