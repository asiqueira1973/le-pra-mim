package com.dablab.lepramim.ui.review

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.VoiceSelection
import com.dablab.lepramim.providers.DeviceVoices
import com.dablab.lepramim.providers.VoiceSampler
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.ReviewRequest
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.GroupedRow
import com.dablab.lepramim.ui.common.GroupedSection
import com.dablab.lepramim.ui.common.InfoDialog
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.common.PrimaryPillButton
import com.dablab.lepramim.ui.settings.SettingsRoute
import com.dablab.lepramim.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** Subtelas da Revisar (navegação interna da folha). */
private enum class ReviewPage { MAIN, EDIT, DETAILS, COST }

/**
 * T5 — Revisar e salvar. Mostra título, duração e fonte, a voz (T6) e o custo estimado (T9), e leva a
 * Editar texto (T7) e Detalhes da importação (T8). "Salvar" guarda só o texto; "Criar áudio" cria
 * item + geração, põe na fila e abre o player em "Preparando" (critério 8.3). Em "Gerar de novo com
 * outra voz" (R14) não há "Editar texto" nem "Salvar".
 */
@Composable
fun ReviewScreen(request: ReviewRequest, nav: Navigator) {
    val services = LocalServices.current
    val ctx = LocalContext.current
    // Vindo do Adicionar, o teclado do campo de link não deve ficar aberto sobre a Revisar.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.runtime.LaunchedEffect(request) { focus.clearFocus(force = true); keyboard?.hide() }
    val model by produceState<ReviewModel?>(null, request) {
        value = runCatching { ReviewModel.load(request, ctx, services.library, services.prefs, services.keys) }.getOrNull()
        if (value == null) nav.review = null
    }
    Box(Modifier.fillMaxSize().background(AppTheme.colors.groupedBackground)) {
        val m = model
        if (m == null) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onBackground)
        } else {
            ReviewContent(m, request, nav)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewContent(model: ReviewModel, request: ReviewRequest, nav: Navigator) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(ReviewPage.MAIN) }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showLongTextWarning by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // Do toque em "Criar áudio" até abrir o player: um segundo toque é ignorado.
    var busy by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Cria item + geração, pede a notificação (A8), põe na fila e abre o player em "Preparando". */
    fun createAudio() {
        if (busy || model.isCreatingAudio) return
        busy = true
        scope.launch {
            val created = try {
                model.createAudio(services.library, services.generations)
            } catch (e: Exception) {
                errorMessage = ReviewModel.message(e)
                null
            }
            if (created == null) { busy = false; return@launch }
            val (itemId, generationId, total) = created
            if (Build.VERSION.SDK_INT >= 33 && services.generationNotifier.shouldAskPermission(services.prefs, total)) {
                runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            services.enqueue(generationId)
            if (request is ReviewRequest.Existing && request.forListenToday) {
                services.listenToday.add(itemId)
                services.player.queueChanged(services.listenToday.ids)
            }
            services.openInPlayer(itemId)
            nav.review = null
            nav.playerOpen = true
        }
    }

    /** "Salvar": grava só o texto e fecha. */
    fun save() {
        if (busy || model.isCreatingAudio) return
        scope.launch {
            try {
                model.save(services.library)
                nav.review = null
            } catch (e: Exception) {
                errorMessage = ReviewModel.message(e)
            }
        }
    }

    when (page) {
        ReviewPage.MAIN -> Scaffold(
            topBar = {
                CenterAlignedTopAppBar(
                    title = { Text("Revisar", fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        TextButton(onClick = { nav.review = null }) { Text("Cancelar", color = MaterialTheme.colorScheme.onBackground) }
                    },
                    actions = {
                        if (model.canEditText) TextButton(onClick = ::save, enabled = model.canSave && !model.isCreatingAudio) {
                            Text("Salvar", fontWeight = FontWeight.SemiBold,
                                color = if (model.canSave) MaterialTheme.colorScheme.onBackground else AppTheme.colors.secondaryText)
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = AppTheme.colors.groupedBackground),
                )
            },
            bottomBar = {
                Box(Modifier.fillMaxWidth().background(AppTheme.colors.groupedBackground).navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)) {
                    PrimaryPillButton(
                        "Criar áudio", onClick = { if (model.needsLongTextWarning) showLongTextWarning = true else createAudio() },
                        modifier = Modifier.fillMaxWidth(), enabled = model.canSave && !model.isCreatingAudio && !busy,
                    )
                }
            },
            containerColor = AppTheme.colors.groupedBackground,
        ) { pad ->
            Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
                GroupedSection {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(model.document.titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(model.subtitle, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.secondaryText)
                    }
                }
                GroupedSection {
                    GroupedRow("Voz", value = model.voice.displayText, chevron = true, onClick = { showVoicePicker = true })
                    GroupedRow("Custo estimado", value = model.costText, chevron = true, divider = false,
                        onClick = { page = ReviewPage.COST })
                }
                GroupedSection {
                    if (model.canEditText) GroupedRow("Editar texto", chevron = true, onClick = { page = ReviewPage.EDIT })
                    GroupedRow("Detalhes da importação", chevron = true, divider = false, onClick = { page = ReviewPage.DETAILS })
                }
            }
        }
        ReviewPage.EDIT -> EditTextPage(model.text, onSave = { model.updateText(it); page = ReviewPage.MAIN },
            onCancel = { page = ReviewPage.MAIN })
        ReviewPage.DETAILS -> {
            val d = model.document
            ImportDetailsPage(ImportDetails(d.origem, d.urlOrigem, d.nomeArquivo, model.characterCount, d.idioma, model.importedAt)) {
                page = ReviewPage.MAIN
            }
        }
        ReviewPage.COST -> CostDetailPage(model) { page = ReviewPage.MAIN }
    }
    // Composto só com a subtela aberta: registrado depois do da raiz, tem prioridade no Voltar.
    if (page != ReviewPage.MAIN) BackHandler { page = ReviewPage.MAIN }

    if (showVoicePicker) VoicePickerSheet(model, onDismiss = { showVoicePicker = false }, onConfigureKey = { p ->
        showVoicePicker = false
        nav.review = null
        nav.openSettings()
        nav.pushSettings(SettingsRoute.Provider(p))
    })
    if (showLongTextWarning) ConfirmDialog(
        title = null, message = model.longTextWarningMessage, confirm = "Criar áudio",
        onConfirm = { createAudio() }, onDismiss = { showLongTextWarning = false },
    )
    errorMessage?.let { InfoDialog(it) { errorMessage = null } }
}

