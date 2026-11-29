package com.dablab.lepramim.ui.settings

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.domain.Appearance
import com.dablab.lepramim.domain.ChunkCost
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.domain.ProviderConfig
import com.dablab.lepramim.domain.UsageStats
import com.dablab.lepramim.domain.VoiceSelection
import com.dablab.lepramim.providers.DeviceVoices
import com.dablab.lepramim.providers.KeyStore
import com.dablab.lepramim.providers.ProviderAvailability
import com.dablab.lepramim.providers.ProviderCatalog
import com.dablab.lepramim.providers.ProviderDirectory
import com.dablab.lepramim.providers.TabelaPrecos
import com.dablab.lepramim.providers.VoiceSampler
import com.dablab.lepramim.ui.common.AppTopBar
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.GroupedRow
import com.dablab.lepramim.ui.common.GroupedSection
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.common.PrimaryPillButton
import com.dablab.lepramim.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** Rótulo da velocidade ("1×", "1,25×"). */
fun rateLabel(r: Double): String = (if (r % 1.0 == 0.0) r.toInt().toString() else r.toString().replace('.', ',')) + "×"

/** Linha com menu suspenso (Picker .menu do iOS): valor em cinza, opções num DropdownMenu. */
@Composable
fun <T> MenuRow(title: String, value: String, options: List<T>, label: (T) -> String, onSelect: (T) -> Unit,
                enabled: Boolean = true, divider: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    Box {
        GroupedRow(title, value = value, enabled = enabled, divider = divider, onClick = { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(label(o)) }, onClick = { open = false; onSelect(o) }) }
        }
    }
}

/** Rotas internas de Ajustes. */
sealed interface SettingsRoute {
    data object Home : SettingsRoute
    data object DeviceVoices : SettingsRoute
    data class Provider(val p: Provedor) : SettingsRoute
    data object Usage : SettingsRoute
    data object Storage : SettingsRoute
    data object Archived : SettingsRoute
    data object Privacy : SettingsRoute
    data object About : SettingsRoute
}

/**
 * T12 — Ajustes: Voz (provedor padrão, voz do aparelho, provedores pagos), Biblioteca (Uso,
 * Armazenamento, Arquivados), Aparência, Reprodução (velocidade padrão) e Sobre.
 */
