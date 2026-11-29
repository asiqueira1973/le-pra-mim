package com.dablab.lepramim.ui.review

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.data.OrigemItem
import com.dablab.lepramim.domain.Estimates
import com.dablab.lepramim.ui.common.AppTopBar
import com.dablab.lepramim.ui.common.GroupedRow
import com.dablab.lepramim.ui.common.GroupedSection
import com.dablab.lepramim.ui.theme.AppTheme
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")

/** Dados da T8 (vêm do documento em revisão ou do retrato do player). */
data class ImportDetails(
    val origem: OrigemItem,
    val urlOrigem: String?,
    val nomeArquivo: String?,
    val characters: Int,
    val idioma: String?,
    val importedAt: Long,
)

/** Nome do método de importação (T8): Link / Compartilhamento / Documento. */
fun importMethodName(origem: OrigemItem): String = when (origem) {
    OrigemItem.LINK -> "Link"
    OrigemItem.COMPARTILHAMENTO -> "Compartilhamento"
    OrigemItem.DOCUMENTO -> "Documento"
}

/** Nome do idioma em português, com iniciais maiúsculas; nulo é tratado como pt-BR (R22). */
fun languageName(code: String?): String {
    val tag = code ?: "pt-BR"
    val name = Locale.forLanguageTag(tag).getDisplayName(PT_BR)
    if (name.isBlank()) return tag
    return name.split(' ').joinToString(" ") { w ->
        if (w.startsWith("(")) "(" + w.drop(1).replaceFirstChar { it.titlecase(PT_BR) } else w.replaceFirstChar { it.titlecase(PT_BR) }
    }
}

/** T8 — Detalhes da importação: método, endereço ou arquivo, caracteres, idioma (R22) e data; abre o endereço no navegador. */
@Composable
fun ImportDetailsPage(details: ImportDetails, onBack: () -> Unit) {
    val ctx = LocalContext.current
    Scaffold(topBar = { AppTopBar("Detalhes da importação", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            GroupedSection {
                GroupedRow("Método", value = importMethodName(details.origem))
                when {
                    details.urlOrigem != null -> AddressRow("Endereço", details.urlOrigem)
                    details.nomeArquivo != null -> AddressRow("Arquivo", details.nomeArquivo)
                }
                GroupedRow("Caracteres", value = Estimates.inteiro(details.characters))
                GroupedRow("Idioma", value = languageName(details.idioma))
                GroupedRow("Importado em", divider = false, value = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, PT_BR)
                    .format(Date(details.importedAt)))
            }
            details.urlOrigem?.let { url ->
                GroupedSection {
                    GroupedRow("Abrir no navegador", divider = false, titleColor = MaterialTheme.colorScheme.onBackground, onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    })
                }
            }
        }
    }
}

/** Linha com valor longo (endereço ou arquivo): o valor quebra em até 3 linhas. */
@Composable
private fun AddressRow(title: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.secondaryText, maxLines = 3)
    }
    androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 16.dp), color = AppTheme.colors.separator)
}

/** T9 — Custo estimado (detalhe): custo, duração, preço de referência e modelo; fórmula e nota CU2 no rodapé (R9). */
@Composable
fun CostDetailPage(model: ReviewModel, onBack: () -> Unit) {
    val cost = model.cost
    val footer = when {
        cost.creditos != null -> "Créditos = caracteres × multiplicador do modelo."
        cost.referencia != null -> "Duração estimada × preço por minuto do modelo.\n\n" +
            "Estimativa com preços de referência de ${Estimates.mesAno(cost.referencia)}. " +
            "A cobrança real é feita pelo provedor na sua conta."
        else -> null
    }
    Scaffold(topBar = { AppTopBar("Custo estimado", onBack) }, containerColor = AppTheme.colors.groupedBackground) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            GroupedSection(footer = footer) {
                val rows = buildList {
                    add("Custo estimado" to model.costText)
                    add("Duração estimada" to model.durationText)
                    cost.precoPorMinuto?.let { add("Preço de referência" to "US$ ${String.format(PT_BR, "%.3f", it)}/min") }
                    model.voice.modelo?.let { add("Modelo" to it) }
                }
                rows.forEachIndexed { i, (t, v) -> GroupedRow(t, value = v, divider = i < rows.lastIndex) }
            }
        }
    }
}

/** T7 — Editar texto: editor em tela cheia com "N caracteres · N min" ao vivo no rodapé (R6). Salvar devolve o texto. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTextPage(initial: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Editar texto", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { TextButton(onClick = onCancel) { Text("Cancelar", color = MaterialTheme.colorScheme.onBackground) } },
                actions = {
                    TextButton(onClick = { onSave(draft) }) {
                        Text("Salvar", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().background(AppTheme.colors.groupedBackground).navigationBarsPadding().imePadding()) {
                Text(
                    "${Estimates.inteiro(draft.length)} caracteres · ${Estimates.duracaoTexto(draft.length)}",
                    Modifier.fillMaxWidth().padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = AppTheme.colors.secondaryText, textAlign = TextAlign.Center,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        TextField(
            value = draft, onValueChange = { draft = it },
            modifier = Modifier.padding(pad).fillMaxSize(),
            textStyle = MaterialTheme.typography.bodyLarge,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                cursorColor = MaterialTheme.colorScheme.onBackground,
            ),
        )
    }
}
