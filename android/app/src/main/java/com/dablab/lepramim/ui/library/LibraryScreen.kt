package com.dablab.lepramim.ui.library

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.dablab.lepramim.data.LibraryFilter
import com.dablab.lepramim.export.AudioExporter
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.ReviewRequest
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.InfoDialog
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.player.MiniPlayer
import com.dablab.lepramim.ui.theme.AppTheme
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** E12 — exportação falhou. */
private const val EXPORT_FAILED = "Não foi possível exportar o áudio. Tente de novo."

/**
 * T2 — Biblioteca: título grande, Ajustes e + no topo, filtro segmentado, cartão "Ouvir hoje" (R25),
 * lista com esqueleto enquanto carrega, estado vazio V1, mini player (T11) e busca no rodapé.
 * Recarrega a cada mudança de `library.version`. Avisa uma vez a falha do Compartilhar (R4).
 */
@Composable
fun LibraryScreen(nav: Navigator, inboxError: MutableStateFlow<String?>) {
    val services = LocalServices.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val version by services.library.version.collectAsState()
    val playerState by services.player.state.collectAsState()
    val inboxMessage by inboxError.collectAsState()

    var filter by remember { mutableStateOf(LibraryFilter.TODOS) }
    var search by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<LibraryRowData>>(emptyList()) }
    var listenRows by remember { mutableStateOf<List<LibraryRowData>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LibraryRowData?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportFailed by remember { mutableStateOf(false) }
    var lastExport by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(filter, search, version) {
        rows = runCatching { LibraryRows.rows(services, services.library.items(filter, search)) }.getOrDefault(emptyList())
        listenRows = runCatching { LibraryRows.listenTodayRows(services) }.getOrDefault(emptyList())
        loaded = true
    }

    // R15 no Android: o app de destino pode ler o arquivo depois que a folha fecha, então o temporário
    // não é apagado ao voltar; cada nova exportação e a abertura do app limpam cache/export/.
    val shareLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        lastExport = null
    }

    fun open(row: LibraryRowData) {
        if (row.hasAudio) {
            services.openInPlayer(row.id)
            nav.playerOpen = true
        } else {
            services.newBadges.clear(row.id)
            services.library.bump()
            nav.openReview(ReviewRequest.Existing(row.id))
        }
    }

    fun export(row: LibraryRowData) {
        scope.launch {
            exporting = true
            val file = runCatching { AudioExporter.export(context, services.generations, row.id) }.getOrNull()
            exporting = false
            if (file == null) { exportFailed = true; return@launch }
            lastExport = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "audio/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { shareLauncher.launch(Intent.createChooser(send, null)) }.onFailure { exportFailed = true }
        }
    }

    fun shareLink(url: String) {
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, url) }
        runCatching { context.startActivity(Intent.createChooser(send, null)) }
    }

    val showMini = playerState.itemId != null && !playerState.isFinished
    val focus = LocalFocusManager.current

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        // Topo: Ajustes e + em botões redondos, título grande e filtro.
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Filled.Settings, "Ajustes") { nav.openSettings() }
            Spacer(Modifier.weight(1f))
            RoundIconButton(Icons.Filled.Add, "Adicionar") { nav.addOpen = true }
        }
        Text("Biblioteca", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        FilterBar(filter, { filter = it }, Modifier.padding(horizontal = 16.dp, vertical = 10.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize()) {
                if (listenRows.isNotEmpty() && filter == LibraryFilter.TODOS && search.isEmpty()) {
                    item(key = "ouvir-hoje") {
                        ListenTodayCard(listenRows, onOpen = { nav.listenTodayOpen = true }, onPlayAll = {
                            scope.launch { if (playListenToday(services)) nav.playerOpen = true }
                        })
                        HorizontalDivider(Modifier.padding(start = 16.dp), color = AppTheme.colors.separator)
                    }
                }
                if (!loaded) {
                    items(5) { LibrarySkeletonRow() }
                } else {
                    items(rows, key = { it.id }) { row ->
                        LibraryListRow(
                            row = row,
                            inListenToday = services.listenToday.contains(row.id),
                            onOpen = { open(row) },
                            onArchive = { scope.launch { services.setArchived(row.id, true) } },
                            onToggleListenToday = {
                                if (services.listenToday.contains(row.id)) removeFromListenToday(services, row.id)
                                else scope.launch { addToListenToday(services, row.id, nav) }
                            },
                            onRegenerate = { nav.openReview(ReviewRequest.Regenerate(row.id)) },
                            onRemoveAudio = { scope.launch { services.removeAudio(row.id) } },
                            onShareLink = row.urlOrigem?.let { url -> { shareLink(url) } },
                            onExport = { export(row) },
                            onDelete = { pendingDelete = row },
                        )
                    }
                }
            }
            if (loaded && rows.isEmpty() && search.isEmpty() && filter == LibraryFilter.TODOS) EmptyLibrary()
        }

        // Rodapé: mini player (T11) e busca.
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(bottom = 8.dp)) {
            if (showMini) MiniPlayer(nav, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
            SearchField(search, { search = it }, onDone = { focus.clearFocus() },
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
        }
    }

    pendingDelete?.let { row ->
        ConfirmDialog(null, deleteConfirmation(row.title), "Apagar", destructive = true,
            onConfirm = { scope.launch { services.deleteItem(row.id) } }, onDismiss = { pendingDelete = null })
    }
    if (exporting) AlertDialog(
        onDismissRequest = {}, confirmButton = {},
        text = { Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), color = AppTheme.colors.accent, strokeWidth = 2.dp)
            Spacer(Modifier.width(16.dp))
            Text("Exportar áudio")
        } },
    )
    if (exportFailed) InfoDialog(EXPORT_FAILED) { exportFailed = false }
    inboxMessage?.let { msg -> InfoDialog(msg) { inboxError.value = null } }
}

