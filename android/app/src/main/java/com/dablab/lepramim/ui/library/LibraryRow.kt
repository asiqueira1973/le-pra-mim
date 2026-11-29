package com.dablab.lepramim.ui.library

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.app.AppServices
import com.dablab.lepramim.data.EstadoLeitura
import com.dablab.lepramim.data.ItemBiblioteca
import com.dablab.lepramim.data.Provedor
import com.dablab.lepramim.data.StatusGeracao
import com.dablab.lepramim.data.TipoDocumento
import com.dablab.lepramim.domain.AudioExportPolicy
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.ui.common.ThinProgress
import com.dablab.lepramim.ui.theme.AppTheme
import kotlin.math.ceil

/**
 * Uma linha da Biblioteca (T2), dos Arquivados (T19) ou do Ouvir hoje (T24), sem entidades do Room
 * (equivale ao `LibraryRow` do iOS).
 */
class LibraryRowData(
    val id: String,
    val title: String,
    /** Domínio ou nome do arquivo. */
    val source: String?,
    val urlOrigem: String?,
    val cover: ByteArray?,
    val documentType: TipoDocumento?,
    /** "N min": a duração real com a geração concluída, senão a estimada (R6). */
    val durationText: String,
    /** Progresso de escuta (0…1). */
    val listenProgress: Double,
    val state: EstadoLeitura,
    val generationStatus: StatusGeracao?,
    val readyChunks: Int,
    val totalChunks: Int,
    val provedor: Provedor?,
    val isNew: Boolean,
    /** Duração em segundos (real ou estimada), para somar a fila (OH2). */
    val durationSeconds: Double,
    val hasRealDuration: Boolean,
) {
    /** Tem áudio (ou geração em andamento): tocar abre o player (T2). */
    val hasAudio: Boolean get() = generationStatus != null

    /** Pode exportar (R15). */
    val canExport: Boolean get() = AudioExportPolicy.canExport(generationStatus, provedor)

    /** "Gerando 4 de 12" enquanto gera (T2). */
    val generatingText: String?
        get() = if (generationStatus == StatusGeracao.GERANDO || generationStatus == StatusGeracao.PENDENTE)
            "Gerando $readyChunks de $totalChunks" else null

    /** Igualdade pelo conteúdo exibido, para a lista não redesenhar à toa. */
    override fun equals(other: Any?) = other is LibraryRowData && other.id == id && other.title == title &&
        other.durationText == durationText && other.listenProgress == listenProgress &&
        other.generationStatus == generationStatus && other.readyChunks == readyChunks &&
        other.totalChunks == totalChunks && other.isNew == isNew && other.state == state
    override fun hashCode() = id.hashCode()
}

/** Leituras das linhas (seção 7.5: as telas só leem). */
object LibraryRows {
    /** Converte itens em linhas, lendo a geração atual de cada um. */
    suspend fun rows(services: AppServices, items: List<ItemBiblioteca>): List<LibraryRowData> {
        val badges = services.newBadges.all()
        return items.map { row(services, it, it.id in badges) }
    }

    /** Linhas da fila "Ouvir hoje", na ordem da fila (T24); ids sumidos ou arquivados são ignorados. */
    suspend fun listenTodayRows(services: AppServices): List<LibraryRowData> {
        val items = services.listenToday.ids.mapNotNull { services.library.item(it) }.filter { !it.arquivado }
        return rows(services, items)
    }

    private suspend fun row(services: AppServices, item: ItemBiblioteca, isNew: Boolean): LibraryRowData {
        val g = runCatching { services.generations.generationForItem(item.id) }.getOrNull()
        val real = if (g?.status == StatusGeracao.CONCLUIDA) g.duracaoTotalSegundos else null
        val duration = real ?: Estimates.segundos(item.contagemCaracteres)
        val minutes = real?.let { maxOf(1, ceil(it / 60).toInt()) } ?: Estimates.minutos(item.contagemCaracteres)
        return LibraryRowData(
            id = item.id, title = item.titulo, source = item.dominio ?: item.nomeArquivo, urlOrigem = item.urlOrigem,
            cover = item.imagemCapa, documentType = item.tipoDocumento, durationText = "$minutes min",
            listenProgress = if (duration > 0) minOf(1.0, item.posicaoSegundos / duration) else 0.0,
            state = item.estadoLeitura, generationStatus = g?.status, readyChunks = g?.trechosProntos ?: 0,
            totalChunks = g?.totalTrechos ?: 0, provedor = g?.provedor, isNew = isNew,
            durationSeconds = duration, hasRealDuration = real != null,
        )
    }
}

