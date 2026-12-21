package pe.ecop.escaner.ui.export

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.engine.pdf.PdfOptions
import pe.ecop.escaner.ui.document.Busy
import pe.ecop.escaner.util.ExportFormat
import pe.ecop.escaner.util.ExportRequest
import pe.ecop.escaner.util.Exporter

enum class ExportAction { SHARE, SAVE, PRINT }

/** Archivos listos y la acción que los pidió. */
data class ExportReady(val files: List<File>, val mime: String, val action: ExportAction)

data class ExportForm(
    val format: ExportFormat = ExportFormat.PDF,
    val fileName: String = "",
    val pdf: PdfOptions = PdfOptions(),
    val imageQuality: Int = 90,
    val imageMaxSide: Int = 0,
    val pageRange: String = "",
)

@HiltViewModel
class ExportViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val store: DocumentStore,
    val exporter: Exporter,
) : ViewModel() {

    val docId: Long = checkNotNull(savedState.get<Long>("docId"))
    val quick: Boolean = savedState.get<Boolean>("rapido") ?: false

    private val _form = MutableStateFlow(ExportForm())
    val form: StateFlow<ExportForm> = _form.asStateFlow()

    private val _pageCount = MutableStateFlow(0)
    val pageCount: StateFlow<Int> = _pageCount.asStateFlow()

    private val _busy = MutableStateFlow<Busy?>(null)
    val busy: StateFlow<Busy?> = _busy.asStateFlow()

    private val _ready = MutableStateFlow<ExportReady?>(null)
    val ready: StateFlow<ExportReady?> = _ready.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        viewModelScope.launch {
            val d = store.getDocument(docId)
            _pageCount.value = store.getPages(docId).size
            _form.update { it.copy(fileName = d?.title ?: "documento") }
            if (quick) run(ExportAction.SHARE)
        }
    }

    fun update(f: (ExportForm) -> ExportForm) = _form.update(f)
    fun updatePdf(f: (PdfOptions) -> PdfOptions) = _form.update { it.copy(pdf = f(it.pdf)) }
    fun consumeReady() { _ready.value = null }
    fun consumeMessage() { _message.value = null }

    /** «1-3, 5» → {0,1,2,4}. Vacío = todas. Devuelve null si el texto no es válido. */
    fun parseRange(text: String, total: Int): Set<Int>? {
        if (text.isBlank()) return emptySet()
        val out = HashSet<Int>()
        for (part in text.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
            val m = Regex("^(\\d+)(?:\\s*-\\s*(\\d+))?$").find(part) ?: return null
            val a = m.groupValues[1].toInt()
            val b = m.groupValues[2].ifEmpty { m.groupValues[1] }.toInt()
            if (a < 1 || b > total || a > b) return null
            (a..b).forEach { out += it - 1 }
        }
        return out
    }

    fun run(action: ExportAction) {
        if (_busy.value != null) return
        val f = _form.value
        val range = parseRange(f.pageRange, _pageCount.value)
        if (range == null) { _message.value = "Rango de páginas no válido (ejemplo: 1-3, 5)"; return }
        if (action == ExportAction.PRINT && f.format != ExportFormat.PDF) { _message.value = "Para imprimir elige el formato PDF"; return }
        val pwd = f.pdf.password
        if (f.format == ExportFormat.PDF && pwd != null && pwd.isNotEmpty() && pwd.length < 4) {
            _message.value = "La contraseña debe tener al menos 4 caracteres"; return
        }
        _busy.value = Busy("Preparando")
        viewModelScope.launch {
            try {
                val files = exporter.export(
                    ExportRequest(docId, f.format, f.fileName, f.pdf, f.imageQuality, f.imageMaxSide, range)
                ) { label, d, t -> _busy.value = Busy(label, d, t) }
                _ready.value = ExportReady(files, f.format.mime, action)
            } catch (e: Exception) {
                _message.value = "No se pudo exportar: ${e.message}"
            } finally {
                _busy.value = null
            }
        }
    }

    fun saveTo(uri: android.net.Uri, file: File) = viewModelScope.launch {
        runCatching { exporter.copyTo(file, uri) }
            .onSuccess { _message.value = "Guardado: ${file.name}" }
            .onFailure { _message.value = "No se pudo guardar: ${it.message}" }
    }

    fun saveToTree(uri: android.net.Uri, files: List<File>, mime: String) = viewModelScope.launch {
        runCatching { exporter.copyToTree(files, uri, mime) }
            .onSuccess { _message.value = "Se guardaron $it archivo(s)" }
            .onFailure { _message.value = "No se pudo guardar: ${it.message}" }
    }
}
