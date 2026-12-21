package pe.ecop.escaner.ui.annotate

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.engine.util.BitmapIo

@HiltViewModel
class AnnotateViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val store: DocumentStore,
    val signatures: SignatureStore,
) : ViewModel() {

    val pageId: Long = checkNotNull(savedState.get<Long>("pageId"))

    private val _background = MutableStateFlow<Bitmap?>(null)
    val background: StateFlow<Bitmap?> = _background.asStateFlow()

    private val _ops = MutableStateFlow<List<Annotation>>(emptyList())
    val ops: StateFlow<List<Annotation>> = _ops.asStateFlow()
    private val redo = ArrayDeque<Annotation>()

    private val _tool = MutableStateFlow(Tool.PEN)
    val tool: StateFlow<Tool> = _tool.asStateFlow()
    private val _color = MutableStateFlow(0xFF1A237E.toInt())
    val color: StateFlow<Int> = _color.asStateFlow()
    private val _width = MutableStateFlow(0.004f)
    val width: StateFlow<Float> = _width.asStateFlow()

    /** Índice de la firma o texto recién colocado, que todavía se puede mover y escalar. */
    private val _active = MutableStateFlow(-1)
    val active: StateFlow<Int> = _active.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val imageCache = HashMap<File, Bitmap?>()
    fun image(f: File): Bitmap? = imageCache.getOrPut(f) { signatures.load(f) }

    init {
        viewModelScope.launch {
            val p = store.getPage(pageId) ?: return@launch
            _background.value = withContext(Dispatchers.Default) { BitmapIo.decode(File(p.processedPath ?: p.originalPath), 2000) }
        }
    }

    fun setTool(t: Tool) { _tool.value = t; _active.value = -1 }
    fun setColor(c: Int) { _color.value = c }
    fun setWidth(w: Float) { _width.value = w }
    fun consumeMessage() { _message.value = null }

    fun add(op: Annotation, activate: Boolean = false) {
        _ops.value = _ops.value + op
        redo.clear()
        _active.value = if (activate) _ops.value.lastIndex else -1
    }

    /** Reemplaza la última operación (para el trazo que se está dibujando). */
    fun replaceLast(op: Annotation) {
        if (_ops.value.isEmpty()) return
        _ops.value = _ops.value.dropLast(1) + op
    }

    fun updateActive(transform: (Annotation) -> Annotation) {
        val i = _active.value
        if (i !in _ops.value.indices) return
        _ops.value = _ops.value.toMutableList().also { it[i] = transform(it[i]) }
    }

    fun clearActive() { _active.value = -1 }

    fun undo() {
        val last = _ops.value.lastOrNull() ?: return
        _ops.value = _ops.value.dropLast(1)
        redo.addLast(last)
        _active.value = -1
    }

    fun redo() {
        val op = redo.removeLastOrNull() ?: return
        _ops.value = _ops.value + op
    }

    val canRedo: Boolean get() = redo.isNotEmpty()

    fun importSignature(uri: Uri, keepColor: Boolean) = viewModelScope.launch {
        runCatching { signatures.importImage(uri, keepColor) }
            .onSuccess { _message.value = if (keepColor) "Sello guardado" else "Firma guardada" }
            .onFailure { _message.value = "No se pudo importar: ${it.message}" }
    }

    fun saveDrawnSignature(b: Bitmap) = viewModelScope.launch {
        signatures.save(b, "firma"); _message.value = "Firma guardada"
    }

    /**
     * Marca para ocultar las palabras con datos personales (DNI, RUC, teléfonos, correos, números
     * de cuenta) según el texto OCR de la página. Quedan como propuesta: se pueden deshacer.
     */
    fun autoRedact() = viewModelScope.launch {
        val ocr = store.getOcrResult(pageId) ?: runCatching { store.runOcr(pageId) }.getOrNull()
        if (ocr == null) { _message.value = "No se pudo leer el texto de la página"; return@launch }
        val patterns = listOf(
            Regex("^\\d{8}$"),                       // DNI
            Regex("^(10|15|16|17|20)\\d{9}$"),       // RUC
            Regex("^9\\d{8}$"),                      // celular
            Regex("^[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}$"), // correo
            Regex("^\\d{10,20}$"),                   // cuentas y tarjetas
        )
        var n = 0
        val pad = 0.004f
        ocr.lines.flatMap { it.words }.forEach { w ->
            val t = w.text.trim().trim(',', '.', ';', ':', '(', ')').replace("-", "")
            if (patterns.any { it.matches(t) }) {
                add(Annotation.Redact(NRect(
                    w.box.left.toFloat() / ocr.imageWidth - pad, w.box.top.toFloat() / ocr.imageHeight - pad,
                    w.box.right.toFloat() / ocr.imageWidth + pad, w.box.bottom.toFloat() / ocr.imageHeight + pad,
                )))
                n++
            }
        }
        _message.value = if (n == 0) "No se encontraron DNI, RUC, teléfonos ni correos" else "$n dato(s) marcados para ocultar. Revisa y guarda."
    }

    /** Graba las anotaciones sobre la imagen procesada a resolución completa. */
    fun save(onDone: () -> Unit) {
        if (_ops.value.isEmpty()) { onDone(); return }
        _saving.value = true
        viewModelScope.launch {
            try {
                val p = store.getPage(pageId) ?: error("La página ya no existe")
                val ops = _ops.value
                val result = withContext(Dispatchers.Default) {
                    val full = BitmapIo.decode(File(p.processedPath ?: p.originalPath), 0)
                    val mutable = if (full.isMutable) full else full.copy(Bitmap.Config.ARGB_8888, true).also { full.recycle() }
                    AnnotationRenderer.draw(mutable, ops) { image(it) }
                }
                if (ops.any { it is Annotation.Redact }) store.replaceWithRedacted(p, result)
                else store.replaceProcessed(p, result, annotated = true)
                result.recycle()
                onDone()
            } catch (e: Exception) {
                _message.value = "No se pudo guardar: ${e.message}"
            } finally {
                _saving.value = false
            }
        }
    }

    override fun onCleared() {
        _background.value?.recycle()
        imageCache.values.forEach { it?.recycle() }
    }
}
