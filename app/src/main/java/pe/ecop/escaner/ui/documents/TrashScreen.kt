package pe.ecop.escaner.ui.documents

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.domain.usecase.PurgeTrashUseCase
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.components.ConfirmDialog
import pe.ecop.escaner.ui.components.EmptyState

@HiltViewModel
class TrashViewModel @Inject constructor(private val repo: LibraryRepository) : ViewModel() {
    val items: StateFlow<List<DocumentSummary>> =
        repo.observeTrash().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun restore(doc: DocumentSummary) = viewModelScope.launch { repo.restoreDocument(doc.id) }

    fun deleteForever(ids: List<Long>) = viewModelScope.launch { repo.deleteDocumentsPermanently(ids) }
}

private sealed interface TrashConfirm {
    data class One(val doc: DocumentSummary) : TrashConfirm
    data object All : TrashConfirm
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(onBack: () -> Unit, viewModel: TrashViewModel = hiltViewModel()) {
    val items by viewModel.items.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<TrashConfirm?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Papelera") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    if (items.isNotEmpty()) {
                        TextButton(onClick = { confirm = TrashConfirm.All }) { Text("Vaciar") }
                    }
                },
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.DeleteOutline,
                title = "La papelera está vacía",
                message = "Los documentos eliminados se guardan aquí " +
                    "${PurgeTrashUseCase.RETENTION_DAYS} días antes de borrarse definitivamente.",
                modifier = Modifier.padding(padding),
            )
        } else {
            LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                items(items, key = { it.id }) { doc ->
                    ListItem(
                        headlineContent = { Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text("Eliminado: " + Formats.date(doc.deletedAt ?: doc.updatedAt))
                        },
                        trailingContent = {
                            androidx.compose.foundation.layout.Row {
                                IconButton(onClick = { viewModel.restore(doc) }) {
                                    Icon(Icons.Outlined.RestoreFromTrash, contentDescription = "Restaurar")
                                }
                                IconButton(onClick = { confirm = TrashConfirm.One(doc) }) {
                                    Icon(Icons.Outlined.DeleteForever, contentDescription = "Eliminar definitivamente")
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    when (val c = confirm) {
        null -> Unit
        is TrashConfirm.One -> ConfirmDialog(
            title = "¿Eliminar definitivamente?",
            message = "«${c.doc.title}» y sus páginas se borrarán. Esta acción no se puede deshacer.",
            confirmLabel = "Eliminar",
            onConfirm = { viewModel.deleteForever(listOf(c.doc.id)); confirm = null },
            onDismiss = { confirm = null },
        )
        TrashConfirm.All -> ConfirmDialog(
            title = "¿Vaciar la papelera?",
            message = "Se borrarán ${items.size} documento(s) y sus páginas. Esta acción no se puede deshacer.",
            confirmLabel = "Vaciar",
            onConfirm = { viewModel.deleteForever(items.map { it.id }); confirm = null },
            onDismiss = { confirm = null },
        )
    }
}