/**
 * T6 — Escolher voz (folha). Uma seção por provedor na ordem de `ProviderAvailability.listed()`: voz do
 * aparelho por qualidade, com amostra (S1) e dica D1; provedores pagos com chave mostram as vozes do
 * catálogo salvo (R16) com o modelo dos Ajustes; sem chave, seção desabilitada com "Configurar chave"
 * (critério 8.3). Escolher só muda a T5.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoicePickerSheet(model: ReviewModel, onDismiss: () -> Unit, onConfigureKey: (Provedor) -> Unit) {
    val ctx = LocalContext.current
    val sampler = remember { VoiceSampler(ctx) }
    DisposableEffect(Unit) { onDispose { sampler.shutdown() } }
    val speaking by sampler.speakingId.collectAsState()
    val language = model.document.idioma
    val deviceVoices by produceState<List<DeviceVoices.Info>?>(null) {
        value = runCatching { DeviceVoices.voices(ctx, language) }.getOrDefault(emptyList())
    }
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = AppTheme.colors.groupedBackground,
        contentColor = MaterialTheme.colorScheme.onBackground) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp))
            Text("Voz", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(onClick = onDismiss, modifier = Modifier.size(width = 64.dp, height = 48.dp)) {
                Text("OK", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            model.providers.forEach { (p, usable) ->
                if (p == Provedor.VOZ_APARELHO) {
                    val voices = deviceVoices
                    if (voices == null) {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.onBackground)
                        }
                    } else {
                        val selected = if (model.voice.provider == Provedor.VOZ_APARELHO) model.voice.vozId else null
                        DeviceVoices.grouped(voices).forEach { (quality, group) ->
                            GroupedSection(header = "${p.displayName} · ${quality.title}") {
                                group.forEachIndexed { i, v ->
                                    GroupedRow(v.name, divider = i < group.lastIndex, onClick = {
                                        model.selectVoice(VoiceSelection.of(Provedor.VOZ_APARELHO, null, v.id, v.name))
                                    }, trailing = {
                                        if (selected == v.id) Icon(Icons.Filled.Check, "Selecionada", tint = MaterialTheme.colorScheme.onBackground)
                                        IconButton(onClick = { sampler.speak(VoiceSampler.SAMPLE_TEXT, v.id) }) {
                                            Icon(if (speaking == v.id) Icons.Filled.StopCircle else Icons.Filled.PlayCircle,
                                                if (speaking == v.id) "Parar amostra" else "Ouvir amostra")
                                        }
                                    })
                                }
                            }
                        }
                        if (DeviceVoices.needsDownloadTip(voices, language)) com.dablab.lepramim.ui.common.DeviceVoiceTip(DeviceVoices.DOWNLOAD_TIP)
                    }
                } else {
                    GroupedSection(header = p.displayName) {
                        if (usable) {
                            val (modelId, voices) = remember(p) { model.paidVoices(p) }
                            voices.forEachIndexed { i, v ->
                                val isSelected = model.voice.provider == p && model.voice.vozId == v.id
                                GroupedRow(v.name, divider = i < voices.lastIndex, onClick = {
                                    model.selectVoice(VoiceSelection.of(p, modelId, v.id, v.name))
                                }, trailing = {
                                    if (isSelected) Icon(Icons.Filled.Check, "Selecionada", tint = MaterialTheme.colorScheme.onBackground)
                                })
                            }
                        } else {
                            GroupedRow("Configurar chave", divider = false, titleColor = AppTheme.colors.secondaryText,
                                chevron = true, onClick = { onConfigureKey(p) })
                        }
                    }
                }
            }
        }
    }
}

