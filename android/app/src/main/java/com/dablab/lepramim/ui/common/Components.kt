package com.dablab.lepramim.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.ui.theme.AppTheme

/** Botão principal em pílula na cor do texto (PrimaryActionStyle do iOS). */
@Composable
fun PrimaryPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                      leading: (@Composable () -> Unit)? = null) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.defaultMinSize(minHeight = 50.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
            disabledContainerColor = AppTheme.colors.fill, disabledContentColor = AppTheme.colors.secondaryText,
        ),
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Barra superior simples com voltar e título (NavigationStack). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {},
              backLabel: String = "Voltar", grouped: Boolean = true) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel)
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (grouped) AppTheme.colors.groupedBackground else MaterialTheme.colorScheme.background,
        ),
    )
}

/** Seção agrupada estilo `.insetGrouped`: cabeçalho, cartão arredondado com linhas, rodapé. */
@Composable
fun GroupedSection(header: String? = null, footer: String? = null, footerColor: Color? = null,
                   content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (header != null) Text(
            header, style = MaterialTheme.typography.labelLarge, color = AppTheme.colors.secondaryText,
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
        )
        // Conteúdo na cor do texto (o Scaffold com fundo agrupado não define a cor do conteúdo).
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppTheme.colors.cell),
                content = content,
            )
        }
        if (footer != null) Text(
            footer, style = MaterialTheme.typography.bodySmall, color = footerColor ?: AppTheme.colors.secondaryText,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
        )
    }
}

/** Linha de lista agrupada: título, valor à direita, chevron opcional, ação ao tocar. */
@Composable
fun GroupedRow(title: String, value: String? = null, chevron: Boolean = false, enabled: Boolean = true,
               titleColor: Color? = null, onClick: (() -> Unit)? = null, divider: Boolean = true,
               trailing: (@Composable () -> Unit)? = null) {
    Column {
        Row(
            Modifier.fillMaxWidth()
                .then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
                .defaultMinSize(minHeight = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                title, if (value != null) Modifier else Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                color = when {
                    !enabled -> AppTheme.colors.secondaryText
                    titleColor != null -> titleColor
                    else -> MaterialTheme.colorScheme.onBackground
                },
            )
            if (value != null) Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                color = AppTheme.colors.secondaryText, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
            trailing?.invoke()
            if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = AppTheme.colors.secondaryText,
                modifier = Modifier.size(20.dp))
        }
        if (divider) HorizontalDivider(Modifier.padding(start = 16.dp), color = AppTheme.colors.separator)
    }
}

/** Alerta de confirmação (C1–C4, OH6, E3, A-CUSTO). */
@Composable
fun ConfirmDialog(title: String?, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit,
                  dismiss: String = "Cancelar", destructive: Boolean = false) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirm, color = if (destructive) AppTheme.colors.error else MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss, color = MaterialTheme.colorScheme.onBackground) } },
    )
}

/** Alerta só informativo (E12, falhas do Compartilhar). */
@Composable
fun InfoDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK", color = MaterialTheme.colorScheme.onBackground) } },
    )
}

/** Barra fina de progresso (escuta ou geração). */
@Composable
fun ThinProgress(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Int = 4) {
    Box(modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(AppTheme.colors.fill)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height.dp).clip(CircleShape).background(color))
    }
}

/**
 * Dica D1 no Android: texto + "Instalar vozes", que abre a tela de dados de voz do motor de TTS
 * (o Android pode não ter a voz em português baixada; no iOS ela sempre existe).
 */
@Composable
fun DeviceVoiceTip(tip: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    GroupedSection(footer = tip) {
        GroupedRow("Instalar vozes", chevron = true, divider = false, onClick = {
            runCatching {
                ctx.startActivity(android.content.Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure {
                runCatching { ctx.startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS")
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        })
    }
}
