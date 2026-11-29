package com.dablab.lepramim.ui.player

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.domain.Appearance
import com.dablab.lepramim.domain.Preferences
import com.dablab.lepramim.export.AudioExporter
import com.dablab.lepramim.generation.GenerationErrorCode
import com.dablab.lepramim.generation.GenerationInfo
import com.dablab.lepramim.player.PlayerPhase
import com.dablab.lepramim.player.PlayerState
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.ReviewRequest
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.InfoDialog
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.review.ImportDetails
import com.dablab.lepramim.ui.review.ImportDetailsPage
import com.dablab.lepramim.ui.settings.rateLabel
import com.dablab.lepramim.ui.theme.AppTheme
import com.dablab.lepramim.ui.theme.LePraMimTheme
import java.io.File
import kotlinx.coroutines.launch

/** E12 — exportação falhou (seção 15). */
private const val EXPORT_FAILED = "Não foi possível exportar o áudio. Tente de novo."

/** C3 — cancelar geração (seção 15). */
private const val CANCEL_CONFIRMATION =
    "Cancelar a geração? O que já foi gerado será descartado. O valor já cobrado pelo provedor não volta."

/** "3:07" ou "1:02:03". */
fun playerTime(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toInt()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/**
 * T10 — Player em tela cheia (épico 8.8). Fundo preto com a capa desfocada, transcrição sincronizada (R20),
 * barra de progresso, ±15 s, velocidade e os estados da geração (G1, G2, E7, E8, E9, C3). Sempre escuro.
 * Divergência do iOS: sem controle de volume nem AirPlay (o Android usa as teclas e a saída do sistema).
 */
@Composable
fun PlayerScreen(nav: Navigator) {
    LePraMimTheme(Appearance.ESCURO) { PlayerContent(nav) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerContent(nav: Navigator) {
    val services = LocalServices.current
    val ctx = LocalContext.current
    val player = services.player
    val state by player.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmCancel by remember { mutableStateOf(false) }
    var showRejectedChunk by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var exportFailed by remember { mutableStateOf(false) }
    var lastExport by remember { mutableStateOf<File?>(null) }
    // R15 no Android: o app de destino pode ler o arquivo depois que a folha fecha, então o temporário
    // não é apagado ao voltar; cada nova exportação e a abertura do app limpam cache/export/.
    val shareLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        lastExport = null
    }
    val close = { nav.playerOpen = false }

    /** "Exportar áudio" (R15): grava o .m4a com indicador e abre a folha de compartilhar. */
    fun export() {
        val itemId = state.itemId ?: return
        if (exporting) return
        exporting = true
        scope.launch {
            val file = runCatching { AudioExporter.export(ctx, services.generations, itemId) }.getOrNull()
            exporting = false
            if (file == null) { exportFailed = true; return@launch }
            val shared = runCatching {
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "audio/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                lastExport = file
                shareLauncher.launch(Intent.createChooser(send, null))
            }
            if (shared.isFailure) { AudioExporter.cleanUp(file); lastExport = null; exportFailed = true }
        }
    }

    /** Cancela a geração (C3) e fecha o player se não sobrou áudio. */
    fun cancelGeneration() {
        val id = state.generation?.id ?: return
        scope.launch {
            services.queue.cancel(id).join()
            player.refresh().join()
            if (player.snapshot?.chunks.isNullOrEmpty()) {
                player.close()
                close()
            }
        }
    }

    /** "Compartilhar link" (urlOrigem). */
    fun shareLink(url: String) {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, url) }
        runCatching { ctx.startActivity(Intent.createChooser(send, null)) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerBackground(state.cover)
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Arrastar para baixo fecha, só pelo topo (alça e título): na tela inteira roubaria o arrasto da barra.
            val density = LocalDensity.current
            var drag by remember { mutableStateOf(0f) }
            Column(
                Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (drag > with(density) { 120.dp.toPx() }) close() },
                        onVerticalDrag = { _, dy -> drag += dy },
                    )
                },
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) {
                        Icon(Icons.Filled.KeyboardArrowDown, "Fechar", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(width = 36.dp, height = 5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.4f)))
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.size(48.dp))
                }
                Header(state)
            }
            GenerationBanner(
                state,
                onPause = { g -> services.queue.pause(g.id) },
                onResume = { g -> services.queue.resume(g.id) },
                onShowChunk = { showRejectedChunk = true },
                onSkipChunk = { g, chunkId -> scope.launch { runCatching { services.queue.skipChunk(chunkId, g.id) } } },
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (state.phase == PlayerPhase.PREPARING) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(color = Color.White)
                        Text("Preparando o áudio…", color = Color.White, style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    Transcript(state, onTap = { player.seekToSentence(it) })
                }
            }
            ProgressBar(state, onSeek = { player.seek(it) })
            Controls(
                state,
                onStart = { if (state.isQueueActive) player.previous() else player.seek(0.0) },
                onBack = { player.skip(-15.0) },
                onToggle = { player.togglePlayPause() },
                onForward = { player.skip(15.0) },
                onNext = { player.next() },
            )
            BottomRow(
                state,
                onRate = { player.setRate(it) },
                inListenToday = state.itemId?.let { services.listenToday.contains(it) } == true,
                onToggleListenToday = {
                    state.itemId?.let { id ->
                        if (services.listenToday.contains(id)) services.listenToday.remove(id) else services.listenToday.add(id)
                        player.queueChanged(services.listenToday.ids)
                        services.library.bump()
                    }
                },
                onCancelGeneration = { confirmCancel = true },
                onRegenerate = {
                    state.itemId?.let { id ->
                        // A Revisar fica por baixo do player nas camadas: fecha o player antes.
                        nav.playerOpen = false
                        nav.openReview(ReviewRequest.Regenerate(id))
                    }
                },
                onExport = ::export,
                onShareLink = ::shareLink,
                onDetails = { showDetails = true },
            )
        }
        if (exporting) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
            contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
        if (showDetails) {
            LePraMimTheme(services.prefs.appearance) {
                ImportDetailsPage(
                    ImportDetails(
                        origem = state.origem ?: com.dablab.lepramim.data.OrigemItem.LINK,
                        urlOrigem = state.urlOrigem,
                        nomeArquivo = if (state.urlOrigem == null) state.source else null,
                        characters = state.totalCharacters, idioma = state.idioma,
                        importedAt = state.createdAt ?: System.currentTimeMillis(),
                    ),
                ) { showDetails = false }
            }
            BackHandler { showDetails = false }
        }
    }

    if (confirmCancel) ConfirmDialog(
        title = null, message = CANCEL_CONFIRMATION, confirm = "Cancelar geração", dismiss = "Voltar", destructive = true,
        onConfirm = ::cancelGeneration, onDismiss = { confirmCancel = false },
    )
    if (exportFailed) InfoDialog(EXPORT_FAILED) { exportFailed = false }
    if (showRejectedChunk) {
        ModalBottomSheet(onDismissRequest = { showRejectedChunk = false }) {
            Text("Trecho", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            Text(state.failedChunk?.text ?: "", Modifier.verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 24.dp))
        }
    }
}

