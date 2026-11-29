package com.dablab.lepramim.ui.player

import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.common.ThinProgress
import com.dablab.lepramim.ui.theme.AppTheme

/**
 * T11 — Mini player: cápsula flutuante (seção 16) com capa, título (rolando quando não cabe), progresso fino e
 * tocar/pausar. Tocar abre a T10. Some sem item carregado ou quando o item foi ouvido até o fim e parou.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MiniPlayer(nav: Navigator, modifier: Modifier = Modifier) {
    val services = LocalServices.current
    val player = services.player
    val state by player.state.collectAsState()
    if (state.itemId == null || state.isFinished) return
    val ctx = LocalContext.current
    // Animações desligadas no sistema (equivale ao "Reduzir movimento"): o título quebra em linhas.
    val reduceMotion = remember {
        runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
    val open = { nav.playerOpen = true }
    Row(
        modifier.padding(horizontal = 12.dp).fillMaxWidth()
            .clip(CircleShape)
            .background(AppTheme.colors.cell)
            .border(0.5.dp, AppTheme.colors.separator, CircleShape)
            .clickable(onClickLabel = "Abrir player", onClick = open)
            .semantics { onClick(label = "Abrir player") { open(); true } }
            .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Cover(state.cover)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (reduceMotion) {
                Text(state.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            } else {
                Text(state.title, Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2000, repeatDelayMillis = 2000),
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            ThinProgress(state.progress.toFloat(), MaterialTheme.colorScheme.onBackground, height = 3)
        }
        IconButton(onClick = { player.togglePlayPause() }) {
            Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.isPlaying) "Pausar" else "Tocar",
                tint = MaterialTheme.colorScheme.onBackground)
        }
    }
}

/** Capa pequena ou ícone de onda. */
@Composable
private fun Cover(cover: ByteArray?) {
    val bitmap = remember(cover) {
        cover?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Image(bitmap, null, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(AppTheme.colors.fill), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.GraphicEq, null, tint = MaterialTheme.colorScheme.onBackground)
        }
    }
}
