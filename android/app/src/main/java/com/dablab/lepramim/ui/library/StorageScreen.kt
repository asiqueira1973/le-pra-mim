package com.dablab.lepramim.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.dablab.lepramim.ui.common.AppTopBar
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.GroupedRow
import com.dablab.lepramim.ui.common.GroupedSection
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.theme.AppTheme
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** C4 — confirmação de "Remover todos os áudios". */
private const val REMOVE_ALL_CONFIRMATION =
    "Remover todos os áudios? Os textos continuam na biblioteca e você pode gerar o áudio de novo."

/**
 * Tamanho como o `ByteCountFormatter` (.file) do iOS em pt-BR: base 1000, "12,3 MB", "Zero KB" para 0,
 * "512 bytes" abaixo de 1 KB.
 */
fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "Zero KB"
    if (bytes < 1000) return if (bytes == 1L) "1 byte" else "$bytes bytes"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1000.0
    var i = 0
    while (value >= 1000 && i < units.lastIndex) { value /= 1000; i++ }
    val symbols = DecimalFormatSymbols(Locale.forLanguageTag("pt-BR"))
    // Como o iOS: KB sem casas; MB com até 1; GB+ com até 2.
    val pattern = when (i) { 0 -> "#,##0"; 1 -> "#,##0.#"; else -> "#,##0.##" }
    return DecimalFormat(pattern, symbols).format(value) + " " + units[i]
}

/** T18 — Armazenamento: espaço dos áudios, itens com áudio e "Remover todos os áudios" (C4). */
@Composable
fun StorageScreen(onBack: () -> Unit) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    val version by services.library.version.collectAsState()
    var bytes by remember { mutableLongStateOf(0L) }
    var itemsWithAudio by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }

    suspend fun reload() {
        bytes = withContext(Dispatchers.IO) { runCatching { services.audio.totalBytes() }.getOrDefault(0L) }
        itemsWithAudio = runCatching { services.generations.itemsWithAudioCount() }.getOrDefault(0)
    }
    LaunchedEffect(version) { reload() }

    Scaffold(topBar = { AppTopBar("Armazenamento", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad)) {
            GroupedSection {
                GroupedRow("Espaço usado pelos áudios", value = formatBytes(bytes))
                GroupedRow("Itens com áudio", value = "$itemsWithAudio", divider = false)
            }
            GroupedSection {
                GroupedRow("Remover todos os áudios", titleColor = AppTheme.colors.error, enabled = itemsWithAudio > 0,
                    divider = false, onClick = { confirm = true })
            }
        }
    }

    if (confirm) ConfirmDialog(null, REMOVE_ALL_CONFIRMATION, "Remover todos os áudios", destructive = true,
        onConfirm = { scope.launch { services.removeAllAudio(); services.library.bump(); reload() } },
        onDismiss = { confirm = false })
}
