package pe.ecop.escaner.ui.page

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.db.PageEntity
import pe.ecop.escaner.data.db.PageOcrEntity
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.engine.imaging.Adjustments
import pe.ecop.escaner.engine.imaging.DocumentDetector
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.engine.util.BitmapIo

enum class PageTab(val label: String) { VIEW("Ver"), CROP("Recortar"), ADJUST("Filtro"), TEXT("Texto") }

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class PageViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val store: DocumentStore,
) : ViewModel() {

    private val _pageId = MutableStateFlow(checkNotNull(savedState.get<Long>("pageId")))
    val pageId: StateFlow<Long> = _pageId.asStateFlow()

    val page: StateFlow<PageEntity?> = _pageId.flatMapLatest { store.observePage(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val ocr: StateFlow<PageOcrEntity?> = _pageId.flatMapLatest { store.observeOcr(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _siblings = MutableStateFlow<List<Long>>(emptyList())
    val siblings: StateFlow<List<Long>> = _siblings.asStateFlow()

    private val _tab = MutableStateFlow(PageTab.VIEW)
    val tab: StateFlow<PageTab> = _tab.asStateFlow()

    /** Original reducido para el recorte y la comparación. */
    private val _original = MutableStateFlow<Pair<Bitmap, Float>?>(null)
    val original: StateFlow<Pair<Bitmap, Float>?> = _original.asStateFlow()

    private val _editQuad = MutableStateFlow<Quad?>(null)
    val editQuad: StateFlow<Quad?> = _editQuad.asStateFlow()

    private val _working = MutableStateFlow<String?>(null)
    val working: StateFlow<String?> = _working.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            val p = store.getPage(_pageId.value) ?: return@launch
            _siblings.value = store.getPages(p.documentId).map { it.id }
        }
    }

    fun consumeMessage() { _message.value = null }

    fun select(tab: PageTab) {
        _tab.value = tab
        if (tab == PageTab.CROP) loadOriginalForCrop()
    }

    fun goTo(id: Long) {
        _original.value = null; _editQuad.value = null
        _pageId.value = id
        if (_tab.value == PageTab.CROP) loadOriginalForCrop()
    }

    fun loadOriginal() = viewModelScope.launch {
        val p = store.getPage(_pageId.value) ?: return@launch
        if (_original.value != null) return@launch
        _original.value = withContext(Dispatchers.Default) {
            val f = File(p.originalPath)
            val (w, _) = BitmapIo.bounds(f)
            val bmp = BitmapIo.decode(f, 1600)
            bmp to bmp.width.toFloat() / w.coerceAtLeast(1)
        }
    }

    private fun loadOriginalForCrop() = viewModelScope.launch {
        loadOriginal().join()
        val p = store.getPage(_pageId.value) ?: return@launch
        val (bmp, f) = _original.value ?: return@launch
        _editQuad.value = Quad.parse(p.cropQuad)?.scale(f) ?: Quad.full(bmp.width, bmp.height)
    }

    fun setEditQuad(q: Quad) { _editQuad.value = q }

    fun detectEdges() = viewModelScope.launch {
        val (bmp, _) = _original.value ?: return@launch
        val q = withContext(Dispatchers.Default) { DocumentDetector.detect(bmp) }
        if (q == null) _message.value = "No se encontraron bordes" else _editQuad.value = q
    }

    fun fullCrop() {
        val (bmp, _) = _original.value ?: return
        _editQuad.value = Quad.full(bmp.width, bmp.height)
    }

    private fun work(label: String, block: suspend () -> Unit) {
        if (_working.value != null) return
        _working.value = label
        viewModelScope.launch {
            try { block() } catch (e: Exception) { _message.value = e.message ?: "Error" } finally { _working.value = null }
        }
    }

    fun applyCrop() = work("Aplicando recorte") {
        val (_, f) = _original.value ?: return@work
        val q = _editQuad.value ?: return@work
        store.updatePageSettings(_pageId.value, quad = q.scale(1f / f))
        _tab.value = PageTab.VIEW
        _message.value = "Recorte aplicado"
    }

    fun setFilter(f: ScanFilter) = work("Aplicando filtro") { store.updatePageSettings(_pageId.value, filter = f) }

    fun setAdjustments(a: Adjustments) = work("Aplicando ajustes") { store.updatePageSettings(_pageId.value, adjustments = a) }

    fun rotate(delta: Int) = work("Girando") {
        val p = page.value ?: return@work
        store.updatePageSettings(_pageId.value, rotation = ((p.rotation + delta) % 360 + 360) % 360)
    }

    /** Vuelve a generar la página desde el original: elimina anotaciones, firmas y redacciones. */
    fun restoreOriginal() = work("Restaurando") {
        val p = store.getPage(_pageId.value) ?: return@work
        store.reprocess(p)
        store.refreshStats(p.documentId)
        _message.value = "Página restaurada desde el original"
    }

    fun runOcr() = work("Reconociendo texto") {
        store.runOcr(_pageId.value) { pct -> _working.value = "Reconociendo texto… $pct %" }
    }

    fun saveText(text: String) = viewModelScope.launch {
        store.saveEditedText(_pageId.value, text)
        _message.value = "Texto guardado"
    }

    override fun onCleared() {
        _original.value?.first?.recycle()
    }
}