/** Uma linha com deslizar = Arquivar e toque longo = menu de contexto (T2). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun LibraryListRow(
    row: LibraryRowData, inListenToday: Boolean, onOpen: () -> Unit, onArchive: () -> Unit,
    onToggleListenToday: () -> Unit, onRegenerate: () -> Unit, onRemoveAudio: () -> Unit,
    onShareLink: (() -> Unit)?, onExport: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
        if (value == SwipeToDismissBoxValue.EndToStart) { onArchive(); true } else false
    })
    Column {
        SwipeToDismissBox(
            state = state, enableDismissFromStartToEnd = false,
            backgroundContent = { SwipeBackground("Arquivar", AppTheme.colors.secondaryText) },
        ) {
            Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                LibraryRowView(row, Modifier.combinedClickable(onClick = onOpen, onLongClick = { menu = true }))
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    MenuItem(if (inListenToday) ListenTodayCopy.REMOVE else ListenTodayCopy.ADD,
                        if (inListenToday) Icons.Filled.PlaylistRemove else Icons.AutoMirrored.Filled.PlaylistAdd) { menu = false; onToggleListenToday() }
                    MenuItem("Arquivar", Icons.Filled.Archive) { menu = false; onArchive() }
                    if (row.hasAudio) {
                        MenuItem("Gerar de novo com outra voz", Icons.Filled.GraphicEq) { menu = false; onRegenerate() }
                        MenuItem("Remover áudio", Icons.AutoMirrored.Filled.VolumeOff) { menu = false; onRemoveAudio() }
                    }
                    if (onShareLink != null) MenuItem("Compartilhar link", Icons.Filled.Share) { menu = false; onShareLink() }
                    if (row.canExport) MenuItem("Exportar áudio", Icons.Filled.Download) { menu = false; onExport() }
                    MenuItem("Apagar", Icons.Filled.Delete, AppTheme.colors.error) { menu = false; onDelete() }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 84.dp), color = AppTheme.colors.separator)
    }
}

/** Fundo cinza com o rótulo da ação ao deslizar (Arquivar, Desarquivar, Remover). */
@Composable
fun SwipeBackground(label: String, color: Color) {
    Box(Modifier.fillMaxSize().background(color).padding(horizontal = 20.dp), contentAlignment = Alignment.CenterEnd) {
        Text(label, color = Color.White, fontWeight = FontWeight.SemiBold)
    }
}

/** Item de menu de contexto com ícone. */
@Composable
fun MenuItem(text: String, icon: ImageVector, color: Color? = null, onClick: () -> Unit) {
    val c = color ?: MaterialTheme.colorScheme.onBackground
    DropdownMenuItem(text = { Text(text, color = c) }, leadingIcon = { Icon(icon, null, tint = c) }, onClick = onClick)
}

/** Botão redondo do topo (Ajustes, +), como no iOS. */
@Composable
private fun RoundIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).clip(CircleShape)
        .background(MaterialTheme.colorScheme.background).border(1.dp, AppTheme.colors.separator, CircleShape)) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onBackground)
    }
}

/** Filtro segmentado (Todos / Não ouvidos / Ouvindo / Concluídos). */
@Composable
private fun FilterBar(selected: LibraryFilter, onSelect: (LibraryFilter) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(CircleShape).background(AppTheme.colors.fill).padding(3.dp)) {
        LibraryFilter.entries.forEach { f ->
            val on = f == selected
            Box(
                Modifier.weight(1f).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.background else Color.Transparent)
                    .clickable { onSelect(f) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(f.title, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

/** Cartão "Ouvir hoje" (OH1–OH3): tocar no cartão abre a T24; "Tocar tudo" toca a fila. */
@Composable
private fun ListenTodayCard(rows: List<LibraryRowData>, onOpen: () -> Unit, onPlayAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(AppTheme.colors.fill), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.FormatListBulleted, null)
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text(ListenTodayCopy.TITLE, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(ListenTodayCopy.summary(rows), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.secondaryText)
            }
        }
        Button(onClick = onPlayAll, shape = CircleShape, colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background)) {
            Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(ListenTodayCopy.PLAY_ALL, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** V1 — Biblioteca vazia. */
@Composable
private fun EmptyLibrary() {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Icon(Icons.Filled.Headphones, null, Modifier.size(48.dp), tint = AppTheme.colors.secondaryText)
        Spacer(Modifier.height(12.dp))
        Text("Nada para ouvir ainda", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Toque em + para colar um link ou escolher um documento. Você também pode compartilhar uma página do navegador com o Lê pra Mim.",
            style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.secondaryText, textAlign = TextAlign.Center,
        )
    }
}

/** Campo "Buscar" em cápsula no rodapé (título, domínio, nome do arquivo). */
@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(CircleShape).background(AppTheme.colors.fill).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = AppTheme.colors.secondaryText)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Buscar", style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.secondaryText)
            BasicTextField(
                value, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                cursorBrush = SolidColor(AppTheme.colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onDone() }),
            )
        }
        if (value.isNotEmpty()) Icon(Icons.Filled.Cancel, "Limpar busca", tint = AppTheme.colors.secondaryText,
            modifier = Modifier.size(20.dp).clickable { onChange("") })
    }
}
