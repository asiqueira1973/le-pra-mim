package com.dablab.lepramim.ui.onboarding

import android.provider.Settings
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Subject
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.ui.common.PrimaryPillButton
import com.dablab.lepramim.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** Uma página da apresentação (T1, épico 8.15). `icon` nulo na página 1 (onda animada). */
data class OnboardingPage(val icon: ImageVector?, val title: String, val text: String)

/** Páginas e botões da apresentação (copy O1–O6, adaptada ao Android: "iPhone" → "celular"). */
object OnboardingContent {
    const val SKIP = "Pular"
    const val NEXT = "Continuar"
    const val START = "Começar"
    const val REPLAY = "Ver apresentação"
    const val PRIVACY_LINE = "Seus textos ficam no seu celular."

    val pages = listOf(
        OnboardingPage(null, "Lê pra Mim", "Transforme artigos e documentos em áudio, para ouvir quando não dá para ler."),
        OnboardingPage(Icons.Filled.Description, "Traga qualquer texto",
            "Cole um link, escolha um PDF, Word ou arquivo de texto, ou compartilhe direto do navegador, Substack, " +
                "Medium, X e LinkedIn. Dá até para importar uma lista de links de uma vez."),
        OnboardingPage(Icons.Filled.GraphicEq, "Traga sua própria voz de IA",
            "Comece de graça com a voz do aparelho. Para vozes mais naturais, conecte sua chave da OpenAI, do Google " +
                "Gemini ou da ElevenLabs e pague direto ao provedor só o que usar. Não gostou? Gere de novo com outra voz."),
        OnboardingPage(Icons.AutoMirrored.Filled.FormatListBulleted, "Ouvir hoje",
            "Monte a lista do dia e ouça tudo em sequência, no trânsito ou no transporte público, sem mexer no celular."),
        OnboardingPage(Icons.AutoMirrored.Filled.Subject, "Ouça do seu jeito",
            "Acompanhe o texto destacado enquanto ouve, mude a velocidade, exporte o áudio e compartilhe o link do artigo."),
    )

    fun isLast(index: Int) = index >= pages.size - 1
    /** "Continuar" até a 4ª, "Começar" na 5ª (O6). */
    fun buttonTitle(index: Int) = if (isLast(index)) START else NEXT
}

/** Diz se o sistema pediu para remover animações (equivalente a "Reduzir movimento"). */
@Composable
fun reduceMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** T1 — Apresentação do primeiro uso: 5 páginas, Pular/Continuar/Começar. `onFinish` grava "vista". */
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pager = rememberPagerState { OnboardingContent.pages.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
            if (!OnboardingContent.isLast(pager.currentPage)) {
                TextButton(onClick = onFinish) { Text(OnboardingContent.SKIP, color = AppTheme.colors.secondaryText) }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { index ->
            val page = OnboardingContent.pages[index]
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (page.icon == null) WaveBars() else Icon(page.icon, null, Modifier.size(72.dp),
                    tint = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(32.dp))
                Text(page.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(page.text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = AppTheme.colors.secondaryText)
                if (index == 0) {
                    Spacer(Modifier.height(12.dp))
                    Text(OnboardingContent.PRIVACY_LINE, style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center, color = AppTheme.colors.secondaryText)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            repeat(OnboardingContent.pages.size) { i ->
                Box(Modifier.padding(4.dp).size(8.dp).background(
                    if (i == pager.currentPage) MaterialTheme.colorScheme.onBackground else AppTheme.colors.fill, CircleShape))
            }
        }
        PrimaryPillButton(
            OnboardingContent.buttonTitle(pager.currentPage),
            onClick = {
                if (OnboardingContent.isLast(pager.currentPage)) onFinish()
                else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        )
    }
}

/** Barras de onda monocromáticas que "respiram" (O1); paradas com animações desligadas. */
@Composable
fun WaveBars(modifier: Modifier = Modifier) {
    val heights = listOf(0.4f, 0.75f, 1f, 0.65f, 0.85f, 0.5f)
    val still = reduceMotion()
    val transition = rememberInfiniteTransition(label = "onda")
    Row(modifier.height(96.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        heights.forEachIndexed { i, h ->
            val scale by transition.animateFloat(
                initialValue = 0.6f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(900 + i * 120), RepeatMode.Reverse), label = "barra$i",
            )
            Box(Modifier.width(14.dp).height((96 * h * (if (still) 1f else scale)).dp)
                .background(MaterialTheme.colorScheme.onBackground, CircleShape))
        }
    }
}
