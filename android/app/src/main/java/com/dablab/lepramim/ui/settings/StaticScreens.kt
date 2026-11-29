package com.dablab.lepramim.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.BuildConfig
import com.dablab.lepramim.ui.common.AppTopBar
import com.dablab.lepramim.ui.common.GroupedRow
import com.dablab.lepramim.ui.common.GroupedSection
import com.dablab.lepramim.ui.onboarding.OnboardingContent
import com.dablab.lepramim.ui.theme.AppTheme

/** Textos estáticos de Privacidade (P-1) e Sobre (SO1), adaptados ao Android. */
object AboutCopy {
    const val PRIVACY = "O Lê pra Mim não tem servidor e não coleta dados. Seus textos e áudios ficam neste celular. " +
        "Quando você cria um áudio com OpenAI, Gemini ou ElevenLabs, o texto é enviado direto do seu celular para esse " +
        "provedor, usando a sua chave, e segue a política de privacidade dele. A voz do aparelho funciona sem enviar nada. " +
        "Suas chaves ficam no armazenamento seguro do Android e não entram em backups."
    const val WHAT_IT_DOES = "O Lê pra Mim transforma artigos e documentos em áudio, para você ouvir quando não dá para ler: " +
        "no trânsito, no transporte público, na academia, cozinhando."
    const val BYO_TITLE = "Traga sua própria voz de IA"
    const val BYO = "Em vez de uma assinatura, você usa a voz do aparelho de graça ou conecta a sua própria chave da OpenAI, " +
        "do Google Gemini ou da ElevenLabs. Você escolhe a voz, paga direto ao provedor só o que usar, e o app não fica no meio."
    const val PRIVACY_SHORT = "Seus textos ficam no seu celular. A chave fica no armazenamento seguro do Android e só é enviada " +
        "ao provedor que você escolheu. Sem conta, sem servidor nosso, sem rastreamento."
    const val REPO = "https://github.com/asiqueira1973/le-pra-mim"
}

/** T20 — Privacidade (texto P-1, estático). */
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Scaffold(topBar = { AppTopBar("Privacidade", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            GroupedSection { Text(AboutCopy.PRIVACY, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

/** T21 — Sobre: SO1, versão, código no GitHub, créditos de terceiros e "Ver apresentação". */
@Composable
fun AboutScreen(onBack: () -> Unit, onReplayOnboarding: () -> Unit) {
    val ctx = LocalContext.current
    fun open(url: String) = ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    Scaffold(topBar = { AppTopBar("Sobre o Lê pra Mim", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            GroupedSection {
                Column(Modifier.padding(16.dp)) {
                    Text(AboutCopy.WHAT_IT_DOES, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    Text(AboutCopy.BYO_TITLE, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(AboutCopy.BYO, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(12.dp))
                    Text(AboutCopy.PRIVACY_SHORT, style = MaterialTheme.typography.bodyLarge)
                }
            }
            GroupedSection {
                GroupedRow("Versão", value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                GroupedRow("Código no GitHub", chevron = true, onClick = { open(AboutCopy.REPO) })
                GroupedRow(OnboardingContent.REPLAY, chevron = true, onClick = onReplayOnboarding, divider = false)
            }
            GroupedSection(header = "Código aberto") {
                GroupedRow("Readability.js 0.6.0 · Apache-2.0", chevron = true,
                    onClick = { open("https://github.com/mozilla/readability") })
                GroupedRow("PdfBox-Android · Apache-2.0", chevron = true,
                    onClick = { open("https://github.com/TomRoush/PdfBox-Android") })
                GroupedRow("AndroidX Media3 · Apache-2.0", chevron = true, divider = false,
                    onClick = { open("https://github.com/androidx/media") })
            }
        }
    }
}

/** Fundo cheio para telas agrupadas. */
@Composable
fun GroupedBackground(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(AppTheme.colors.groupedBackground)) { content() }
}
