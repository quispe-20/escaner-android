package pe.ecop.escaner.scan

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.imaging.ScanFilter

/** Modos de escaneo. [id] se guarda en el documento. */
enum class ScanMode(val id: String, val label: String, val batch: Boolean) {
    SINGLE("documento", "Documento", false),
    BATCH("lote", "Lote", true),
    ID_CARD("dni", "DNI / tarjeta", true),
    PASSPORT("pasaporte", "Pasaporte", false),
    BOOK("libro", "Libro", true),
    WHITEBOARD("pizarra", "Pizarra", true),
    PHOTO("foto", "Foto", true),
}

/** Foto tomada o importada, pendiente de revisar. La imagen ya está orientada (sin EXIF). */
data class CapturedPage(
    val id: Long,
    val file: File,
    val width: Int,
    val height: Int,
    val quad: Quad?,
    val filter: ScanFilter,
    val rotation: Int = 0,
    val blurry: Boolean = false,
)

/**
 * Sesión de escaneo compartida entre la cámara y la pantalla de revisión.
 * Vive mientras el proceso exista; los archivos están en cache/escaneo.
 */
@Singleton
class ScanSession @Inject constructor(@ApplicationContext private val context: Context) {

    private val _pages = MutableStateFlow<List<CapturedPage>>(emptyList())
    val pages: StateFlow<List<CapturedPage>> = _pages.asStateFlow()

    var mode: ScanMode = ScanMode.SINGLE
    /** Documento al que se agregan las páginas (null = documento nuevo). */
    var targetDocumentId: Long? = null
    /** Carpeta donde se crea el documento nuevo. */
    var targetFolderId: Long? = null

    val dir: File get() = File(context.cacheDir, "escaneo").apply { mkdirs() }

    fun newFile(): File = File(dir, "cap_${System.currentTimeMillis()}_${System.nanoTime() % 10000}.jpg")

    fun add(page: CapturedPage) = _pages.update { it + page }

    fun replace(page: CapturedPage) = _pages.update { list -> list.map { if (it.id == page.id) page else it } }

    fun remove(id: Long) {
        _pages.value.firstOrNull { it.id == id }?.file?.delete()
        _pages.update { list -> list.filterNot { it.id == id } }
    }

    fun move(from: Int, to: Int) = _pages.update { list ->
        if (from !in list.indices || to !in list.indices) list
        else list.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Las páginas pasan al documento: se vacía la sesión sin borrar archivos (ya se movieron). */
    fun handOff(): List<CapturedPage> = _pages.value.also { _pages.value = emptyList() }

    fun clear() {
        _pages.value.forEach { it.file.delete() }
        _pages.value = emptyList()
        targetDocumentId = null
        targetFolderId = null
    }

    fun start(mode: ScanMode, documentId: Long? = null, folderId: Long? = null) {
        clear()
        this.mode = mode
        targetDocumentId = documentId
        targetFolderId = folderId
    }
}
