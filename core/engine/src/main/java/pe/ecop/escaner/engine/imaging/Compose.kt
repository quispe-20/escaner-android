package pe.ecop.escaner.engine.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import kotlin.math.roundToInt

/** Composición de páginas para modos especiales (DNI, pasaporte, libro). */
object Compose {

    private const val DPI = 300f
    private fun mm(v: Float) = (v / 25.4f * DPI).roundToInt()

    /** Tamaños reales de documentos de identidad (ISO/IEC 7810). */
    enum class IdFormat(val widthMm: Float, val heightMm: Float, val label: String) {
        ID1(85.6f, 53.98f, "DNI / tarjeta"),
        ID3(125f, 88f, "Pasaporte"),
    }

    /**
     * Coloca anverso y reverso en una hoja A4 a tamaño real (300 ppp), uno encima del otro,
     * listos para imprimir una copia 1:1.
     */
    fun idCardOnA4(front: Bitmap, back: Bitmap?, format: IdFormat = IdFormat.ID1): Bitmap {
        val pageW = mm(210f); val pageH = mm(297f)
        val page = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
        val c = Canvas(page)
        c.drawColor(Color.WHITE)
        val w = mm(format.widthMm).toFloat()
        val h = mm(format.heightMm).toFloat()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val left = (pageW - w) / 2
        val slots = if (back == null) listOf(pageH * 0.18f) else listOf(pageH * 0.15f, pageH * 0.15f + h + mm(25f))
        listOfNotNull(front, back).forEachIndexed { i, bmp ->
            // Las tarjetas se guardan en horizontal aunque la foto se haya tomado en vertical.
            val src = if (bmp.height > bmp.width) rotated(bmp) else bmp
            c.drawBitmap(src, null, RectF(left, slots[i], left + w, slots[i] + h), paint)
            if (src !== bmp) src.recycle()
        }
        return page
    }

    private fun rotated(b: Bitmap): Bitmap {
        val m = android.graphics.Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    /**
     * Separa las dos páginas de un libro abierto. Busca el lomo como la columna más oscura
     * en la franja central (40 % del ancho); si no la encuentra, corta al centro.
     */
    fun splitBook(src: Bitmap): Pair<Bitmap, Bitmap> {
        OpenCv.ensure()
        val m = Mat(); Utils.bitmapToMat(src, m)
        val gray = Mat(); Imgproc.cvtColor(m, gray, Imgproc.COLOR_RGBA2GRAY); m.release()
        val cols = Mat()
        Core.reduce(gray, cols, 0, Core.REDUCE_AVG, org.opencv.core.CvType.CV_32F)
        gray.release()
        val w = src.width
        val from = (w * 0.3).toInt(); val to = (w * 0.7).toInt()
        var best = w / 2; var bestVal = Double.MAX_VALUE
        for (x in from until to) {
            val v = cols.get(0, x)[0]
            if (v < bestVal) { bestVal = v; best = x }
        }
        cols.release()
        val left = Bitmap.createBitmap(src, 0, 0, best, src.height)
        val right = Bitmap.createBitmap(src, best, 0, w - best, src.height)
        return left to right
    }

    /** Aclara la sombra del lomo: divide por el fondo (como el filtro automático) y blanquea. */
    fun removeSpineShadow(src: Bitmap): Bitmap = Filters.apply(src, ScanFilter.CLEAN)
}
