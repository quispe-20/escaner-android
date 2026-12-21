package pe.ecop.escaner.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import pe.ecop.escaner.engine.util.BitmapIo

/** Error con mensaje para el usuario. */
class PdfException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class PdfInfo(val pages: Int, val encrypted: Boolean, val title: String?)

/** Operaciones sobre PDF existentes. Todas escriben en un archivo nuevo; el original no se toca. */
object PdfTools {

    private fun load(context: Context, file: File, password: String? = null): PDDocument {
        PdfBuilder.init(context)
        return try {
            if (password.isNullOrEmpty()) PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
            else PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly())
        } catch (e: InvalidPasswordException) {
            throw PdfException(if (password.isNullOrEmpty()) "El PDF está protegido con contraseña." else "La contraseña no es correcta.", e)
        } catch (e: Exception) {
            throw PdfException("No se pudo abrir el PDF: ${e.message ?: "archivo dañado"}", e)
        }
    }

    fun info(context: Context, file: File, password: String? = null): PdfInfo =
        load(context, file, password).use { PdfInfo(it.numberOfPages, it.isEncrypted, it.documentInformation?.title) }

    fun isEncrypted(context: Context, file: File): Boolean = try {
        load(context, file).use { false }
    } catch (e: PdfException) {
        e.cause is InvalidPasswordException
    }

    fun merge(context: Context, inputs: List<File>, out: File) {
        PdfBuilder.init(context)
        require(inputs.size >= 2) { "Elige al menos dos PDF" }
        val util = PDFMergerUtility()
        inputs.forEach { util.addSource(it) }
        util.destinationFileName = out.absolutePath
        try {
            util.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        } catch (e: InvalidPasswordException) {
            throw PdfException("Uno de los PDF está protegido con contraseña. Quítala antes de combinar.", e)
        }
    }

    /** Nuevo PDF con las páginas [pages] (índices desde 0) en ese orden. Sirve para extraer y reordenar. */
    fun selectPages(context: Context, src: File, pages: List<Int>, out: File, password: String? = null) {
        load(context, src, password).use { doc ->
            require(pages.isNotEmpty()) { "No hay páginas seleccionadas" }
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { dst ->
                pages.forEach { i ->
                    require(i in 0 until doc.numberOfPages) { "Página ${i + 1} fuera de rango" }
                    dst.importPage(doc.getPage(i))
                }
                dst.save(out)
            }
        }
    }

    fun deletePages(context: Context, src: File, delete: Set<Int>, out: File) {
        val total = info(context, src).pages
        val keep = (0 until total).filterNot { it in delete }
        if (keep.isEmpty()) throw PdfException("No se pueden eliminar todas las páginas.")
        selectPages(context, src, keep, out)
    }

    /** Divide en archivos de [chunk] páginas. Devuelve los archivos creados en [outDir]. */
    fun split(context: Context, src: File, chunk: Int, outDir: File, baseName: String): List<File> {
        val total = info(context, src).pages
        outDir.mkdirs()
        return (0 until total step chunk).mapIndexed { n, start ->
            val end = minOf(start + chunk, total)
            val f = File(outDir, "${baseName}_${n + 1}.pdf")
            selectPages(context, src, (start until end).toList(), f)
            f
        }
    }

    /** Rota [pages] (vacío = todas) [degrees] grados a la derecha. */
    fun rotate(context: Context, src: File, degrees: Int, pages: Set<Int>, out: File) {
        load(context, src).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                if (pages.isEmpty() || i in pages) {
                    val p = doc.getPage(i)
                    p.rotation = ((p.rotation + degrees) % 360 + 360) % 360
                }
            }
            doc.save(out)
        }
    }

    fun protect(context: Context, src: File, password: String, out: File) {
        require(password.length >= 4) { "La contraseña debe tener al menos 4 caracteres" }
        load(context, src).use { doc ->
            PdfBuilder.protectIfNeeded(doc, password)
            doc.save(out)
        }
    }

    /** Quita la contraseña: requiere conocerla. */
    fun unlock(context: Context, src: File, password: String, out: File) {
        load(context, src, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(out)
        }
    }

    /** Numeración, marca de agua, encabezado y pie sobre un PDF existente. */
    fun decorate(context: Context, src: File, options: PdfOptions, out: File) {
        load(context, src).use { doc ->
            val total = doc.numberOfPages
            for (i in 0 until total) PdfBuilder.decorate(doc, doc.getPage(i), PDType1Font.HELVETICA, options, i + 1, total)
            PdfBuilder.protectIfNeeded(doc, options.password)
            doc.save(out)
        }
    }

    /**
     * Comprime volviendo a codificar las imágenes en JPEG con la calidad y resolución de [quality].
     * El texto y los vectores no cambian. Devuelve el tamaño final en bytes.
     */
    fun compress(context: Context, src: File, quality: PdfQuality, out: File, onProgress: (Int, Int) -> Unit = { _, _ -> }): Long {
        load(context, src).use { doc ->
            val total = doc.numberOfPages
            for (i in 0 until total) {
                val page = doc.getPage(i)
                val res = page.resources ?: continue
                val pageW = page.mediaBox.width
                for (name in res.xObjectNames.toList()) {
                    val xo = runCatching { res.getXObject(name) }.getOrNull()
                    if (xo !is PDImageXObject) continue
                    if (xo.width * xo.height < 200 * 200) continue
                    val bmp: Bitmap = runCatching { xo.image }.getOrNull() ?: continue
                    // Resolución objetivo suponiendo que la imagen ocupa el ancho de la página.
                    val targetW = (pageW / 72f * max(quality.dpi, 72)).roundToInt()
                    val scaled = if (quality.dpi > 0 && bmp.width > targetW) BitmapIo.scaleDown(bmp, (max(bmp.width, bmp.height) * targetW.toFloat() / bmp.width).roundToInt()) else bmp
                    val flat = flattenAlpha(scaled)
                    val jpeg = JPEGFactory.createFromImage(doc, flat, quality.jpeg / 100f)
                    res.put(name, jpeg)
                    if (flat !== scaled) flat.recycle()
                    scaled.recycle()
                }
                onProgress(i + 1, total)
            }
            doc.save(out)
        }
        return out.length()
    }

    private fun flattenAlpha(b: Bitmap): Bitmap {
        if (!b.hasAlpha()) return b
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(b, 0f, 0f, null)
        return out
    }

    /** Renderiza las páginas como imágenes con el motor del sistema. [dpi] típico: 150–200. */
    fun renderPages(
        file: File, dpi: Int, onPage: (index: Int, total: Int, bitmap: Bitmap) -> Unit,
    ) {
        val pfd = try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: Exception) {
            throw PdfException("No se pudo abrir el PDF.", e)
        }
        val renderer = try {
            PdfRenderer(pfd)
        } catch (e: SecurityException) {
            pfd.close(); throw PdfException("El PDF está protegido con contraseña. Quítala primero.", e)
        } catch (e: Exception) {
            pfd.close(); throw PdfException("El PDF está dañado o no es compatible.", e)
        }
        renderer.use { r ->
            for (i in 0 until r.pageCount) {
                r.openPage(i).use { page ->
                    val w = (page.width / 72f * dpi).roundToInt().coerceAtLeast(1)
                    val h = (page.height / 72f * dpi).roundToInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    onPage(i, r.pageCount, bmp)
                }
            }
        }
    }
}
