package pe.ecop.escaner.ui.document

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.ui.page.copy

@HiltViewModel
class DocumentTextViewModel @Inject constructor(savedState: SavedStateHandle, private val store: DocumentStore) : ViewModel() {
    val docId: Long = checkNotNull(savedState.get<Long>("docId"))
    private val _texts = MutableStateFlow<List<String?>>(emptyList())
    val texts: StateFlow<List<String?>> = _texts.asStateFlow()
    private val _busy = MutableStateFlow<Busy?>(null)
    val busy: StateFlow<Busy?> = _busy.asStateFlow()

    init { reload() }

    private fun reload() = viewModelScope.launch { _texts.value = store.documentText(docId).map { it.second?.text } }

    fun runMissing() = viewModelScope.launch {
        _busy.value = Busy("Reconociendo texto")
        runCatching { store.runOcrForDocument(docId) { d, t -> _busy.value = Busy("Reconociendo texto", d, t) } }
        _busy.value = null
        reload()
    }

    fun allText(): String = _texts.value.mapIndexed { i, t -> "— Página ${i + 1} —\n${t ?: ""}" }.joinToString("\n\n")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentTextScreen(onBack: () -> Unit, onExport: (Long) -> Unit, viewModel: DocumentTextViewModel = hiltViewModel()) {
    val texts by viewModel.texts.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Texto reconocido") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            actions = { IconButton(onClick = { copy(context, viewModel.allText()) }) { Icon(Icons.Filled.ContentCopy, "Copiar todo") } },
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            busy?.let { b ->
                Column(Modifier.padding(16.dp)) {
                    Text(b.label)
                    if (b.total > 0) LinearProgressIndicator(progress = { b.done.toFloat() / b.total }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (texts.any { it == null }) Button(onClick = viewModel::runMissing, enabled = busy == null) { Text("Reconocer páginas sin texto") }
                OutlinedButton(onClick = { onExport(viewModel.docId) }) { Text("Exportar TXT / Word / Excel") }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(texts) { i, t ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row {
                                Text("Página ${i + 1}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                if (t != null) IconButton(onClick = { copy(context, t) }) { Icon(Icons.Filled.ContentCopy, "Copiar página") }
                            }
                            if (t == null) Text("Sin texto reconocido", style = MaterialTheme.typography.bodySmall)
                            else SelectionContainer { Text(t.ifBlank { "(La página no contiene texto legible)" }) }
                        }
                    }
                }
            }
        }
    }
}
