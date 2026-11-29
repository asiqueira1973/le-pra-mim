package com.dablab.lepramim.ui.library

import com.dablab.lepramim.app.AppServices
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.generation.Chunker
import com.dablab.lepramim.generation.GenerationRequest
import com.dablab.lepramim.generation.chunkLimit
import com.dablab.lepramim.providers.ProviderAvailability
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.ReviewRequest

/**
 * "Adicionar ao Ouvir hoje" (R25, equivale ao `ListenTodayAdder` do iOS): põe o item no fim da fila e,
 * se ele ainda não tem áudio, decide a geração com a voz padrão (`ProviderAvailability.initialVoice`):
 * voz do aparelho gera direto (grátis); voz paga abre a Revisar para confirmar o custo.
 * Geração que falhou sem nenhum trecho pronto não conta como áudio: gera de novo pela troca de voz (R14).
 */
suspend fun addToListenToday(services: AppServices, itemId: String, nav: Navigator) {
    val item = services.library.item(itemId) ?: return
    services.listenToday.add(itemId)
    services.player.queueChanged(services.listenToday.ids)
    services.library.bump()
    val generation = runCatching { services.generations.generationForItem(itemId) }.getOrNull()
    val failedEmpty = generation != null && generation.status == StatusGeracao.FALHOU && generation.trechosProntos == 0
    if (generation != null && !failedEmpty) return
    val voice = ProviderAvailability.initialVoice(services.context, services.prefs, services.keys, item.idioma)
    if (voice.provider != Provedor.VOZ_APARELHO) {
        nav.openReview(if (failedEmpty) ReviewRequest.Regenerate(itemId) else ReviewRequest.Existing(itemId, forListenToday = true))
        return
    }
    val chunks = Chunker.chunk(item.texto, Provedor.VOZ_APARELHO.chunkLimit, item.idioma)
    if (chunks.isEmpty()) return
    val request = GenerationRequest(provedor = Provedor.VOZ_APARELHO, modelo = null, vozId = voice.vozId, vozNome = voice.vozNome)
    val id = runCatching {
        if (failedEmpty) services.generations.createReplacementGeneration(itemId, request, chunks)
        else services.generations.createGeneration(itemId, request, chunks)
    }.getOrNull() ?: return
    services.enqueue(id)
    services.library.bump()
}

/** "Remover do Ouvir hoje" (menu da T2 e deslizar na T24, OH4/OH9). */
fun removeFromListenToday(services: AppServices, itemId: String) {
    if (!services.listenToday.contains(itemId)) return
    services.listenToday.remove(itemId)
    services.player.queueChanged(services.listenToday.ids)
    services.library.bump()
}

/** Reordenar na T24: grava a nova ordem dos itens visíveis (ids invisíveis ficam no fim). */
fun reorderListenToday(services: AppServices, visibleOrder: List<String>) {
    val rest = services.listenToday.ids.filter { it !in visibleOrder }
    services.listenToday.setOrder(visibleOrder + rest)
    services.player.queueChanged(services.listenToday.ids)
    services.library.bump()
}

/**
 * "Tocar tudo" (sem `startAt`) ou tocar num item da T24 (OH3).
 * @return se a fila começou a tocar (algum item dali em diante tinha áudio).
 */
suspend fun playListenToday(services: AppServices, startAt: String? = null): Boolean {
    services.player.playListenToday(startAt).join()
    return services.player.state.value.isQueueActive
}

/** "Limpar lista" (OH6): os itens ficam na Biblioteca com o áudio. */
fun clearListenToday(services: AppServices) {
    services.listenToday.clear()
    services.player.queueChanged(emptyList())
    services.library.bump()
}
