package com.dablab.lepramim.ui.add

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.importing.ArticleExtractor
import com.dablab.lepramim.importing.BatchCopy
import com.dablab.lepramim.importing.BatchImporter
import com.dablab.lepramim.importing.DocumentImporter
import com.dablab.lepramim.importing.ImportException
import com.dablab.lepramim.importing.ImportedText
import com.dablab.lepramim.importing.LinkListParser
import com.dablab.lepramim.importing.LinkListResult
import com.dablab.lepramim.importing.URLCleaner
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.ReviewRequest
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.common.PrimaryPillButton
import com.dablab.lepramim.ui.common.ThinProgress
import com.dablab.lepramim.ui.theme.AppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** E3 — texto curto. */
private const val SHORT_TEXT = "Encontramos pouco texto nesta página. Ela pode exigir login ou assinatura."

/**
 * Camada de adicionar: T3 Adicionar (colar link ou escolher documento) → T4 Lendo a página → T5 Revisar
 * (aberta pelo [Navigator]); um `.txt`/`.csv` que é lista de links abre a T23 Importar links (R24).
 */
@Composable
fun AddFlowScreen(nav: Navigator) {
    val services = LocalServices.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var link by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<String?>(null) }
    var readingJob by remember { mutableStateOf<Job?>(null) }
    var shortDocument by remember { mutableStateOf<ImportedText?>(null) }
    var batch by remember { mutableStateOf<LinkListResult?>(null) }
    var importingFile by remember { mutableStateOf(false) }

    /** Documento escolhido: lista de links (R24) abre a T23; CSV que não é lista é E6; os demais vão à T5. */
    fun importFile(uri: Uri) {
        scope.launch {
            importingFile = true
            errorMessage = null
            try {
                val candidate = DocumentImporter.readLinkListCandidate(context, uri)
                if (candidate != null) {
                    val (text, isCSV) = candidate
                    if (LinkListParser.isLinkList(text, isCSV)) {
                        batch = LinkListParser.parse(text, services.library.existingSourceURLs(), isCSV)
                        return@launch
                    }
                    if (isCSV) throw ImportException.FormatoNaoAceito
                }
                nav.openReview(ReviewRequest.New(DocumentImporter.importDocument(context, uri)))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportException) {
                errorMessage = e.userMessage
            } catch (_: Exception) {
                errorMessage = ImportException.FormatoNaoAceito.userMessage
            } finally {
                importingFile = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::importFile) }

    /** "Continuar": lê a página (E1, E2, E5; E3 com "Salvar mesmo assim"). */
    fun startReading() {
        val url = URLCleaner.parse(link) ?: return
        errorMessage = null
        reading = url
        readingJob = scope.launch {
            try {
                val document = ArticleExtractor(context).extract(url)
                if (document.isShortText) shortDocument = document
                else nav.openReview(ReviewRequest.New(document))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errorMessage = ImportException.from(e).userMessage
                reading = null
            }
        }
    }

    val list = batch
    val url = reading
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            list != null -> BatchImportView(list, onDone = { services.library.bump(); nav.addOpen = false })
            url != null -> ReadingView(url, onCancel = { readingJob?.cancel(); reading = null })
            else -> InputView(
                link = link, onLinkChange = { link = it; errorMessage = null }, errorMessage = errorMessage,
                onCancel = { nav.addOpen = false }, onContinue = ::startReading,
                onPickDocument = { runCatching { picker.launch(DocumentImporter.MIME_TYPES) } },
                onPaste = { clipboard.getText()?.text?.let { link = it; errorMessage = null } },
            )
        }
        if (importingFile) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.6f))
            .clickable(enabled = true, onClick = {}), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.onBackground)
        }
    }

    shortDocument?.let { doc ->
        AlertDialog(
            onDismissRequest = { shortDocument = null; reading = null },
            text = { Text(SHORT_TEXT) },
            confirmButton = {
                TextButton(onClick = { shortDocument = null; nav.openReview(ReviewRequest.New(doc)) }) {
                    Text("Salvar mesmo assim", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { shortDocument = null; reading = null }) {
                    Text("Cancelar", color = MaterialTheme.colorScheme.onBackground)
                }
            },
        )
    }
}