/** Textos da fila "Ouvir hoje" (OH1–OH9, seção 15). */
object ListenTodayCopy {
    const val TITLE = "Ouvir hoje"
    const val PLAY_ALL = "Tocar tudo"
    const val ADD = "Adicionar ao Ouvir hoje"
    const val REMOVE = "Remover do Ouvir hoje"
    const val REMOVE_SHORT = "Remover"
    const val CLEAR = "Limpar lista"
    const val CLEAR_CONFIRMATION = "Limpar a lista Ouvir hoje? Os itens continuam na Biblioteca."
    const val NO_AUDIO = "Sem áudio"

    /** OH2: "5 itens · 42 min"; com áudio que ainda falta, "cerca de 42 min". */
    fun summary(rows: List<LibraryRowData>): String {
        val count = if (rows.size == 1) "1 item" else "${rows.size} itens"
        val minutes = maxOf(1, ceil(rows.sumOf { it.durationSeconds } / 60).toInt())
        val approx = if (rows.any { !it.hasRealDuration }) "cerca de " else ""
        return "$count · $approx$minutes min"
    }
}

/** C2 — confirmação de Apagar (adaptada: "deste celular"). */
fun deleteConfirmation(title: String) = "Apagar \"$title\"? O texto e o áudio serão removidos deste celular."

/** Ícone Material do tipo de documento; link para artigo (T2). */
fun documentIcon(type: TipoDocumento?): ImageVector = when (type) {
    TipoDocumento.PDF -> Icons.Filled.PictureAsPdf
    TipoDocumento.DOCX, TipoDocumento.RTF -> Icons.Filled.Description
    TipoDocumento.TXT, TipoDocumento.MD -> Icons.AutoMirrored.Filled.Notes
    TipoDocumento.HTML -> Icons.Filled.Code
    null -> Icons.Filled.Link
}

/**
 * Linha da Biblioteca (T2): capa ou ícone do tipo, título em até 2 linhas, "fonte · N min",
 * indicador de geração (laranja; erro em vermelho), barra fina de escuta e selo "Novo" neutro.
 */
@Composable
fun LibraryRowView(row: LibraryRowData, modifier: Modifier = Modifier, extra: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RowCover(row)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (row.isNew) Text(
                    "Novo", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 3.dp).clip(CircleShape).background(AppTheme.colors.fill)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(listOfNotNull(row.source, row.durationText).joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                color = AppTheme.colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val generating = row.generatingText
            when {
                generating != null -> Text(generating, style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold, color = AppTheme.colors.accent)
                row.generationStatus == StatusGeracao.PAUSADA ->
                    Icon(Icons.Filled.PauseCircle, "Geração pausada", tint = AppTheme.colors.accent, modifier = Modifier.size(18.dp))
                row.generationStatus == StatusGeracao.FALHOU ->
                    Icon(Icons.Filled.Error, "Geração com erro", tint = AppTheme.colors.error, modifier = Modifier.size(18.dp))
            }
            if (row.listenProgress > 0) ThinProgress(row.listenProgress.toFloat(), MaterialTheme.colorScheme.onBackground,
                Modifier.padding(top = 4.dp))
            extra?.invoke()
        }
    }
}

/** Capa pequena (og:image) ou ícone do tipo num quadrado arredondado. */
@Composable
private fun RowCover(row: LibraryRowData) {
    val bitmap = remember(row.id, row.cover) {
        row.cover?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    if (bitmap != null) {
        Image(bitmap, null, Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(AppTheme.colors.fill), contentAlignment = Alignment.Center) {
            Icon(documentIcon(row.documentType), null, tint = AppTheme.colors.secondaryText)
        }
    }
}

/** Linha em esqueleto enquanto a lista carrega (T2). */
@Composable
fun LibrarySkeletonRow() {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(AppTheme.colors.fill))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)).background(AppTheme.colors.fill))
            Box(Modifier.width(140.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(AppTheme.colors.fill))
        }
    }
}
