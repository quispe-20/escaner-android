package pe.ecop.escaner.engine.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Enderezado: estima la inclinación del texto y gira con ángulo libre. */
object Deskew {

    /**
     * Ángulo (grados, positivo = antihorario) que endereza el texto, entre −15° y 15°.
     * Agrupa la tinta en líneas (cierre horizontal) y promedia el ángulo de los renglones largos.
     */
    fun estimate(src: Bitmap): Float {
        OpenCv.ensure()
        val m = Mat(); Utils.bitmapToMat(src, m)
        val gray = Mat(); Imgproc.cvtColor(m, gray, Imgproc.COLOR_RGBA2GRAY); m.release()
        val f = 1200.0 / max(gray.cols(), gray.rows())
        if (f < 1) Imgproc.resize(gray, gray, Size(), f, f, Imgproc.INTER_AREA)
        val bin = Mat()
        Imgproc.adaptiveThreshold(gray, bin, 255.0, Imgproc.ADAPTIVE_THRESH_MEAN_C, Imgproc.THRESH_BINARY_INV, 25, 15.0)
        gray.release()
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(25.0, 3.0))
        Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_CLOSE, k); k.release()
        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(bin, contours, Mat(), Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        val width = bin.cols(); bin.release()
        var sum = 0.0; var weight = 0.0
        for (c in contours) {
            val r = Imgproc.minAreaRect(MatOfPoint2f(*c.toArray()))
            var w = r.size.width; var h = r.size.height; var a = r.angle
            if (w < h) { val t = w; w = h; h = t; a += 90.0 }
            while (a > 45) a -= 90.0
            while (a < -45) a += 90.0
            // Solo renglones: largos y finos.
            if (w > width * 0.15 && w > h * 5 && abs(a) <= 15) { sum += a * w; weight += w }
            c.release()
        }
        if (weight == 0.0) return 0f
        return (-(sum / weight)).toFloat().coerceIn(-15f, 15f)
    }

    /** Gira [degrees] (antihorario) rellenando con blanco y conservando el tamaño. */
    fun rotateFree(src: Bitmap, degrees: Float): Bitmap {
        if (abs(degrees) < 0.05f) return src.copy(Bitmap.Config.ARGB_8888, true)
        OpenCv.ensure()
        val m = Mat(); Utils.bitmapToMat(src, m)
        val center = Point(m.cols() / 2.0, m.rows() / 2.0)
        val rot = Imgproc.getRotationMatrix2D(center, degrees.toDouble(), 1.0)
        val out = Mat()
        Imgproc.warpAffine(m, out, rot, m.size(), Imgproc.INTER_CUBIC, Core.BORDER_CONSTANT, Scalar(255.0, 255.0, 255.0, 255.0))
        val bmp = Bitmap.createBitmap(out.cols(), out.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(out, bmp)
        m.release(); rot.release(); out.release()
        return bmp
    }
}

/** Borrado inteligente: rellena las zonas marcadas con el entorno (inpainting de OpenCV). */
object SmartErase {
    /** [mask]: bitmap del mismo tamaño; los píxeles no transparentes se borran. */
    fun apply(src: Bitmap, mask: Bitmap): Bitmap {
        OpenCv.ensure()
        val m = Mat(); Utils.bitmapToMat(src, m)
        val rgb = Mat(); Imgproc.cvtColor(m, rgb, Imgproc.COLOR_RGBA2RGB); m.release()
        val mk = Mat(); Utils.bitmapToMat(mask, mk)
        val ch = ArrayList<Mat>(); Core.split(mk, ch); mk.release()
        val alpha = ch[3]; ch.take(3).forEach { it.release() }
        Imgproc.threshold(alpha, alpha, 10.0, 255.0, Imgproc.THRESH_BINARY)
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        Imgproc.dilate(alpha, alpha, k); k.release()
        val out = Mat()
        Photo.inpaint(rgb, alpha, out, 5.0, Photo.INPAINT_TELEA)
        rgb.release(); alpha.release()
        val rgba = Mat(); Imgproc.cvtColor(out, rgba, Imgproc.COLOR_RGB2RGBA); out.release()
        val bmp = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(rgba, bmp); rgba.release()
        return bmp
    }
}

/** Une imágenes una debajo de otra con el mismo ancho (capturas largas, recibos, PDF en tira). */
object LongImage {
    fun join(images: List<Bitmap>, width: Int, gap: Int = 0): Bitmap {
        require(images.isNotEmpty())
        val heights = images.map { (it.height * width.toFloat() / it.width).roundToInt() }
        val total = heights.sum() + gap * (images.size - 1)
        require(total <= 60_000) { "La imagen sería demasiado larga (${total} px). Usa menos páginas o menor resolución." }
        val out = Bitmap.createBitmap(width, total, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        var y = 0f
        images.forEachIndexed { i, b ->
            c.drawBitmap(b, null, RectF(0f, y, width.toFloat(), y + heights[i]), p)
            y += heights[i] + gap
        }
        return out
    }
}

/** Conteo aproximado de objetos separados (tubos, varillas, cajas vistas de frente…). */
object ObjectCounter {
    data class Result(val count: Int, val marked: Bitmap)

    fun count(src: Bitmap, minAreaFraction: Double = 0.0004): Result {
        OpenCv.ensure()
        val m = Mat(); Utils.bitmapToMat(src, m)
        val gray = Mat(); Imgproc.cvtColor(m, gray, Imgproc.COLOR_RGBA2GRAY); m.release()
        Imgproc.GaussianBlur(gray, gray, Size(7.0, 7.0), 0.0)
        val bin = Mat()
        Imgproc.threshold(gray, bin, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        // Los objetos suelen ser la parte minoritaria: si el blanco domina, se invierte.
        if (Core.countNonZero(bin) > bin.total() / 2) Core.bitwise_not(bin, bin)
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
        Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_OPEN, k); k.release()
        // Separa objetos que se tocan con la transformada de distancia.
        val dist = Mat(); Imgproc.distanceTransform(bin, dist, Imgproc.DIST_L2, 5)
        val mm = Core.minMaxLoc(dist)
        val peaks = Mat(); Imgproc.threshold(dist, peaks, 0.45 * mm.maxVal, 255.0, Imgproc.THRESH_BINARY)
        peaks.convertTo(peaks, org.opencv.core.CvType.CV_8U)
        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(peaks, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
        val minArea = gray.total() * minAreaFraction * 0.1
        val kept = contours.filter { Imgproc.contourArea(it) >= minArea }
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(227, 155, 38) }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = max(18f, src.width / 60f); isFakeBoldText = true }
        kept.forEachIndexed { i, cnt ->
            val r = Imgproc.boundingRect(cnt)
            val cx = r.x + r.width / 2f; val cy = r.y + r.height / 2f
            c.drawCircle(cx, cy, txt.textSize * 0.8f, dot)
            c.drawText("${i + 1}", cx - txt.textSize / 2, cy + txt.textSize / 3, txt)
        }
        gray.release(); bin.release(); dist.release(); peaks.release()
        contours.forEach { it.release() }
        return Result(kept.size, out)
    }
}
