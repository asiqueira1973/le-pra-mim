package com.dablab.lepramim.ui.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dablab.lepramim.ui.Navigator
import com.dablab.lepramim.ui.common.AppTopBar
import com.dablab.lepramim.ui.common.ConfirmDialog
import com.dablab.lepramim.ui.common.LocalServices
import com.dablab.lepramim.ui.theme.AppTheme
import kotlinx.coroutines.launch

/** T19 — Arquivados: deslizar = Desarquivar; toque longo = menu com Apagar (C2); vazio V2. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ArchivedScreen(nav: Navigator, onBack: () -> Unit) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    val version by services.library.version.collectAsState()
    var rows by remember { mutableStateOf<List<LibraryRowData>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<LibraryRowData?>(null) }

    LaunchedEffect(version) {
        rows = runCatching { LibraryRows.rows(services, services.library.archivedItems()) }.getOrDefault(emptyList())
        loaded = true
    }

    Scaffold(topBar = { AppTopBar("Arquivados", onBack, grouped = false) },
        containerColor = MaterialTheme.colorScheme.background) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.id }) { row ->
                    var menu by remember { mutableStateOf(false) }
                    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
                        if (v == SwipeToDismissBoxValue.EndToStart) {
                            scope.launch { services.setArchived(row.id, false) }; true
                        } else false
                    })
                    Column {
                        SwipeToDismissBox(state = state, enableDismissFromStartToEnd = false,
                            backgroundContent = { SwipeBackground("Desarquivar", AppTheme.colors.secondaryText) }) {
                            Box(Modifier.background(MaterialTheme.colorScheme.background)) {
                                LibraryRowView(row, Modifier.combinedClickable(onClick = {}, onLongClick = { menu = true }))
                                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                    MenuItem("Apagar", Icons.Filled.Delete, AppTheme.colors.error) { menu = false; pendingDelete = row }
                                }
                            }
                        }
                        HorizontalDivider(Modifier.padding(start = 84.dp), color = AppTheme.colors.separator)
                    }
                }
            }
            if (loaded && rows.isEmpty()) Column(Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Filled.Archive, null, Modifier.size(44.dp), tint = AppTheme.colors.secondaryText)
                Spacer(Modifier.height(12.dp))
                Text("Nenhum item arquivado.", style = MaterialTheme.typography.titleMedium)
            }
        }
    }

    pendingDelete?.let { row ->
        ConfirmDialog(null, deleteConfirmation(row.title), "Apagar", destructive = true,
            onConfirm = { scope.launch { services.deleteItem(row.id) } }, onDismiss = { pendingDelete = null })
    }
}