/** Fundo do player (T10): preto com a capa desfocada por cima (desfoque só no Android 12+). */
@Composable
private fun PlayerBackground(cover: ByteArray?) {
    if (cover == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val bitmap = remember(cover) { runCatching { BitmapFactory.decodeByteArray(cover, 0, cover.size)?.asImageBitmap() }.getOrNull() }
        ?: return
    Image(bitmap, null, Modifier.fillMaxSize().blur(60.dp).alpha(0.45f), contentScale = ContentScale.Crop)
}

/** OH7 (fila), título e fonte. */
@Composable
private fun Header(state: PlayerState) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        state.queueLabel?.let {
            Text(it, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.6f))
        }
        Text(state.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        state.source?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f)) }
    }
}

/**
 * Faixa de estado da geração: progresso (G1) ou espera (G2) com "Pausar geração"; parada por erro
 * (E1/E7/E8/E11/E13: "Tentar de novo"), pela pessoa ("Retomar") ou texto recusado (E9: "Ver trecho",
 * "Pular trecho"). Laranja só no progresso e no retomar.
 */
@Composable
private fun GenerationBanner(
    state: PlayerState, onPause: (GenerationInfo) -> Unit, onResume: (GenerationInfo) -> Unit,
    onShowChunk: () -> Unit, onSkipChunk: (GenerationInfo, String) -> Unit,
) {
    val g = state.generation ?: return
    val accent = AppTheme.colors.accent
    when (g.status) {
        StatusGeracao.PENDENTE, StatusGeracao.GERANDO -> Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.15f)).padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (state.phase == PlayerPhase.WAITING) "Gerando o próximo trecho…" else state.generationProgressText.orEmpty(),
                Modifier.weight(1f), color = accent, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            )
            TextButton(onClick = { onPause(g) }) { Text("Pausar geração", color = Color.White, style = MaterialTheme.typography.bodySmall) }
        }
        StatusGeracao.PAUSADA, StatusGeracao.FALHOU -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            state.errorMessage?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val chunk = state.failedChunk
                if (state.errorCode == GenerationErrorCode.TEXTO_RECUSADO && chunk != null) {
                    BannerButton("Ver trecho", Color.White, onShowChunk)
                    BannerButton("Pular trecho", Color.White) { onSkipChunk(g, chunk.id) }
                } else {
                    BannerButton(if (state.errorCode == null) "Retomar" else "Tentar de novo", accent) { onResume(g) }
                }
            }
        }
        StatusGeracao.CONCLUIDA, StatusGeracao.CANCELADA -> Unit
    }
}

