package pe.ecop.escaner.ui.scan

import android.graphics.Bitmap
import android.net.Uri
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.engine.imaging.DocumentDetector
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.scan.CaptureProcessor
import pe.ecop.escaner.scan.CapturedPage
import pe.ecop.escaner.scan.ScanMode
import pe.ecop.escaner.scan.ScanSession

/** Cuadrilátero detectado en vivo, en coordenadas normalizadas (0–1) del cuadro vertical. */
data class LiveDetection(val quad: Quad?, val frameW: Int, val frameH: Int)

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val session: ScanSession,
    private val processor: CaptureProcessor,
    private val prefs: DataStoreSettingsRepository,
) : ViewModel() {

    val pages: StateFlow<List<CapturedPage>> = session.pages

    private val _mode = MutableStateFlow(session.mode)
    val mode: StateFlow<ScanMode> = _mode.asStateFlow()

    val autoCaptureDefault: StateFlow<Boolean> =
        prefs.settings.map { it.autoCapture }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _autoCapture = MutableStateFlow<Boolean?>(null)
    val autoCapture: StateFlow<Boolean?> = _autoCapture.asStateFlow()

    private val _detection = MutableStateFlow(LiveDetection(null, 1, 1))
    val detection: StateFlow<LiveDetection> = _detection.asStateFlow()

    /** 0–1: cuánto falta para el disparo automático (anillo de progreso). */
    private val _stability = MutableStateFlow(0f)
    val stability: StateFlow<Float> = _stability.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var stableFrames = 0
    private var lastQuad: Quad? = null
    private var lastAutoShot = 0L

    val isAddingToDocument: Boolean get() = session.targetDocumentId != null

    fun setMode(m: ScanMode) {
        session.mode = m
        _mode.value = m
    }

    fun toggleAutoCapture() {
        _autoCapture.value = !(_autoCapture.value ?: autoCaptureDefault.value)
    }

    fun autoCaptureOn(): Boolean = (_autoCapture.value ?: autoCaptureDefault.value) && _mode.value != ScanMode.PHOTO

    fun consumeMessage() { _message.value = null }

    /**
     * Analiza un cuadro de la vista previa ya rotado a vertical. Devuelve true cuando
     * el documento lleva quieto lo suficiente para el disparo automático.
     */
    fun onFrame(frame: Bitmap): Boolean {
        val q = runCatching { DocumentDetector.detect(frame) }.getOrNull()
        val w = frame.width; val h = frame.height
        val norm = q?.scale(1f / w, 1f / h)
        _detection.value = LiveDetection(norm, w, h)
        if (norm == null || norm.area() < 0.15f) {
            stableFrames = 0; _stability.value = 0f; lastQuad = norm
            return false
        }
        val prev = lastQuad
        stableFrames = if (prev != null && norm.maxCornerDistance(prev) < 0.025f) stableFrames + 1 else 0
        lastQuad = norm
        val needed = 10
        _stability.value = (stableFrames.toFloat() / needed).coerceAtMost(1f)
        val now = System.currentTimeMillis()
        if (autoCaptureOn() && !_busy.value && stableFrames >= needed && now - lastAutoShot > 2500) {
            lastAutoShot = now
            stableFrames = 0
            return true
        }
        return false
    }

    fun newCaptureFile(): File = session.newFile()

    /** La cámara guardó [raw]; se procesa en segundo plano. Devuelve true si hay que pasar a revisión. */
    fun onCaptured(raw: File, onReady: (goReview: Boolean) -> Unit) {
        _busy.value = true
        viewModelScope.launch {
            try {
                val page = processor.fromCamera(raw, _mode.value)
                session.add(page)
                if (page.blurry) _message.value = "La foto parece borrosa. Puedes repetirla en la revisión."
                val m = _mode.value
                val count = session.pages.value.size
                val goReview = when {
                    !m.batch -> true
                    m == ScanMode.ID_CARD && count >= 2 -> true
                    else -> false
                }
                onReady(goReview)
            } catch (e: Exception) {
                _message.value = "No se pudo procesar la foto: ${e.message}"
            } finally {
                _busy.value = false
            }
        }
    }

    fun onCaptureError(msg: String) { _message.value = "Error de cámara: $msg"; _busy.value = false }

    fun setBusy(b: Boolean) { _busy.value = b }

    fun importFromGallery(uris: List<Uri>, onDone: () -> Unit) {
        if (uris.isEmpty()) return
        _busy.value = true
        viewModelScope.launch {
            var ok = 0
            uris.forEach { u ->
                runCatching { session.add(processor.fromUri(u, _mode.value)) }
                    .onSuccess { ok++ }
            }
            _busy.value = false
            if (ok < uris.size) _message.value = "${uris.size - ok} imagen(es) no se pudieron leer."
            if (ok > 0) withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun hint(): String = when (_mode.value) {
        ScanMode.ID_CARD -> if (pages.value.isEmpty()) "Anverso del DNI o tarjeta" else "Ahora el reverso"
        ScanMode.PASSPORT -> "Página de datos del pasaporte"
        ScanMode.BOOK -> "Libro abierto: se separará en dos páginas"
        ScanMode.WHITEBOARD -> "Encuadra la pizarra completa"
        ScanMode.PHOTO -> "Foto sin recorte"
        else -> if (autoCaptureOn()) "Mantén el documento quieto: se captura solo" else "Encuadra el documento"
    }
}