@Composable
fun SettingsHome(onClose: () -> Unit, navigate: (SettingsRoute) -> Unit, onAppearanceChange: (Appearance) -> Unit) {
    val services = LocalServices.current
    val ctx = LocalContext.current
    val prefs = services.prefs
    val keys = remember { KeyStore(ctx) }
    val catalog = remember { ProviderCatalog(ctx) }
    var appearance by remember { mutableStateOf(prefs.appearance) }
    var rate by remember { mutableStateOf(prefs.defaultRate) }
    var defaultProvider by remember { mutableStateOf(prefs.defaultVoice?.provider ?: Provedor.VOZ_APARELHO) }
    val scope = rememberCoroutineScope()
    val usable = ProviderAvailability.listed().filter { ProviderAvailability.isUsable(it, keys) }
    Scaffold(topBar = { AppTopBar("Ajustes", onClose, backLabel = "Fechar") }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            GroupedSection(header = "Voz") {
                MenuRow("Provedor padrão", defaultProvider.displayName, usable, { it.displayName }, { p ->
                    scope.launch {
                        val selection: VoiceSelection? = if (p == Provedor.VOZ_APARELHO) {
                            DeviceVoices.defaultSelection(ctx, null)
                        } else {
                            val c = prefs.config(p)
                            val data = catalog.load(p)
                            val model = c.modelID ?: data?.let { ProviderDirectory.defaultModel(p, it.models) }
                            val voice = c.voiceID?.let { id -> com.dablab.lepramim.providers.Voice(id, c.voiceName ?: id) }
                                ?: data?.let { ProviderDirectory.defaultVoice(p, it.voices) }
                            voice?.let { VoiceSelection.of(p, model, it.id, it.name) }
                        }
                        // Sem catálogo salvo, o menu volta ao padrão anterior (como no iOS).
                        if (selection != null) { prefs.defaultVoice = selection; defaultProvider = p }
                    }
                })
                GroupedRow(Provedor.VOZ_APARELHO.displayName, chevron = true, onClick = { navigate(SettingsRoute.DeviceVoices) })
                val paid = ProviderAvailability.listed().filter { it.isPaid }
                paid.forEachIndexed { i, p ->
                    GroupedRow(p.displayName, value = if (keys.has(p)) "Conectado" else "Sem chave", chevron = true,
                        divider = i < paid.lastIndex, onClick = { navigate(SettingsRoute.Provider(p)) })
                }
            }
            GroupedSection(header = "Biblioteca") {
                GroupedRow("Uso", chevron = true, onClick = { navigate(SettingsRoute.Usage) })
                GroupedRow("Armazenamento", chevron = true, onClick = { navigate(SettingsRoute.Storage) })
                GroupedRow("Arquivados", chevron = true, divider = false, onClick = { navigate(SettingsRoute.Archived) })
            }
            GroupedSection(header = "Aparência") {
                MenuRow("Aparência", appearance.title, Appearance.entries, { it.title }, {
                    appearance = it; prefs.appearance = it; onAppearanceChange(it)
                }, divider = false)
            }
            GroupedSection(header = "Reprodução") {
                MenuRow("Velocidade padrão", rateLabel(rate), Preferences.RATES, ::rateLabel, {
                    rate = it; prefs.defaultRate = it
                }, divider = false)
            }
            GroupedSection(header = "Sobre") {
                GroupedRow("Privacidade", chevron = true, onClick = { navigate(SettingsRoute.Privacy) })
                GroupedRow("Sobre o Lê pra Mim", chevron = true, divider = false, onClick = { navigate(SettingsRoute.About) })
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** T13 — Provedor pago: chave (T14), modelo, voz, amostra, Avançado (T15), créditos (ElevenLabs). */
@Composable
fun ProviderScreen(p: Provedor, onBack: () -> Unit, recordSpend: suspend (Provedor, String?, Int, ChunkCost) -> Unit) {
    val services = LocalServices.current
    val ctx = LocalContext.current
    val model = remember(p) { ProviderSettingsModel(ctx, p, services.prefs, recordSpend = recordSpend) }
    val scope = rememberCoroutineScope()
    var showKey by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    LaunchedEffect(p) { model.refresh() }
    DisposableEffect(p) { onDispose { model.release() } }
    if (showKey) { ConfigureKeyScreen(model, onDone = { showKey = false }); return }
    if (showAdvanced) { AdvancedScreen(model, onBack = { showAdvanced = false }); return }
    Scaffold(topBar = { AppTopBar(p.displayName, onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            GroupedSection(header = "Chave",
                footer = "Sua chave fica no armazenamento seguro do Android e é enviada só para a ${p.displayName}. " +
                    "O uso da API é cobrado pelo provedor.") {
                GroupedRow("Configurar chave", value = model.maskedKey ?: model.statusText, chevron = true, onClick = { showKey = true })
                GroupedRow("Obter uma chave", chevron = true, divider = model.isConnected,
                    onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ProviderDirectory.keyPageUrl(p)))) })
                if (model.isConnected) GroupedRow("Remover chave", titleColor = AppTheme.colors.error, divider = false,
                    onClick = { confirmRemove = true })
            }
            GroupedSection(header = "Voz e modelo", footer = model.errorMessage ?: model.offlineNote,
                footerColor = if (model.errorMessage != null) AppTheme.colors.error else null) {
                val on = model.isConnected && model.snapshot != null
                MenuRow("Modelo", model.models.firstOrNull { it.id == model.config.modelID }?.name ?: model.config.modelID ?: "—",
                    model.models, { it.name }, { model.selectModel(it.id) }, enabled = on)
                MenuRow("Voz", model.config.voiceName ?: "—", model.voices, { it.name }, { model.selectVoice(it) }, enabled = on)
                GroupedRow(if (model.isGeneratingSample) "Gerando amostra…" else "Gerar amostra",
                    enabled = on && !model.isGeneratingSample, onClick = { scope.launch { model.generateSample() } },
                    trailing = { if (model.isGeneratingSample) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) })
                GroupedRow("Avançado", chevron = true, enabled = model.isConnected, divider = model.creditsText != null,
                    onClick = { showAdvanced = true })
                model.creditsText?.let { GroupedRow(it, divider = false) }
            }
            if (model.isBusy) Row(Modifier.fillMaxWidth().padding(16.dp)) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
        }
    }
    if (confirmRemove) ConfirmDialog(null, "Remover a chave da ${p.displayName}? Os áudios já criados continuam no app.",
        "Remover", onConfirm = { model.removeKey() }, onDismiss = { confirmRemove = false }, destructive = true)
}

/** T14 — Configurar chave: campo seguro, Colar, Conectar (valida antes de gravar). */
@Composable
fun ConfigureKeyScreen(model: ProviderSettingsModel, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var secret by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Scaffold(topBar = { AppTopBar("Configurar chave", onDone, backLabel = "Cancelar") }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).padding(16.dp)) {
            OutlinedTextField(secret, { secret = it }, Modifier.fillMaxWidth(), label = { Text("Chave da ${model.provedor.displayName}") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false))
            TextButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.let { secret = it }
            }) { Text("Colar", color = MaterialTheme.colorScheme.onBackground) }
            model.errorMessage?.let { Text(it, color = AppTheme.colors.error, style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(16.dp))
            PrimaryPillButton(if (model.isBusy) "Conectando…" else "Conectar", enabled = secret.isNotBlank() && !model.isBusy,
                modifier = Modifier.fillMaxWidth(), onClick = { scope.launch { if (model.connect(secret)) onDone() } })
            Spacer(Modifier.height(12.dp))
            Text("Sua chave fica no armazenamento seguro do Android e é enviada só para a ${model.provedor.displayName}. " +
                "O uso da API é cobrado pelo provedor.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.secondaryText)
        }
    }
}

