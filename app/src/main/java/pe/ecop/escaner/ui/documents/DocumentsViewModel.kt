package pe.ecop.escaner.ui.documents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.model.Folder
import pe.ecop.escaner.domain.model.SortOrder
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.domain.usecase.CreateFolderUseCase
import pe.ecop.escaner.domain.usecase.DeleteFolderUseCase
import pe.ecop.escaner.domain.usecase.RenameDocumentUseCase
import pe.ecop.escaner.domain.usecase.RenameFolderUseCase

data class DocumentsUiState(
    /** Ruta desde la raíz hasta la carpeta abierta (vacía = raíz). */
    val path: List<Folder> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val documents: List<DocumentSummary> = emptyList(),
    val sort: SortOrder = SortOrder.DATE_DESC,
    val grid: Boolean = false,
    val loading: Boolean = true,
)

/** Diálogo abierto en la pantalla. */
sealed interface DocumentsDialog {
    data object NewFolder : DocumentsDialog
    data class RenameFolder(val folder: Folder) : DocumentsDialog
    data class DeleteFolder(val folder: Folder) : DocumentsDialog
    data class RenameDocument(val doc: DocumentSummary) : DocumentsDialog
    data class TrashDocument(val doc: DocumentSummary) : DocumentsDialog
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DocumentsViewModel @Inject constructor(
    private val repo: LibraryRepository,
    private val createFolder: CreateFolderUseCase,
    private val renameFolder: RenameFolderUseCase,
    private val deleteFolder: DeleteFolderUseCase,
    private val renameDocument: RenameDocumentUseCase,
    val exporter: pe.ecop.escaner.util.Exporter,
    private val store: pe.ecop.escaner.data.repository.DocumentStore,
) : ViewModel() {

    // ---- Etiquetas: filtro global ----
    val tags = store.observeTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _tagFilter = MutableStateFlow<Long?>(null)
    val tagFilter: StateFlow<Long?> = _tagFilter.asStateFlow()
    fun setTagFilter(id: Long?) { _tagFilter.value = id }
    @OptIn(ExperimentalCoroutinesApi::class)
    val taggedDocs: StateFlow<List<DocumentSummary>> = _tagFilter.flatMapLatest { id ->
        if (id == null) kotlinx.coroutines.flow.flowOf(emptyList())
        else combine(store.observeDocIdsWithTag(id), repo.searchByTitle("")) { ids, all -> all.filter { it.id in ids } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setFolderProtected(f: Folder, on: Boolean) = viewModelScope.launch {
        store.setFolderLocked(f.id, on)
        _message.value = if (on) "Carpeta protegida" else "Protección quitada"
    }
    fun deleteTag(id: Long) = viewModelScope.launch { store.deleteTag(id); if (_tagFilter.value == id) _tagFilter.value = null }

    private val _shareFiles = MutableStateFlow<List<java.io.File>>(emptyList())
    val shareFiles: StateFlow<List<java.io.File>> = _shareFiles.asStateFlow()
    private val _sharing = MutableStateFlow<String?>(null)
    val sharing: StateFlow<String?> = _sharing.asStateFlow()

    /** Genera un PDF por documento seleccionado y los comparte juntos. */
    fun shareSelected() = viewModelScope.launch {
        val ids = _selected.value.toList()
        if (ids.isEmpty()) return@launch
        try {
            val files = ids.mapIndexed { i, id ->
                _sharing.value = "Creando PDF ${i + 1} de ${ids.size}"
                exporter.export(pe.ecop.escaner.util.ExportRequest(id, pe.ecop.escaner.util.ExportFormat.PDF, "",
                    pe.ecop.escaner.engine.pdf.PdfOptions(ocrLayer = false))) { _, _, _ -> }.first()
            }
            _shareFiles.value = files
            _selected.value = emptySet()
        } catch (e: Exception) {
            _message.value = "No se pudo compartir: ${e.message}"
        } finally { _sharing.value = null }
    }

    fun consumeShare() { _shareFiles.value = emptyList() }

    private val path = MutableStateFlow<List<Folder>>(emptyList())
    private val sort = MutableStateFlow(SortOrder.DATE_DESC)
    private val grid = MutableStateFlow(false)

    private val _dialog = MutableStateFlow<DocumentsDialog?>(null)
    val dialog: StateFlow<DocumentsDialog?> = _dialog.asStateFlow()

    private val _dialogError = MutableStateFlow<String?>(null)
    val dialogError: StateFlow<String?> = _dialogError.asStateFlow()

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    private val _openRequests = kotlinx.coroutines.flow.MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val openRequests: kotlinx.coroutines.flow.SharedFlow<Long> = _openRequests

    fun open(id: Long) { _openRequests.tryEmit(id) }
    fun toggleSelect(id: Long) = _selected.update { if (id in it) it - id else it + id }
    fun clearSelection() { _selected.value = emptySet() }
    fun trashSelected() = viewModelScope.launch {
        val ids = _selected.value
        ids.forEach { repo.moveDocumentToTrash(it, System.currentTimeMillis()) }
        _selected.value = emptySet()
        _message.value = "${ids.size} documento(s) movido(s) a la papelera"
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val content = path.flatMapLatest { p ->
        val folderId = p.lastOrNull()?.id
        combine(repo.observeFolders(folderId), repo.observeDocuments(folderId)) { f, d -> f to d }
    }

    val state: StateFlow<DocumentsUiState> =
        combine(path, content, sort, grid) { p, (folders, docs), s, g ->
            DocumentsUiState(
                path = p,
                folders = folders,
                documents = sortDocuments(docs, s),
                sort = s,
                grid = g,
                loading = false,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DocumentsUiState())

    fun openFolder(folder: Folder) = path.update { it + folder }

    /** Sube un nivel. Devuelve false si ya está en la raíz. */
    fun goUp(): Boolean {
        if (path.value.isEmpty()) return false
        path.update { it.dropLast(1) }
        return true
    }

    fun goToLevel(index: Int) = path.update { it.take(index + 1) }
    fun goToRoot() { path.value = emptyList() }

    fun setSort(order: SortOrder) { sort.value = order }
    fun toggleGrid() = grid.update { !it }

    fun showDialog(d: DocumentsDialog) {
        _dialogError.value = null
        _dialog.value = d
    }

    fun dismissDialog() {
        _dialog.value = null
        _dialogError.value = null
    }

    fun consumeMessage() { _message.value = null }

    fun confirmNewFolder(name: String) = viewModelScope.launch {
        createFolder(path.value.lastOrNull()?.id, name)
            .onSuccess { dismissDialog() }
            .onFailure { _dialogError.value = it.message }
    }

    fun confirmRenameFolder(folder: Folder, name: String) = viewModelScope.launch {
        renameFolder(folder.id, name)
            .onSuccess { dismissDialog() }
            .onFailure { _dialogError.value = it.message }
    }

    fun confirmDeleteFolder(folder: Folder) = viewModelScope.launch {
        deleteFolder(folder.id)
            .onSuccess { _message.value = "Carpeta «${folder.name}» eliminada" }
            .onFailure { _message.value = it.message }
        dismissDialog()
    }

    fun confirmRenameDocument(doc: DocumentSummary, title: String) = viewModelScope.launch {
        renameDocument(doc.id, title)
            .onSuccess { dismissDialog() }
            .onFailure { _dialogError.value = it.message }
    }

    fun confirmTrashDocument(doc: DocumentSummary) = viewModelScope.launch {
        repo.moveDocumentToTrash(doc.id, System.currentTimeMillis())
        _message.value = "«${doc.title}» se movió a la papelera"
        dismissDialog()
    }

    fun toggleFavorite(doc: DocumentSummary) = viewModelScope.launch {
        repo.setFavorite(doc.id, !doc.favorite)
    }

    companion object {
        fun sortDocuments(docs: List<DocumentSummary>, order: SortOrder): List<DocumentSummary> = when (order) {
            SortOrder.DATE_DESC -> docs.sortedByDescending { it.updatedAt }
            SortOrder.DATE_ASC -> docs.sortedBy { it.updatedAt }
            SortOrder.NAME_ASC -> docs.sortedBy { it.title.lowercase() }
            SortOrder.NAME_DESC -> docs.sortedByDescending { it.title.lowercase() }
            SortOrder.SIZE_DESC -> docs.sortedByDescending { it.sizeBytes }
            SortOrder.PAGES_DESC -> docs.sortedByDescending { it.pageCount }
        }
    }
}