@Composable
private fun BannerButton(text: String, color: Color, onClick: () -> Unit) {
    Text(text, Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        color = color, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
}

/** Transcrição (R20): frase atual em destaque, as outras esmaecidas; rola sozinha; tocar numa frase pula para ela. */
@Composable
private fun Transcript(state: PlayerState, onTap: (Int) -> Unit) {
    val listState = rememberLazyListState()
    val current = state.currentSentence
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        val viewport = listState.layoutInfo.viewportSize.height
        val itemHeight = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }?.size ?: 0
        listState.animateScrollToItem(current, -(viewport / 2 - itemHeight / 2).coerceAtLeast(0))
    }
    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()) {
        itemsIndexed(state.sentences, key = { _, s -> s.id }) { _, sentence ->
            val isCurrent = sentence.id == current
            Text(
                sentence.text,
                Modifier.fillMaxWidth().clickable(onClickLabel = "Ouvir a partir desta frase") { onTap(sentence.id) }
                    .alpha(if (isCurrent) 1f else 0.35f),
                color = if (sentence.skipped) Color.Gray else Color.White,
                fontSize = 22.sp, lineHeight = 28.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

/** Barra de progresso com tempo decorrido e restante; o total acompanha o áudio se passar da estimativa (R6). */
@Composable
private fun ProgressBar(state: PlayerState, onSeek: (Double) -> Unit) {
    var scrubbing by remember { mutableStateOf<Double?>(null) }
    val total = maxOf(state.duration, state.position, 1.0)
    val value = scrubbing ?: minOf(state.position, total)
    Column {
        Slider(
            value = value.toFloat(), valueRange = 0f..total.toFloat(),
            onValueChange = { scrubbing = it.toDouble() },
            onValueChangeFinished = { scrubbing?.let(onSeek); scrubbing = null },
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
            modifier = Modifier.semantics { contentDescription = "Posição" },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(playerTime(value), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace)
            Spacer(Modifier.weight(1f))
            Text("-" + playerTime(total - value), color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace)
        }
    }
}

/** Ícone de pular 15 s: seta circular com "15" (o Material não tem um de 15). */
@Composable
private fun Skip15Icon(forward: Boolean) {
    Box(contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.Replay, null, tint = Color.White,
            modifier = Modifier.size(40.dp).graphicsLayer { scaleX = if (forward) -1f else 1f })
        Text("15", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp))
    }
}

/** Voltar ao início (na fila: item anterior), -15 s, tocar/pausar, +15 s e, na fila, próximo item. */
@Composable
private fun Controls(
    state: PlayerState, onStart: () -> Unit, onBack: () -> Unit, onToggle: () -> Unit, onForward: () -> Unit, onNext: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onStart) {
            Icon(Icons.Filled.SkipPrevious, if (state.isQueueActive) "Anterior" else "Voltar ao início", tint = Color.White,
                modifier = Modifier.size(32.dp))
        }
        IconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
            Box(Modifier.semantics { contentDescription = "Voltar 15 segundos" }) { Skip15Icon(forward = false) }
        }
        IconButton(onClick = onToggle, modifier = Modifier.size(72.dp)) {
            Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.isPlaying) "Pausar" else "Tocar",
                tint = Color.White, modifier = Modifier.size(60.dp))
        }
        IconButton(onClick = onForward, modifier = Modifier.size(56.dp)) {
            Box(Modifier.semantics { contentDescription = "Avançar 15 segundos" }) { Skip15Icon(forward = true) }
        }
        if (state.isQueueActive) {
            IconButton(onClick = onNext) {
                Icon(Icons.Filled.SkipNext, "Próximo", tint = Color.White, modifier = Modifier.size(32.dp))
            }
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

/** Velocidade e menu (…): Velocidade, Cancelar geração, Gerar de novo, Ouvir hoje, Exportar, Compartilhar link, Detalhes. */
@Composable
private fun BottomRow(
    state: PlayerState, onRate: (Double) -> Unit, inListenToday: Boolean, onToggleListenToday: () -> Unit,
    onCancelGeneration: () -> Unit, onRegenerate: () -> Unit, onExport: () -> Unit, onShareLink: (String) -> Unit,
    onDetails: () -> Unit,
) {
    var rateOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box {
            TextButton(onClick = { rateOpen = true }, modifier = Modifier.semantics { contentDescription = "Velocidade ${rateLabel(state.rate)}" }) {
                Text(rateLabel(state.rate), color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            DropdownMenu(rateOpen, onDismissRequest = { rateOpen = false }) {
                Preferences.RATES.forEach { r ->
                    DropdownMenuItem(text = { Text(rateLabel(r)) }, onClick = { rateOpen = false; onRate(r) })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Box {
            IconButton(onClick = { moreOpen = true }) {
                Icon(Icons.Filled.MoreHoriz, "Mais opções", tint = Color.White)
            }
            DropdownMenu(moreOpen, onDismissRequest = { moreOpen = false }) {
                DropdownMenuItem(text = { Text("Velocidade") }, onClick = { moreOpen = false; rateOpen = true })
                val status = state.generation?.status
                if (status != null && status != StatusGeracao.CONCLUIDA) {
                    DropdownMenuItem(text = { Text("Cancelar geração", color = AppTheme.colors.error) },
                        onClick = { moreOpen = false; onCancelGeneration() })
                }
                if (state.itemId != null) {
                    DropdownMenuItem(text = { Text(if (inListenToday) "Remover do Ouvir hoje" else "Adicionar ao Ouvir hoje") },
                        onClick = { moreOpen = false; onToggleListenToday() })
                }
                if (state.generation != null) {
                    DropdownMenuItem(text = { Text("Gerar de novo com outra voz") }, onClick = { moreOpen = false; onRegenerate() })
                }
                if (state.canExport) {
                    DropdownMenuItem(text = { Text("Exportar áudio") }, onClick = { moreOpen = false; onExport() })
                }
                state.urlOrigem?.let { url ->
                    DropdownMenuItem(text = { Text("Compartilhar link") }, onClick = { moreOpen = false; onShareLink(url) })
                }
                DropdownMenuItem(text = { Text("Detalhes") }, onClick = { moreOpen = false; onDetails() })
            }
        }
    }
}