/** T15 — Avançado: estilo (OpenAI/Gemini) ou estabilidade e similaridade (ElevenLabs); "Restaurar padrão". */
@Composable
fun AdvancedScreen(model: ProviderSettingsModel, onBack: () -> Unit) {
    Scaffold(topBar = { AppTopBar("Avançado", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            if (model.provedor == Provedor.ELEVENLABS) {
                GroupedSection(header = "Estabilidade") {
                    Slider(model.config.stability.toFloat(), { v -> model.updateAdvanced { it.copy(stability = v.toDouble()) } },
                        Modifier.padding(horizontal = 16.dp), colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.onBackground,
                            activeTrackColor = MaterialTheme.colorScheme.onBackground))
                }
                GroupedSection(header = "Similaridade") {
                    Slider(model.config.similarity.toFloat(), { v -> model.updateAdvanced { it.copy(similarity = v.toDouble()) } },
                        Modifier.padding(horizontal = 16.dp), colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.onBackground,
                            activeTrackColor = MaterialTheme.colorScheme.onBackground))
                }
            } else {
                GroupedSection(header = "Instruções de estilo") {
                    OutlinedTextField(model.config.styleInstructions, { s -> model.updateAdvanced { it.copy(styleInstructions = s) } },
                        Modifier.fillMaxWidth().padding(8.dp), minLines = 3)
                }
            }
            GroupedSection {
                GroupedRow("Restaurar padrão", divider = false, onClick = { model.updateAdvanced(ProviderConfig::restoreAdvancedDefaults) })
            }
        }
    }
}

/** T16 — Voz do aparelho: vozes pt-BR instaladas (offline) por qualidade, com amostra; a escolhida vira padrão. */
@Composable
fun DeviceVoicesScreen(onBack: () -> Unit) {
    val services = LocalServices.current
    val ctx = LocalContext.current
    val sampler = remember { VoiceSampler(ctx) }
    DisposableEffect(Unit) { onDispose { sampler.shutdown() } }
    val speaking by sampler.speakingId.collectAsState()
    val voices by produceState<List<DeviceVoices.Info>?>(null) { value = runCatching { DeviceVoices.voices(ctx, null) }.getOrDefault(emptyList()) }
    var selectedId by remember { mutableStateOf(services.prefs.defaultVoice?.takeIf { it.provider == Provedor.VOZ_APARELHO }?.vozId) }
    LaunchedEffect(voices) {
        if (selectedId == null) selectedId = voices?.let { v -> v.maxByOrNull { -it.quality.ordinal }?.id }
    }
    Scaffold(topBar = { AppTopBar(Provedor.VOZ_APARELHO.displayName, onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            val list = voices
            if (list == null) CircularProgressIndicator(Modifier.padding(24.dp))
            else {
                DeviceVoices.grouped(list).forEach { (quality, group) ->
                    GroupedSection(header = quality.title) {
                        group.forEachIndexed { i, v ->
                            GroupedRow(v.name, divider = i < group.lastIndex, onClick = {
                                selectedId = v.id
                                services.prefs.defaultVoice = VoiceSelection.of(Provedor.VOZ_APARELHO, null, v.id, v.name)
                            }, trailing = {
                                if (selectedId == v.id) Icon(Icons.Filled.Check, "Escolhida", tint = MaterialTheme.colorScheme.onBackground)
                                IconButton(onClick = { sampler.speak(VoiceSampler.SAMPLE_TEXT, v.id) }) {
                                    Icon(if (speaking == v.id) Icons.Filled.StopCircle else Icons.Filled.PlayCircle,
                                        if (speaking == v.id) "Parar amostra" else "Ouvir amostra")
                                }
                            })
                        }
                    }
                }
                if (DeviceVoices.needsDownloadTip(list, null)) com.dablab.lepramim.ui.common.DeviceVoiceTip(DeviceVoices.DOWNLOAD_TIP)
            }
        }
    }
}

/** T17 — Uso: escuta (total, hoje, semana, dias) e gasto estimado por provedor (mês, total) + CU2. */
@Composable
fun UsageScreen(onBack: () -> Unit) {
    val services = LocalServices.current
    val usage by produceState<com.dablab.lepramim.domain.Usage?>(null) {
        value = UsageStats.compute(services.db.sessions().all(), services.db.spends().all(), System.currentTimeMillis())
    }
    Scaffold(topBar = { AppTopBar("Uso", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            val u = usage ?: return@Column
            GroupedSection(header = "Escuta") {
                GroupedRow("Tempo ouvido", value = UsageStats.duration(u.totalSeconds))
                GroupedRow("Hoje", value = UsageStats.duration(u.todaySeconds))
                GroupedRow("Esta semana", value = UsageStats.duration(u.weekSeconds))
                GroupedRow("Dias com escuta", value = u.daysWithListening.toString(), divider = false)
            }
            GroupedSection(header = "Gasto estimado",
                footer = "Estimativa com preços de referência de ${Estimates.mesAno(TabelaPrecos.consultadaEm)}. " +
                    "A cobrança real é feita pelo provedor na sua conta.") {
                u.spend.forEachIndexed { i, s -> GroupedRow(s.provedor.displayName, value = s.displayText, divider = i < u.spend.lastIndex) }
            }
        }
    }
}
