package pe.ecop.escaner.ui.review

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.data.repository.PendingPage
import pe.ecop.escaner.engine.imaging.Compose
import pe.ecop.escaner.engine.imaging.DocumentDetector
import pe.ecop.escaner.engine.imaging.Filters
import pe.ecop.escaner.engine.imaging.Perspective
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.engine.util.BitmapIo
import pe.ecop.escaner.scan.CapturedPage
import pe.ecop.escaner.scan.ScanMode
import pe.ecop.escaner.scan.ScanSession

/** Vista de trabajo de una página: imagen reducida y el factor respecto del original. */
data class PreviewImage(val bitmap: Bitmap, val factor: Float)

data class SaveProgress(val done: Int, val total: Int, val stage: String)

@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val session: ScanSession,
    private val store: DocumentStore,
    private val prefs: DataStoreSettingsRepository,
) : ViewModel() {

    val pages: StateFlow<List<CapturedPage>> = session.pages
    val mode: ScanMode get() = session.mode
    val addingToExisting: Boolean get() = session.targetDocumentId != null

    private val previews = HashMap<Long, PreviewImage>()

    private val _processed = MutableStateFlow<Bitmap?>(null)
    /** Resultado (recorte + filtro) de la página actual cuando se pide la vista previa. */
    val processed: StateFlow<Bitmap?> = _processed.asStateFlow()

    private val _saving = MutableStateFlow<SaveProgress?>(null)
    val saving: StateFlow<SaveProgress?> = _saving.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    suspend fun preview(page: CapturedPage): PreviewImage = previews[page.id] ?: withContext(Dispatchers.Default) {
        val bmp = BitmapIo.decode(page.file, 1600)
        PreviewImage(bmp, bmp.width.toFloat() / page.width).also { previews[page.id] = it }
    }

    fun updateQuad(page: CapturedPage, quadInPreview: Quad, factor: Float) {
        session.replace(page.copy(quad = quadInPreview.scale(1f / factor)))
        _processed.value = null
    }

    fun setFilter(page: CapturedPage, f: ScanFilter) {
        session.replace(page.copy(filter = f))
    }

    fun setFilterAll(f: ScanFilter) = pages.value.forEach { session.replace(it.copy(filter = f)) }

    fun rotate(page: CapturedPage, delta: Int) {
        session.replace(page.copy(rotation = ((page.rotation + delta) % 360 + 360) % 360))
        _processed.value = null
    }

    fun autoDetect(page: CapturedPage) = viewModelScope.launch {
        val p = preview(page)
        val q = withContext(Dispatchers.Default) { DocumentDetector.detect(p.bitmap) }
        if (q == null) _error.value = "No se encontraron bordes; ajusta las esquinas a mano."
        else updateQuad(page, q, p.factor)
    }

    fun fullImage(page: CapturedPage) {
        session.replace(page.copy(quad = Quad.full(page.width, page.height)))
        _processed.value = null
    }

    fun delete(page: CapturedPage) {
        previews.remove(page.id)?.bitmap?.recycle()
        session.remove(page.id)
    }

    fun move(from: Int, to: Int) = session.move(from, to)

    fun consumeError() { _error.value = null }

    /** Calcula la vista previa procesada de la página (resolución reducida). */
    fun showProcessed(page: CapturedPage) = viewModelScope.launch {
        val p = preview(page)
        _processed.value = withContext(Dispatchers.Default) {
            var b = page.quad?.let { Perspective.warp(p.bitmap, it.scale(p.factor)) } ?: p.bitmap.copy(Bitmap.Config.ARGB_8888, true)
            b = BitmapIo.rotate(b, page.rotation)
            Filters.apply(b, page.filter).also { b.recycle() }
        }
    }

    fun hideProcessed() { _processed.value = null }

    /** Guarda las páginas. [onSaved] recibe el id del documento. */
    fun save(title: String?, onSaved: (Long) -> Unit) {
        if (_saving.value != null) return
        val list = pages.value
        if (list.isEmpty()) return
        _saving.value = SaveProgress(0, list.size, "Preparando…")
        viewModelScope.launch {
            try {
                val pending = withContext(Dispatchers.Default) { buildPending(list) }
                val target = session.targetDocumentId
                val progress: (Int, Int) -> Unit = { d, t -> _saving.value = SaveProgress(d, t, "Procesando páginas") }
                val docId = if (target != null) {
                    store.addPages(target, pending, progress); target
                } else {
                    store.createDocument(title, session.targetFolderId, mode.id, pending, progress)
                }
                session.handOff()
                previews.values.forEach { it.bitmap.recycle() }; previews.clear()
                // OCR automático en segundo plano (no bloquea la navegación).
                if (prefs.current().autoOcr && mode != ScanMode.PHOTO) {
                    _saving.value = SaveProgress(0, 1, "Reconociendo texto")
                    runCatching { store.runOcrForDocument(docId) { d, t -> _saving.value = SaveProgress(d, t, "Reconociendo texto (OCR)") } }
                }
                _saving.value = null
                onSaved(docId)
            } catch (e: Exception) {
                _saving.value = null
                _error.value = "No se pudo guardar: ${e.message}"
            }
        }
    }

    /** Convierte la sesión en páginas a guardar, aplicando las composiciones de cada modo. */
    private fun buildPending(list: List<CapturedPage>): List<PendingPage> = when (mode) {
        ScanMode.ID_CARD, ScanMode.PASSPORT -> {
            val format = if (mode == ScanMode.PASSPORT) Compose.IdFormat.ID3 else Compose.IdFormat.ID1
            list.chunked(2).map { pair ->
                val imgs = pair.map { processedFull(it) }
                val composed = Compose.idCardOnA4(imgs[0], imgs.getOrNull(1), format)
                imgs.forEach { it.recycle() }
                val f = session.newFile()
                BitmapIo.saveJpeg(composed, f, 95); composed.recycle()
                pair.forEach { it.file.delete() }
                PendingPage(f, null, ScanFilter.ORIGINAL, 0, composed = true)
            }
        }
        ScanMode.BOOK -> list.flatMap { page ->
            val full = BitmapIo.decode(page.file)
            val warped = page.quad?.let { Perspective.warp(full, it) } ?: full
            if (warped !== full) full.recycle()
            val rotated = BitmapIo.rotate(warped, page.rotation)
            val (l, r) = Compose.splitBook(rotated)
            rotated.recycle()
            page.file.delete()
            listOf(l, r).map { half ->
                val f = session.newFile()
                BitmapIo.saveJpeg(half, f, 95); half.recycle()
                PendingPage(f, null, page.filter, 0, composed = true)
            }
        }
        else -> list.map { PendingPage(it.file, it.quad, it.filter, it.rotation) }
    }

    /** Recorte + giro + filtro a resolución completa (para composiciones). */
    private fun processedFull(page: CapturedPage): Bitmap {
        val full = BitmapIo.decode(page.file)
        var b = page.quad?.let { Perspective.warp(full, it) } ?: full
        if (b !== full) full.recycle()
        b = BitmapIo.rotate(b, page.rotation)
        return Filters.apply(b, page.filter).also { b.recycle() }
    }

    fun discardAll() {
        previews.values.forEach { it.bitmap.recycle() }; previews.clear()
        session.clear()
    }

    override fun onCleared() {
        _processed.value = null
    }
}
