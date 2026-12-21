package pe.ecop.escaner.ui.annotate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import pe.ecop.escaner.engine.util.BitmapIo

/** Firmas y sellos propios guardados como PNG transparentes en almacenamiento interno. */
@Singleton
class SignatureStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val dir: File get() = File(context.filesDir, "firmas").apply { mkdirs() }

    private val _items = MutableStateFlow(list())
    val items: StateFlow<List<File>> = _items.asStateFlow()

    private fun list(): List<File> = dir.listFiles { f -> f.extension == "png" }.orEmpty().sortedByDescending { it.lastModified() }

    private fun refresh() { _items.value = list() }

    suspend fun save(bitmap: Bitmap, kind: String): File = withContext(Dispatchers.IO) {
        val trimmed = trim(bitmap)
        val f = File(dir, "${kind}_${System.currentTimeMillis()}.png")
        FileOutputStream(f).use { trimmed.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (trimmed !== bitmap) trimmed.recycle()
        refresh(); f
    }

    /**
     * Importa una foto de una firma o sello hecho en papel: el fondo claro se vuelve
     * transparente. [keepColor] conserva el color de la tinta (sellos).
     */
    suspend fun importImage(uri: Uri, keepColor: Boolean): File = withContext(Dispatchers.Default) {
        val src = BitmapIo.decodeStream({ context.contentResolver.openInputStream(uri) ?: error("No se pudo abrir la imagen") }, 1400)
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        src.recycle()
        val w = out.width; val h = out.height
        val px = IntArray(w * h)
        out.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val lum = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            px[i] = when {
                lum > 185 -> Color.TRANSPARENT
                keepColor -> Color.argb(((185 - lum) * 255 / 185).coerceIn(80, 255), Color.red(c), Color.green(c), Color.blue(c))
                else -> Color.argb(((185 - lum) * 255 / 120).coerceIn(60, 255), 20, 20, 60)
            }
        }
        out.setPixels(px, 0, w, 0, 0, w, h)
        save(out, if (keepColor) "sello" else "firma").also { out.recycle() }
    }

    fun delete(f: File) { f.delete(); refresh() }

    fun load(f: File): Bitmap? = BitmapFactory.decodeFile(f.absolutePath)

    /** Recorta los bordes transparentes. */
    private fun trim(b: Bitmap): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (Color.alpha(px[y * w + x]) > 10) {
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return b
        val pad = 8
        val l = (minX - pad).coerceAtLeast(0); val t = (minY - pad).coerceAtLeast(0)
        val r = (maxX + pad).coerceAtMost(w - 1); val btm = (maxY + pad).coerceAtMost(h - 1)
        return Bitmap.createBitmap(b, l, t, r - l + 1, btm - t + 1)
    }
}
