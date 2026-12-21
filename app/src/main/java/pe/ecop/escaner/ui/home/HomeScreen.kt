package pe.ecop.escaner.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.components.EmptyState

data class SearchHit(val doc: DocumentSummary, val inText: Boolean)

enum class DateFilter(val label: String, val days: Int) { ANY("Cualquier fecha", 0), TODAY("Hoy", 1), WEEK("7 días", 7), MONTH("30 días", 30), YEAR("365 días", 365) }

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(repo: LibraryRepository, store: DocumentStore) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val recent: StateFlow<List<DocumentSummary>> =
        repo.observeRecent(15).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val favorites: StateFlow<List<DocumentSummary>> =
        store.observeFavorites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _date = MutableStateFlow(DateFilter.ANY)
    val date: StateFlow<DateFilter> = _date.asStateFlow()
    private val _tag = MutableStateFlow<Long?>(null)
    val tag: StateFlow<Long?> = _tag.asStateFlow()
    val tags = store.observeTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val filtering: Boolean get() = _query.value.isNotBlank() || _date.value != DateFilter.ANY || _tag.value != null

    /** Coincidencias por nombre y por contenido reconocido (OCR), con filtros de fecha y etiqueta. */
    val results: StateFlow<List<SearchHit>> = combine(_query.debounce(250), _date, _tag) { q, d, t -> Triple(q, d, t) }
        .flatMapLatest { (q, d, t) ->
            if (q.isBlank() && d == DateFilter.ANY && t == null) return@flatMapLatest kotlinx.coroutines.flow.flowOf(emptyList())
            val base = if (q.isBlank()) repo.searchByTitle("").map { l -> l.map { SearchHit(it, false) } }
            else combine(repo.searchByTitle(q), store.searchContent(q)) { byName, byText ->
                byName.map { SearchHit(it, false) } + byText.filter { x -> byName.none { it.id == x.id } }.map { SearchHit(it, true) }
            }
            val tagIds = if (t == null) kotlinx.coroutines.flow.flowOf<List<Long>?>(null) else store.observeDocIdsWithTag(t).map { it }
            combine(base, tagIds) { hits, ids ->
                val from = if (d == DateFilter.ANY) 0L else System.currentTimeMillis() - d.days * 86_400_000L
                hits.filter { it.doc.createdAt >= from && (ids == null || it.doc.id in ids) }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(q: String) { _query.value = q }
    fun setDate(d: DateFilter) { _date.value = d }
    fun setTag(id: Long?) { _tag.value = id }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onScan: () -> Unit,
    onOpenDocuments: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onTool: (String) -> Unit,
    onOpenTools: () -> Unit,
    onQr: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val date by viewModel.date.collectAsStateWithLifecycle()
    val tag by viewModel.tag.collectAsStateWithLifecycle()
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val filtering = query.isNotBlank() || date != DateFilter.ANY || tag != null

    Scaffold(topBar = { TopAppBar(title = { Text("Escáner") }) }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                OutlinedTextField(
                    value = query, onValueChange = viewModel::setQuery,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = { Text("Buscar por nombre o por texto del documento") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    singleLine = true,
                )
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DateFilter.entries.forEach { d ->
                        androidx.compose.material3.FilterChip(selected = date == d, onClick = { viewModel.setDate(d) }, label = { Text(d.label) })
                    }
                    tags.forEach { t ->
                        androidx.compose.material3.FilterChip(selected = tag == t.id, onClick = { viewModel.setTag(if (tag == t.id) null else t.id) }, label = { Text("# ${t.name}") })
                    }
                }
            }
            if (filtering) {
                item { SectionTitle("Resultados (${results.size})") }
                if (results.isEmpty()) item {
                    EmptyState(Icons.Outlined.Search, "Sin resultados", "Ningún documento coincide con la búsqueda y los filtros.")
                }
                items(results, key = { "r${it.doc.id}" }) { hit ->
                    DocRow(hit.doc, if (hit.inText) "Encontrado en el texto" else null) { onOpenDocument(hit.doc.id) }
                }
            } else {
                item {
                    Button(onClick = onScan, modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        Icon(Icons.Filled.DocumentScanner, contentDescription = null)
                        Text("Escanear documento", modifier = Modifier.padding(start = 8.dp))
                    }
                }
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shortcut(Icons.Filled.PhotoLibrary, "Importar\nimágenes") { onTool("imagenes_pdf") }
                        Shortcut(Icons.Filled.FileOpen, "Importar\nPDF") { onTool("importar_pdf") }
                        Shortcut(Icons.AutoMirrored.Filled.TextSnippet, "Texto de\nimagen") { onTool("ocr_imagen") }
                        Shortcut(Icons.Filled.QrCodeScanner, "Código\nQR", onQr)
                        Shortcut(Icons.Outlined.Folder, "Carpetas", onOpenDocuments)
                        Shortcut(Icons.Filled.Handyman, "Herramientas\nPDF", onOpenTools)
                    }
                }
                if (favorites.isNotEmpty()) {
                    item { SectionTitle("Favoritos") }
                    items(favorites, key = { "f${it.id}" }) { d -> DocRow(d, null, favorite = true) { onOpenDocument(d.id) } }
                }
                item { SectionTitle("Recientes") }
                if (recent.isEmpty()) item {
                    EmptyState(Icons.Outlined.Description, "Aún no hay documentos", "Escanea o importa tu primer documento.")
                }
                items(recent, key = { "c${it.id}" }) { d -> DocRow(d, null) { onOpenDocument(d.id) } }
            }
        }
    }
}

@Composable
private fun SectionTitle(t: String) =
    Text(t, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))

@Composable
private fun Shortcut(icon: ImageVector, label: String, onClick: () -> Unit) {
    Card(Modifier.width(96.dp).clickable(onClick = onClick)) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun DocRow(d: DocumentSummary, note: String?, favorite: Boolean = false, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            val thumb = d.thumbnailPath
            if (thumb != null) AsyncImage(File(thumb), null, contentScale = ContentScale.Fit, modifier = Modifier.size(48.dp))
            else Icon(Icons.Outlined.Description, contentDescription = null)
        },
        headlineContent = { Text(d.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(listOfNotNull(Formats.documentLine(d), note).joinToString(" · ")) },
        trailingContent = if (favorite) { { Icon(Icons.Filled.Star, "Favorito", tint = MaterialTheme.colorScheme.tertiary) } } else null,
    )
}
