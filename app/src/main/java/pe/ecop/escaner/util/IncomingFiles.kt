package pe.ecop.escaner.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.data.repository.PendingPage
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.engine.pdf.PdfTools
import pe.ecop.escaner.engine.util.BitmapIo
import pe.ecop.escaner.scan.CaptureProcessor
import pe.ecop.escaner.scan.ScanMode
import pe.ecop.escaner.scan.ScanSession

/** Destino al que debe navegar la interfaz tras recibir archivos de otra app. */
sealed interface NavRequest {
    data object Review : NavRequest
    data class Document(val id: Long) : NavRequest
    data object Scan : NavRequest
    data object Qr : NavRequest
    data class Tool(val id: String) : NavRequest
}

/** Imágenes y PDF recibidos con «Compartir» o «Abrir con». */
@Singleton
class IncomingFiles @Inject constructor(
    @ApplicationContext private val context: Context,
    private val session: ScanSession,
    private val processor: CaptureProcessor,
    private val store: DocumentStore,
) {
    private val _nav = MutableSharedFlow<NavRequest>(replay = 1, extraBufferCapacity = 1)
    val nav: SharedFlow<NavRequest> = _nav

    private val _working = MutableStateFlow<String?>(null)
    val working: StateFlow<String?> = _working.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun consumeError() { _error.value = null }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun consumeNav() { _nav.resetReplayCache() }

    @Suppress("DEPRECATION")
    private fun uris(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_STREAM)
        )
        Intent.ACTION_SEND_MULTIPLE ->
            (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()
        Intent.ACTION_VIEW -> listOfNotNull(intent.data)
        else -> emptyList()
    }

    /** Accesos directos del icono de la app (mantener pulsado). */
    suspend fun handleShortcut(action: String?): Boolean {
        val req = when (action) {
            ACTION_SCAN -> NavRequest.Scan
            ACTION_QR -> NavRequest.Qr
            ACTION_IMPORT -> NavRequest.Tool("imagenes_pdf")
            else -> return false
        }
        _nav.emit(req); return true
    }

    companion object {
        const val ACTION_SCAN = "pe.ecop.escaner.ESCANEAR"
        const val ACTION_QR = "pe.ecop.escaner.QR"
        const val ACTION_IMPORT = "pe.ecop.escaner.IMPORTAR"
    }

    /** Devuelve true si el intent traía archivos. */
    suspend fun handle(intent: Intent): Boolean {
        val list = uris(intent)
        if (list.isEmpty()) return false
        val mime = intent.type ?: context.contentResolver.getType(list.first()) ?: ""
        try {
            if (mime == "application/pdf") {
                _working.value = "Importando PDF…"
                val id = importPdf(list.first())
                _nav.emit(NavRequest.Document(id))
            } else {
                _working.value = "Preparando imágenes…"
                session.start(ScanMode.BATCH)
                list.forEach { u -> runCatching { session.add(processor.fromUri(u, ScanMode.BATCH)) } }
                if (session.pages.value.isEmpty()) error("No se pudo leer ninguna imagen")
                _nav.emit(NavRequest.Review)
            }
        } catch (e: Exception) {
            _error.value = e.message ?: "No se pudo importar"
        } finally {
            _working.value = null
        }
        return true
    }

    private suspend fun importPdf(uri: Uri): Long = withContext(Dispatchers.IO) {
        val tmp = File(context.cacheDir, "entrante_${System.nanoTime()}.pdf")
        context.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { i.copyTo(it) } } ?: error("No se pudo leer el PDF")
        val pending = ArrayList<PendingPage>()
        try {
            PdfTools.renderPages(tmp, 200) { i, t, bmp ->
                _working.value = "Importando página ${i + 1} de $t"
                val f = File(context.cacheDir, "entrante_${System.nanoTime()}.jpg")
                BitmapIo.saveJpeg(bmp, f, 93); bmp.recycle()
                pending += PendingPage(f, null, ScanFilter.ORIGINAL)
            }
        } finally { tmp.delete() }
        store.createDocument("PDF importado", null, "pdf", pending)
    }
}
