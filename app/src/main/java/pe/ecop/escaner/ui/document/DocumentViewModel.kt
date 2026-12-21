package pe.ecop.escaner.ui.document

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pe.ecop.escaner.data.db.DocumentEntity
import pe.ecop.escaner.data.db.FolderEntity
import pe.ecop.escaner.data.db.PageEntity
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.domain.usecase.RenameDocumentUseCase
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.scan.ScanMode
import pe.ecop.escaner.scan.ScanSession

data class Busy(val label: String, val done: Int = 0, val total: Int = 0)

@HiltViewModel
class DocumentViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val store: DocumentStore,
    private val library: LibraryRepository,
    private val rename: RenameDocumentUseCase,
    private val session: ScanSession,
) : ViewModel() {

    val docId: Long = checkNotNull(savedState.get<Long>("docId"))

    val document: StateFlow<DocumentEntity?> =
        store.observeDocument(docId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val pages: StateFlow<List<PageEntity>> =
        store.observePages(docId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _busy = MutableStateFlow<Busy?>(null)
    val busy: StateFlow<Busy?> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _folders = MutableStateFlow<List<Pair<FolderEntity, String>>>(emptyList())
    val folders: StateFlow<List<Pair<FolderEntity, String>>> = _folders.asStateFlow()

    init {
        viewModelScope.launch { store.touchOpened(docId) }
    }

    fun consumeMessage() { _message.value = null }

    private fun run(label: String, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = Busy(label)
        viewModelScope.launch {
            try { block() } catch (e: Exception) { _message.value = e.message ?: "Error inesperado" }
            finally { _busy.value = null }
        }
    }

    fun renameTo(title: String, onError: (String) -> Unit, onOk: () -> Unit) = viewModelScope.launch {
        rename(docId, title).onSuccess { onOk() }.onFailure { onError(it.message ?: "Nombre no válido") }
    }

    fun toggleFavorite() = viewModelScope.launch {
        document.value?.let { library.setFavorite(docId, !it.favorite) }
    }

    fun ocrAll(force: Boolean) = run("Reconociendo texto (OCR)") {
        store.runOcrForDocument(docId, force) { d, t -> _busy.value = Busy("Reconociendo texto (OCR)", d, t) }
        _message.value = "Texto reconocido en ${pages.value.size} página(s)"
    }

    fun filterAll(f: ScanFilter) = run("Aplicando filtro") {
        store.applyFilterToAll(docId, f) { d, t -> _busy.value = Busy("Aplicando «${f.label}»", d, t) }
    }

    fun deletePage(p: PageEntity) = run("Eliminando página") {
        if (pages.value.size <= 1) error("Un documento necesita al menos una página. Elimina el documento si ya no lo necesitas.")
        store.deletePage(p.id)
    }

    fun duplicatePage(p: PageEntity) = run("Duplicando página") { store.duplicatePage(p.id) }

    fun movePage(p: PageEntity, delta: Int) = viewModelScope.launch {
        val list = pages.value.toMutableList()
        val i = list.indexOfFirst { it.id == p.id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return@launch
        list.add(j, list.removeAt(i))
        store.reorder(docId, list.map { it.id })
    }

    fun duplicateDocument(onDone: (Long) -> Unit) = run("Duplicando documento") {
        val id = store.duplicateDocument(docId)
        onDone(id)
    }

    fun moveToTrash(onDone: () -> Unit) = viewModelScope.launch {
        library.moveDocumentToTrash(docId, System.currentTimeMillis())
        onDone()
    }

    fun loadFolders() = viewModelScope.launch {
        val all = store.allFolders()
        val byId = all.associateBy { it.id }
        fun path(f: FolderEntity): String {
            val parts = ArrayList<String>()
            var cur: FolderEntity? = f
            var guard = 0
            while (cur != null && guard++ < 50) { parts.add(0, cur.name); cur = cur.parentId?.let { byId[it] } }
            return parts.joinToString(" / ")
        }
        _folders.value = all.map { it to path(it) }.sortedBy { it.second.lowercase() }
    }

    fun moveTo(folderId: Long?) = viewModelScope.launch {
        store.moveDocument(docId, folderId)
        _message.value = "Documento movido"
    }

    fun folderPath(): String {
        val fid = document.value?.folderId ?: return "Inicio (raíz)"
        return _folders.value.firstOrNull { it.first.id == fid }?.second ?: "Carpeta"
    }

    // ---- Etiquetas ----
    val allTags = store.observeTags().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val docTagIds = store.observeTagIdsOf(docId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val docTags = store.observeTagsOf(docId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTags(ids: List<Long>) = viewModelScope.launch { store.setTags(docId, ids) }
    fun createTag(name: String, select: Set<Long>, onCreated: (Long) -> Unit) = viewModelScope.launch {
        runCatching { store.createTag(name) }.onSuccess(onCreated).onFailure { _message.value = it.message }
    }

    // ---- Nota y protección ----
    fun saveNote(note: String) = viewModelScope.launch { store.setNote(docId, note); _message.value = "Nota guardada" }
    fun setProtected(on: Boolean) = viewModelScope.launch {
        store.setDocumentLocked(docId, on)
        _message.value = if (on) "Documento protegido: pedirá PIN o huella al abrirlo" else "Protección quitada"
    }

    // ---- Análisis ----
    private val _analysis = MutableStateFlow<pe.ecop.escaner.engine.export.ExtractedFields?>(null)
    val analysis: StateFlow<pe.ecop.escaner.engine.export.ExtractedFields?> = _analysis.asStateFlow()
    fun analyze() = run("Analizando el documento") {
        if (store.getDocument(docId)?.ocrState != 2) store.runOcrForDocument(docId) { d, t -> _busy.value = Busy("Reconociendo texto", d, t) }
        _analysis.value = store.analyze(docId)
    }
    fun closeAnalysis() { _analysis.value = null }
    fun applySuggestedTitle() = viewModelScope.launch {
        val f = _analysis.value ?: return@launch
        rename(docId, pe.ecop.escaner.engine.export.DocAnalyzer.suggestTitle(f))
        _analysis.value = null
    }

    /** Texto para crear un contacto (tarjeta de visita). */
    suspend fun vCard(): String {
        if (store.getDocument(docId)?.ocrState == 0) store.runOcrForDocument(docId) { _, _ -> }
        return pe.ecop.escaner.engine.export.DocAnalyzer.vCard(store.documentPlainText(docId))
    }

    fun deskewAll() = run("Enderezando páginas") {
        store.autoDeskewAll(docId) { d, t -> _busy.value = Busy("Enderezando páginas", d, t) }
    }

    /** Prepara la cámara para agregar páginas a este documento. */
    fun startAddPages() = session.start(ScanMode.BATCH, documentId = docId)
}
