package com.dablab.lepramim.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.dablab.lepramim.app.AppServices
import com.dablab.lepramim.app.LePraMimApplication
import com.dablab.lepramim.importing.ArticleExtractor
import com.dablab.lepramim.importing.InboxProcessor
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.add.AddFlowScreen
import com.dablab.lepramim.ui.library.LibraryScreen
import com.dablab.lepramim.ui.library.ListenTodaySheet
import com.dablab.lepramim.ui.library.StorageScreen
import com.dablab.lepramim.ui.library.ArchivedScreen
import com.dablab.lepramim.ui.onboarding.OnboardingScreen
import com.dablab.lepramim.ui.player.PlayerScreen
import com.dablab.lepramim.ui.review.ReviewScreen
import com.dablab.lepramim.ui.settings.AboutScreen
import com.dablab.lepramim.ui.settings.DeviceVoicesScreen
import com.dablab.lepramim.ui.settings.PrivacyScreen
import com.dablab.lepramim.ui.settings.ProviderScreen
import com.dablab.lepramim.ui.settings.SettingsHome
import com.dablab.lepramim.ui.settings.SettingsRoute
import com.dablab.lepramim.ui.settings.UsageScreen
import com.dablab.lepramim.ui.theme.LePraMimTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Atividade única do app (Compose). Ao ficar visível: rotina de abertura (seção 3.5) e caixa de entrada (R4). */
class MainActivity : ComponentActivity() {
    private val services: AppServices get() = (application as LePraMimApplication).services
    /** Mensagem do primeiro compartilhamento que não pôde ser salvo (avisada uma vez na Biblioteca). */
    val inboxError = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AppRoot(services, inboxError) }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            runCatching { services.onAppBecameActive() }
            val result = runCatching {
                InboxProcessor(this@MainActivity, services.library, services.newBadges, ArticleExtractor(this@MainActivity)).process()
            }.getOrNull()
            result?.firstErrorMessage?.let { inboxError.value = it }
        }
    }
}

/** Raiz do app: tema, apresentação no primeiro uso, Biblioteca e camadas por cima. */
@Composable
fun AppRoot(services: AppServices, inboxError: MutableStateFlow<String?>) {
    val nav = remember { Navigator() }
    var appearance by remember { mutableStateOf(services.prefs.appearance) }
    var onboardingSeen by remember { mutableStateOf(services.prefs.onboardingSeen) }
    LePraMimTheme(appearance) {
        CompositionLocalProvider(LocalServices provides services) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                if (!onboardingSeen) {
                    OnboardingScreen(onFinish = { services.prefs.onboardingSeen = true; onboardingSeen = true })
                    return@Box
                }
                LibraryScreen(nav, inboxError)
                // Ajustes (pilha)
                nav.settingsStack.lastOrNull()?.let { route ->
                    Box(Modifier.fillMaxSize()) {
                        when (route) {
                            SettingsRoute.Home -> SettingsHome(onClose = { nav.settingsStack.clear() }, navigate = nav::pushSettings,
                                onAppearanceChange = { appearance = it })
                            SettingsRoute.DeviceVoices -> DeviceVoicesScreen(nav::popSettings)
                            is SettingsRoute.Provider -> ProviderScreen(route.p, nav::popSettings,
                                recordSpend = { p, m, c, cost -> services.generations.recordSpend(p, m, c, cost) })
                            SettingsRoute.Usage -> UsageScreen(nav::popSettings)
                            SettingsRoute.Storage -> StorageScreen(nav::popSettings)
                            SettingsRoute.Archived -> ArchivedScreen(nav, nav::popSettings)
                            SettingsRoute.Privacy -> PrivacyScreen(nav::popSettings)
                            SettingsRoute.About -> AboutScreen(nav::popSettings, onReplayOnboarding = { nav.showOnboarding = true })
                        }
                    }
                }
                if (nav.addOpen) AddFlowScreen(nav)
                if (nav.listenTodayOpen) ListenTodaySheet(nav)
                AnimatedVisibility(nav.playerOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                    PlayerScreen(nav)
                }
                // A Revisar fica por cima do player ("Gerar de novo com outra voz" volta ao player ao cancelar).
                nav.review?.let { ReviewScreen(it, nav) }
                if (nav.showOnboarding) OnboardingScreen(onFinish = { nav.showOnboarding = false })
                BackHandler(enabled = nav.playerOpen || nav.review != null || nav.addOpen || nav.listenTodayOpen ||
                    nav.settingsStack.isNotEmpty() || nav.showOnboarding) { nav.back() }
            }
        }
    }
}