/** Barra do topo das folhas: ação à esquerda, título ao centro, ação à direita. */
@Composable
private fun SheetBar(title: String, left: String?, onLeft: () -> Unit, right: String? = null, rightEnabled: Boolean = true,
                     onRight: () -> Unit = {}) {
    Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
        if (left != null) TextButton(onClick = onLeft, Modifier.align(Alignment.CenterStart)) {
            Text(left, color = MaterialTheme.colorScheme.onBackground)
        }
        Text(title, Modifier.align(Alignment.Center), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (right != null) TextButton(onClick = onRight, enabled = rightEnabled, modifier = Modifier.align(Alignment.CenterEnd)) {
            Text(right, fontWeight = FontWeight.SemiBold,
                color = if (rightEnabled) MaterialTheme.colorScheme.onBackground else AppTheme.colors.secondaryText)
        }
    }
}

/** T3 — Adicionar: campo A1, erro em vermelho, botões A1b "Documento" e "Colar". */
@Composable
private fun InputView(
    link: String, onLinkChange: (String) -> Unit, errorMessage: String?, onCancel: () -> Unit, onContinue: () -> Unit,
    onPickDocument: () -> Unit, onPaste: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val canContinue = URLCleaner.parse(link) != null
    Column(Modifier.fillMaxSize().imePadding()) {
        SheetBar("Adicionar", "Cancelar", onCancel, "Continuar", canContinue, onContinue)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppTheme.colors.fill).padding(16.dp)) {
                if (link.isEmpty()) Text("Cole um link", style = MaterialTheme.typography.titleLarge, color = AppTheme.colors.secondaryText)
                BasicTextField(
                    link, onLinkChange, maxLines = 4, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                    cursorBrush = SolidColor(AppTheme.colors.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (canContinue) onContinue() }),
                )
            }
            if (errorMessage != null) Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.error)
            Row(Modifier.fillMaxWidth()) {
                RoundAction(Icons.Outlined.Description, "Documento", "Escolher documento", filled = false, onClick = onPickDocument)
                Spacer(Modifier.weight(1f))
                RoundAction(Icons.Filled.ContentPaste, "Colar", "Colar", filled = true, onClick = onPaste)
            }
        }
    }
}

/** Botão redondo com legenda (A1b): "Documento" em cinza, "Colar" na cor do texto. */
@Composable
private fun RoundAction(icon: ImageVector, caption: String, label: String, filled: Boolean, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = label, onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(CircleShape)
            .background(if (filled) MaterialTheme.colorScheme.onBackground else AppTheme.colors.fill),
            contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = if (filled) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground)
        }
        Spacer(Modifier.height(6.dp))
        Text(caption, style = MaterialTheme.typography.bodySmall)
    }
}

/** T4 — Lendo a página: indicador, domínio e Cancelar. */
@Composable
private fun ReadingView(url: String, onCancel: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SheetBar("", "Cancelar", onCancel)
        Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(12.dp))
            Text("Lendo a página…", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            URLCleaner.domain(url)?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.secondaryText)
            }
        }
    }
}

/** T23 — Importar links (R24): quantidade e avisos (B1–B3), "Importar" (B4), progresso (B5) e resultado (B6). */
@Composable
private fun BatchImportView(list: LinkListResult, onDone: () -> Unit) {
    val services = LocalServices.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importer = remember { BatchImporter(services.library, ArticleExtractor(context), services.newBadges) }
    val progress by importer.progress.collectAsState()
    // Sair da tela (Voltar) para o lote depois do link em andamento.
    DisposableEffect(importer) { onDispose { importer.cancel() } }

    Column(Modifier.fillMaxSize()) {
        SheetBar("Importar links", if (progress.isFinished) null else "Cancelar", onLeft = {
            if (progress.isRunning) importer.cancel() else onDone()
        })
        Column(Modifier.weight(1f).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                progress.isFinished -> Text(BatchCopy.result(progress.imported, progress.failed),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                progress.isRunning -> {
                    Text(BatchCopy.progress(progress.current, progress.total), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    ThinProgress((progress.current - 1).coerceAtLeast(0).toFloat() / progress.total.coerceAtLeast(1),
                        AppTheme.colors.accent)
                }
                else -> {
                    Text(BatchCopy.found(list.found), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (list.truncated) Text(BatchCopy.LIMIT, color = AppTheme.colors.secondaryText)
                    if (list.alreadyInLibrary > 0) Text(BatchCopy.alreadyInLibrary(list.alreadyInLibrary), color = AppTheme.colors.secondaryText)
                }
            }
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            if (progress.isFinished) {
                PrimaryPillButton("OK", onClick = onDone, modifier = Modifier.fillMaxWidth())
            } else if (!progress.isRunning) {
                PrimaryPillButton(BatchCopy.IMPORT_BUTTON, onClick = { scope.launch { importer.run(list.links) } },
                    enabled = list.links.isNotEmpty(), modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
