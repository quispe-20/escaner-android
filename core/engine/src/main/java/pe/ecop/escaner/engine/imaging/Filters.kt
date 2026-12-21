package pe.ecop.escaner.engine.imaging

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max

/** Filtros de documento. El [id] se guarda en la base de datos: no cambiarlo. */
enum class ScanFilter(val id: String, val label: String) {
    ORIGINAL("original", "Original"),
    AUTO("auto", "Automático"),
    ENHANCED("color", "Color mejorado"),
    CLEAN("limpio", "Documento limpio"),
    BW("bn", "Blanco y negro"),
    BW_HIGH("bn_alto", "B/N alto contraste"),
    GRAY("gris", "Escala de grises"),
    INK_SAVER("ahorro", "Ahorro de tinta"),
    SHARP("nitido", "Texto nítido"),
    PHOTO("foto", "Fotografía"),
    WHITEBOARD("pizarra", "Pizarra");

    companion object {
        fun fromId(id: String?): ScanFilter = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

/** Ajustes manuales aplicados después del filtro. */
data class Adjustments(
    val brightness: Int = 0,
    val contrast: Float = 1f,
    /** 0 = gris, 1 = sin cambio, 2 = doble. */
    val saturation: Float = 1f,
    /** −50 (más frío/azul) a +50 (más cálido/amarillo). */
    val temperature: Int = 0,
    val denoise: Boolean = false,
) {
    val isIdentity: Boolean get() = brightness == 0 && contrast == 1f && saturation == 1f && temperature == 0 && !denoise
}

object Filters {

    /** Aplica [filter] y [adj] a [src] y devuelve un bitmap nuevo. No recicla [src]. */
    fun apply(src: Bitmap, filter: ScanFilter, adj: Adjustments = Adjustments()): Bitmap {
        if (filter == ScanFilter.ORIGINAL && adj.isIdentity) return src.copy(Bitmap.Config.ARGB_8888, true)
        OpenCv.ensure()
        val rgba = Mat(); Utils.bitmapToMat(src, rgba)
        val rgb = Mat(); Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        rgba.release()

        val out: Mat = when (filter) {
            ScanFilter.ORIGINAL -> rgb.clone()
            ScanFilter.AUTO -> auto(rgb)
            ScanFilter.ENHANCED -> enhanced(rgb, saturation = 1.35)
            ScanFilter.CLEAN -> clean(rgb)
            ScanFilter.BW -> bw(rgb, high = false)
            ScanFilter.BW_HIGH -> bw(rgb, high = true)
            ScanFilter.GRAY -> gray(rgb)
            ScanFilter.INK_SAVER -> inkSaver(rgb)
            ScanFilter.SHARP -> sharp(rgb)
            ScanFilter.PHOTO -> photo(rgb)
            ScanFilter.WHITEBOARD -> whiteboard(rgb)
        }
        rgb.release()

        if (adj.denoise) {
            // Reducción de ruido conservando bordes del texto (en color o gris según el filtro).
            val tmp = out.clone()
            Imgproc.bilateralFilter(tmp, out, 7, 40.0, 40.0)
            tmp.release()
        }
        if (adj.brightness != 0 || adj.contrast != 1f) {
            out.convertTo(out, -1, adj.contrast.toDouble(), adj.brightness.toDouble())
        }
        if (adj.saturation != 1f) saturate(out, adj.saturation.toDouble())
        if (adj.temperature != 0) {
            val ch = ArrayList<Mat>()
            Core.split(out, ch)
            val t = adj.temperature.toDouble()
            Core.add(ch[0], Scalar(t * 0.8), ch[0])      // rojo
            Core.subtract(ch[2], Scalar(t * 0.8), ch[2]) // azul
            Core.merge(ch, out)
            ch.forEach { it.release() }
        }
        val result = toBitmap(out)
        out.release()
        return result
    }

    // ---------- Bloques básicos ----------

    /**
     * Estima el fondo (papel) con un cierre morfológico y mediana a escala reducida,
     * y divide la imagen por él: elimina sombras e iluminación desigual sin tocar el texto.
     */
    private fun divideByBackground(channel: Mat): Mat {
        val f = 0.25
        val small = Mat()
        Imgproc.resize(channel, small, Size(), f, f, Imgproc.INTER_AREA)
        val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        Imgproc.morphologyEx(small, small, Imgproc.MORPH_CLOSE, k)
        k.release()
        Imgproc.medianBlur(small, small, 21)
        val bg = Mat()
        Imgproc.resize(small, bg, channel.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        small.release()
        val out = Mat()
        Core.divide(channel, bg, out, 255.0)
        bg.release()
        return out
    }

    private fun divideColor(rgb: Mat): Mat {
        val chans = ArrayList<Mat>()
        Core.split(rgb, chans)
        val divided = chans.map { c -> divideByBackground(c).also { c.release() } }
        val out = Mat()
        Core.merge(divided, out)
        divided.forEach { it.release() }
        return out
    }

    private fun toGray(rgb: Mat): Mat = Mat().also { Imgproc.cvtColor(rgb, it, Imgproc.COLOR_RGB2GRAY) }

    private fun grayToRgb(g: Mat): Mat = Mat().also { Imgproc.cvtColor(g, it, Imgproc.COLOR_GRAY2RGB) }

    private fun saturate(rgb: Mat, factor: Double) {
        val hsv = Mat()
        Imgproc.cvtColor(rgb, hsv, Imgproc.COLOR_RGB2HSV)
        val ch = ArrayList<Mat>()
        Core.split(hsv, ch)
        ch[1].convertTo(ch[1], -1, factor, 0.0)
        Core.merge(ch, hsv)
        ch.forEach { it.release() }
        Imgproc.cvtColor(hsv, rgb, Imgproc.COLOR_HSV2RGB)
        hsv.release()
    }

    /** Pone en blanco puro todo lo que sea más claro que [threshold] (fondo del papel). */
    private fun whitenBackground(rgb: Mat, threshold: Double) {
        val g = toGray(rgb)
        val mask = Mat()
        Imgproc.threshold(g, mask, threshold, 255.0, Imgproc.THRESH_BINARY)
        rgb.setTo(Scalar(255.0, 255.0, 255.0), mask)
        g.release(); mask.release()
    }

    // ---------- Filtros ----------

    private fun auto(rgb: Mat): Mat {
        val d = divideColor(rgb)
        d.convertTo(d, -1, 1.12, -14.0)
        whitenBackground(d, 235.0)
        return d
    }

    private fun enhanced(rgb: Mat, saturation: Double): Mat {
        val d = divideColor(rgb)
        d.convertTo(d, -1, 1.2, -24.0)
        saturate(d, saturation)
        return d
    }

    private fun clean(rgb: Mat): Mat {
        val d = divideColor(rgb)
        d.convertTo(d, -1, 1.15, -18.0)
        whitenBackground(d, 205.0)
        return d
    }

    private fun bw(rgb: Mat, high: Boolean): Mat {
        val g = toGray(rgb)
        val d = divideByBackground(g); g.release()
        val bin = Mat()
        if (high) {
            Imgproc.threshold(d, bin, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(2.0, 2.0))
            Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_OPEN, k) // quita puntos aislados del fondo
            k.release()
        } else {
            // Bloque proporcional al tamaño: mantiene trazos finos en fotos de alta resolución.
            var block = (max(d.cols(), d.rows()) / 60) or 1
            if (block < 15) block = 15
            Imgproc.adaptiveThreshold(d, bin, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, block, 12.0)
        }
        d.release()
        val out = grayToRgb(bin); bin.release()
        return out
    }

    private fun gray(rgb: Mat): Mat {
        val g = toGray(rgb)
        val d = divideByBackground(g); g.release()
        val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
        clahe.apply(d, d)
        val out = grayToRgb(d); d.release()
        return out
    }

    private fun inkSaver(rgb: Mat): Mat {
        val g = toGray(rgb)
        val d = divideByBackground(g); g.release()
        // Fondo a blanco y texto aclarado: 255 − (255 − v)·0,6
        val inv = Mat()
        Core.bitwise_not(d, inv)
        inv.convertTo(inv, -1, 0.6, 0.0)
        val light = Mat()
        Core.bitwise_not(inv, light)
        inv.release(); d.release()
        val mask = Mat()
        Imgproc.threshold(light, mask, 215.0, 255.0, Imgproc.THRESH_BINARY)
        light.setTo(Scalar(255.0), mask); mask.release()
        val out = grayToRgb(light); light.release()
        return out
    }

    private fun sharp(rgb: Mat): Mat {
        val g = toGray(rgb)
        val d = divideByBackground(g); g.release()
        val blur = Mat()
        Imgproc.GaussianBlur(d, blur, Size(0.0, 0.0), 3.0)
        val sharp = Mat()
        Core.addWeighted(d, 1.8, blur, -0.8, 0.0, sharp)
        blur.release(); d.release()
        sharp.convertTo(sharp, -1, 1.25, -40.0)
        val out = grayToRgb(sharp); sharp.release()
        whitenBackground(out, 230.0)
        return out
    }

    /** Balance de blancos «mundo gris» + contraste suave; sin binarizar. */
    private fun photo(rgb: Mat): Mat {
        val mean = Core.mean(rgb).`val`
        val avg = (mean[0] + mean[1] + mean[2]) / 3.0
        val ch = ArrayList<Mat>()
        Core.split(rgb, ch)
        for (i in 0..2) {
            val gain = if (mean[i] > 1.0) (avg / mean[i]).coerceIn(0.7, 1.4) else 1.0
            ch[i].convertTo(ch[i], -1, gain, 0.0)
        }
        val out = Mat()
        Core.merge(ch, out)
        ch.forEach { it.release() }
        out.convertTo(out, -1, 1.08, -6.0)
        saturate(out, 1.1)
        return out
    }

    private fun whiteboard(rgb: Mat): Mat {
        val d = divideColor(rgb)
        d.convertTo(d, -1, 1.3, -50.0)
        saturate(d, 1.6)
        whitenBackground(d, 200.0)
        return d
    }

    private fun toBitmap(rgb: Mat): Bitmap {
        val rgba = Mat()
        if (rgb.channels() == 3) Imgproc.cvtColor(rgb, rgba, Imgproc.COLOR_RGB2RGBA) else rgb.copyTo(rgba)
        if (rgba.type() != CvType.CV_8UC4) rgba.convertTo(rgba, CvType.CV_8UC4)
        val bmp = Bitmap.createBitmap(rgba.cols(), rgba.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(rgba, bmp)
        rgba.release()
        return bmp
    }
}
