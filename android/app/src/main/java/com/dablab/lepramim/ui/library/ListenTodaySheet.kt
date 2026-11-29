package com.dablab.lepramim.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.common.PrimaryPillButton
import com.dablab.lepramim.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * T24 — Ouvir hoje (R25): a fila na ordem, com o estado de cada item (geração, OH8 "Sem áudio",
 * progresso de escuta), tocar no item toca a fila a partir dele, segurar a alça e arrastar reordena,
 * deslizar remove (OH9), "Tocar tudo" (OH3), "Limpar lista" (OH5) com OH6, e "OK" fecha.
 * Camada de tela cheia por cima da Biblioteca.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListenTodaySheet(nav: Navigator) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    val version by services.library.version.collectAsState()
    val rows = remember { mutableStateListOf<LibraryRowData>() }
    var confirmClear by remember { mutableStateOf(false) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()

    LaunchedEffect(version) {
        val fresh = runCatching { LibraryRows.listenTodayRows(services) }.getOrDefault(emptyList())
        if (draggingId == null) { rows.clear(); rows.addAll(fresh) }
    }

    fun play(startAt: String?) {
        scope.launch {
            if (playListenToday(services, startAt)) { nav.listenTodayOpen = false; nav.playerOpen = true }
        }
    }

    /** Troca o item arrastado com o vizinho quando passa da metade dele. */
    fun onDrag(dy: Float) {
        val id = draggingId ?: return
        dragOffset += dy
        val index = rows.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return
        val infos = listState.layoutInfo.visibleItemsInfo
        if (dragOffset > 0 && index < rows.lastIndex) {
            val next = infos.firstOrNull { it.key == rows[index + 1].id } ?: return
            if (dragOffset > next.size / 2f) {
                rows.add(index + 1, rows.removeAt(index)); dragOffset -= next.size
            }
        } else if (dragOffset < 0 && index > 0) {
            val prev = infos.firstOrNull { it.key == rows[index - 1].id } ?: return
            if (-dragOffset > prev.size / 2f) {
                rows.add(index - 1, rows.removeAt(index)); dragOffset += prev.size
            }
        }
    }

    fun endDrag() {
        if (draggingId == null) return
        draggingId = null; dragOffset = 0f
        reorderListenToday(services, rows.map { it.id })
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            TextButton(onClick = { nav.listenTodayOpen = false }, Modifier.align(Alignment.CenterStart)) {
                Text("OK", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
            }
            Text(ListenTodayCopy.TITLE, Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = listState) {
            items(rows, key = { it.id }) { row ->
                val dragging = row.id == draggingId
                val swipe = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
                    if (v == SwipeToDismissBoxValue.EndToStart) {
                        rows.removeAll { it.id == row.id }
                        removeFromListenToday(services, row.id); true
                    } else false
                })
                Column(
                    Modifier.zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                        .then(if (dragging) Modifier.shadow(6.dp) else Modifier),
                ) {
                    SwipeToDismissBox(
                        state = swipe, enableDismissFromStartToEnd = false, gesturesEnabled = draggingId == null,
                        backgroundContent = { SwipeBackground(ListenTodayCopy.REMOVE_SHORT, AppTheme.colors.error) },
                    ) {
                        Row(Modifier.background(MaterialTheme.colorScheme.background), verticalAlignment = Alignment.CenterVertically) {
                            LibraryRowView(
                                row,
                                Modifier.weight(1f).alpha(if (row.hasAudio) 1f else 0.6f)
                                    // Item sem áudio não toca: tocar nele não pode abrir outro item.
                                    .clickable(enabled = row.hasAudio) { play(row.id) },
                                extra = if (!row.hasAudio) {
                                    { Text(ListenTodayCopy.NO_AUDIO, style = MaterialTheme.typography.labelMedium,
                                        color = AppTheme.colors.secondaryText) }
                                } else null,
                            )
                            Icon(
                                Icons.Filled.DragHandle, "Reordenar", tint = AppTheme.colors.secondaryText,
                                modifier = Modifier.padding(end = 12.dp).size(40.dp).padding(8.dp)
                                    .pointerInput(row.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { draggingId = row.id; dragOffset = 0f },
                                            onDragEnd = { endDrag() },
                                            onDragCancel = { endDrag() },
                                            onDrag = { change, amount -> change.consume(); onDrag(amount.y) },
                                        )
                                    },
                            )
                        }
                    }
                    HorizontalDivider(Modifier.padding(start = 84.dp), color = AppTheme.colors.separator)
                }
            }
        }
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { confirmClear = true }, enabled = rows.isNotEmpty()) {
                Text(ListenTodayCopy.CLEAR, color = if (rows.isNotEmpty()) AppTheme.colors.error else AppTheme.colors.secondaryText)
            }
            Spacer(Modifier.weight(1f))
            PrimaryPillButton(ListenTodayCopy.PLAY_ALL, onClick = { play(null) }, enabled = rows.isNotEmpty(),
                leading = { Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)) })
        }
    }

    if (confirmClear) ConfirmDialog(
        title = null, message = ListenTodayCopy.CLEAR_CONFIRMATION, confirm = "Limpar", destructive = true,
        onConfirm = { clearListenToday(services); nav.listenTodayOpen = false },
        onDismiss = { confirmClear = false },
    )
}
