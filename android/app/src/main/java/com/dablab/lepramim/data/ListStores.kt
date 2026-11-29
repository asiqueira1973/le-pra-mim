package com.dablab.lepramim.data

import com.dablab.lepramim.domain.Preferences

/** Fila "Ouvir hoje" (R25): ids dos itens na ordem de escuta, nas preferências (fora do schema). */
class ListenTodayStore(private val prefs: Preferences) {
    private val key = "ouvirHoje"
    val ids: List<String> get() = prefs.stringList(key)
    fun contains(id: String) = id in ids
    /** Põe no fim, sem duplicar. */
    fun add(id: String) { if (!contains(id)) prefs.setStringList(key, ids + id) }
    fun remove(id: String) = prefs.setStringList(key, ids - id)
    /** Reordena (arrastar na T24) para a ordem dada. */
    fun setOrder(list: List<String>) = prefs.setStringList(key, list.distinct())
    /** "Limpar lista" (OH6): só esvazia a fila. */
    fun clear() = prefs.setStringList(key, emptyList())
    /** Tira ids de itens que não existem mais ou foram arquivados. */
    fun prune(valid: Set<String>) { val kept = ids.filter { it in valid }; if (kept != ids) prefs.setStringList(key, kept) }
}

/** Selo "Novo" dos itens que vieram do Compartilhar e ainda não foram abertos. */
class NewBadgeStore(private val prefs: Preferences) {
    private val key = "itensNovos"
    fun isNew(id: String) = id in prefs.stringList(key)
    fun mark(id: String) { val l = prefs.stringList(key); if (id !in l) prefs.setStringList(key, l + id) }
    fun clear(id: String) = prefs.setStringList(key, prefs.stringList(key) - id)
    fun all(): Set<String> = prefs.stringList(key).toSet()
}

/** Troca de voz em andamento (R14): id da geração nova → id do item que ela vai substituir. */
class ReplacementRegistry(private val prefs: Preferences) {
    private val key = "substituicoesDeGeracao"
    fun all(): Map<String, String> = prefs.stringMap(key)
    fun itemFor(generationId: String): String? = all()[generationId]
    fun register(generationId: String, itemId: String) { prefs.setStringMap(key, all() + (generationId to itemId)) }
    fun remove(generationId: String) { prefs.setStringMap(key, all() - generationId) }
    /** Geração nova em preparo para o item, se houver. */
    fun generationFor(itemId: String): String? = all().entries.firstOrNull { it.value == itemId }?.key
}
