package com.dablab.lepramim.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.dablab.lepramim.domain.Appearance

// Direção visual (spec seção 16): monocromático, um único acento laranja só para progresso de
// geração, retomar e estado ativo; vermelho só para erro. Sem gradientes nem sombras pesadas.

/** Cores extras que o Material não tem (fundo agrupado estilo Ajustes, acento, texto secundário). */
@Immutable
data class AppColors(
    val accent: Color,
    val groupedBackground: Color,
    val cell: Color,
    val secondaryText: Color,
    val separator: Color,
    val fill: Color,
    val error: Color,
    val isDark: Boolean,
)

private val LightApp = AppColors(
    accent = Color(0xFFF0913C), groupedBackground = Color(0xFFF2F2F7), cell = Color.White,
    secondaryText = Color(0xFF8A8A8E), separator = Color(0x22000000), fill = Color(0xFFE9E9EB),
    error = Color(0xFFFF3B30), isDark = false,
)
private val DarkApp = AppColors(
    accent = Color(0xFFFF9F45), groupedBackground = Color.Black, cell = Color(0xFF1C1C1E),
    secondaryText = Color(0xFF8D8D93), separator = Color(0x33FFFFFF), fill = Color(0xFF2C2C2E),
    error = Color(0xFFFF453A), isDark = true,
)

val LocalAppColors = staticCompositionLocalOf { LightApp }

/** Tema do app, seguindo a aparência escolhida em Ajustes (T12) ou o sistema. */
@Composable
fun LePraMimTheme(appearance: Appearance = Appearance.SISTEMA, content: @Composable () -> Unit) {
    val dark = when (appearance) {
        Appearance.SISTEMA -> isSystemInDarkTheme()
        Appearance.CLARO -> false
        Appearance.ESCURO -> true
    }
    val app = if (dark) DarkApp else LightApp
    val scheme = if (dark) darkColorScheme(
        primary = Color.White, onPrimary = Color.Black, background = Color.Black, onBackground = Color.White,
        surface = Color.Black, onSurface = Color.White, surfaceVariant = Color(0xFF1C1C1E),
        onSurfaceVariant = app.secondaryText, secondary = Color.White, error = app.error,
        surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF2C2C2E),
        surfaceContainerHighest = Color(0xFF2C2C2E), surfaceContainerLow = Color(0xFF1C1C1E),
        outline = Color(0xFF48484A), outlineVariant = Color(0xFF38383A),
    ) else lightColorScheme(
        primary = Color.Black, onPrimary = Color.White, background = Color.White, onBackground = Color.Black,
        surface = Color.White, onSurface = Color.Black, surfaceVariant = Color(0xFFF2F2F7),
        onSurfaceVariant = app.secondaryText, secondary = Color.Black, error = app.error,
        surfaceContainer = Color(0xFFF2F2F7), surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color(0xFFE9E9EB), surfaceContainerLow = Color(0xFFF7F7F9),
        outline = Color(0xFFC7C7CC), outlineVariant = Color(0xFFE5E5EA),
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalAppColors provides app) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

/** Atalho para as cores extras. */
object AppTheme {
    val colors: AppColors @Composable get() = LocalAppColors.current
}
