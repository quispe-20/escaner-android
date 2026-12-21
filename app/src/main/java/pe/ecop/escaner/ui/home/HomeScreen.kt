package pe.ecop.escaner.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.components.EmptyState

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(repo: LibraryRepository) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Sin búsqueda: documentos recientes. Con búsqueda: coincidencias por nombre. */
    val results: StateFlow<List<DocumentSummary>> = _query
        .flatMapLatest { q -> if (q.isBlank()) repo.observeRecent(20) else repo.searchByTitle(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(q: String) { _query.value = q }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onScan: () -> Unit,
    onOpenDocuments: () -> Unit,
    onOpenTools: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("Escáner") }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Buscar documentos por nombre") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
            )
            Button(
                onClick = onScan,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                Icon(Icons.Filled.DocumentScanner, contentDescription = null)
                Text("Escanear documento", modifier = Modifier.padding(start = 8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onOpenDocuments, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Folder, contentDescription = null)
                    Text("Carpetas", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(onClick = onOpenTools, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Handyman, contentDescription = null)
                    Text("Herramientas", modifier = Modifier.padding(start = 8.dp))
                }
            }
            Text(
                if (query.isBlank()) "Recientes" else "Resultados",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 4.dp),
            )
            if (results.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.Description,
                    title = if (query.isBlank()) "Aún no hay documentos" else "Sin resultados",
                    message = if (query.isBlank()) "Tus documentos recientes aparecerán aquí."
                    else "Ningún documento tiene «$query» en el nombre.",
                )
            } else {
                LazyColumn {
                    items(results, key = { it.id }) { doc ->
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
                            headlineContent = { Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(Formats.documentLine(doc)) },
                        )
                    }
                }
            }
        }
    }
}
