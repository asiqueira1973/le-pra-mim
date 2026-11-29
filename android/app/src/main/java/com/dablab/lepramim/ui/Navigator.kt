package com.dablab.lepramim.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dablab.lepramim.importing.ImportedText
import com.dablab.lepramim.ui.settings.SettingsRoute

/** O que a Revisar (T5) abre: importação nova, item já salvo ou "Gerar de novo com outra voz" (R14). */
sealed interface ReviewRequest {
    /** Importação nova (T3/T4) — o item só é criado em Salvar/Criar áudio. */
    data class New(val imported: ImportedText) : ReviewRequest
    /** Item já salvo sem áudio. `forListenToday`: veio do "Adicionar ao Ouvir hoje" (R25). */
    data class Existing(val itemId: String, val forListenToday: Boolean = false) : ReviewRequest
    /** Gerar de novo com outra voz (R14). */
    data class Regenerate(val itemId: String) : ReviewRequest
}

/**
 * Navegação do app (uma Activity, Compose). A Biblioteca é a base; por cima dela abrem, nesta ordem
 * de camadas: Ajustes (pilha de rotas), Adicionar (T3/T4/T23), Revisar (T5 e folhas), Ouvir hoje
 * (T24) e o player cheio (T10). Voltar do sistema fecha a camada de cima.
 */
class Navigator {
    var settingsStack = mutableStateListOf<SettingsRoute>(); private set
    var addOpen by mutableStateOf(false)
    var review by mutableStateOf<ReviewRequest?>(null)
    var listenTodayOpen by mutableStateOf(false)
    var playerOpen by mutableStateOf(false)
    var showOnboarding by mutableStateOf(false)

    fun openSettings() { settingsStack.clear(); settingsStack.add(SettingsRoute.Home) }
    fun pushSettings(r: SettingsRoute) { settingsStack.add(r) }
    fun popSettings() { if (settingsStack.isNotEmpty()) settingsStack.removeAt(settingsStack.lastIndex) }

    /** Abre a Revisar (fecha o Adicionar se estiver aberto). */
    fun openReview(r: ReviewRequest) { addOpen = false; review = r }

    /** Fecha a camada de cima; devolve false se não havia nada aberto (Voltar sai do app). */
    fun back(): Boolean = when {
        showOnboarding -> { showOnboarding = false; true }
        review != null -> { review = null; true }
        playerOpen -> { playerOpen = false; true }
        listenTodayOpen -> { listenTodayOpen = false; true }
        addOpen -> { addOpen = false; true }
        settingsStack.isNotEmpty() -> { popSettings(); true }
        else -> false
    }
}
