package pe.ecop.escaner.engine.imaging

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max

/**
 * Detección del documento: bordes (Canny) + contornos + aproximación poligonal.
 * Trabaja sobre una copia reducida (lado mayor [WORK_SIZE]) y devuelve coordenadas
 * en píxeles de la imagen recibida.
 */
object DocumentDetector {

    private const val WORK_SIZE = 640
    /** Área mínima del documento respecto de la imagen. */
    private const val MIN_AREA_FRACTION = 0.12

    fun detect(bitmap: Bitmap): Quad? {
        OpenCv.ensure()
        val src = Mat()
        Utils.bitmapToMat(bitmap, src)
        return try {
            detect(src)?.let { it.clamp(bitmap.width, bitmap.height) }
        } finally {
            src.release()
        }
    }

    /** [rgba] en RGBA o RGB. No se modifica. */
    fun detect(rgba: Mat): Quad? {
        val scale = WORK_SIZE.toDouble() / max(rgba.cols(), rgba.rows())
        val small = Mat()
        val f = if (scale < 1.0) scale else 1.0
        Imgproc.resize(rgba, small, Size(rgba.cols() * f, rgba.rows() * f), 0.0, 0.0, Imgproc.INTER_AREA)

        val gray = Mat()
        if (small.channels() == 4) Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGBA2GRAY)
        else Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGB2GRAY)
        small.release()

        val totalArea = gray.cols().toDouble() * gray.rows()
        // Dos intentos: bordes por Canny (fondos con textura) y umbral de Otsu (fondo oscuro liso).
        val candidates = listOfNotNull(byCanny(gray, totalArea), byThreshold(gray, totalArea))
        gray.release()

        val best = candidates.maxByOrNull { it.area() } ?: return null
        return best.scale((1.0 / f).toFloat())
    }

    private fun byCanny(gray: Mat, totalArea: Double): Quad? {
        val blur = Mat(); val edges = Mat()
        Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)
        // Umbrales automáticos alrededor de la mediana aproximada (media) de la imagen.
        val mean = Core.mean(blur).`val`[0]
        Imgproc.Canny(blur, edges, max(10.0, 0.66 * mean), max(30.0, 1.33 * mean))
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        Imgproc.dilate(edges, edges, kernel)
        kernel.release(); blur.release()
        val q = largestQuad(edges, totalArea)
        edges.release()
        return q
    }

    private fun byThreshold(gray: Mat, totalArea: Double): Quad? {
        val bin = Mat()
        Imgproc.GaussianBlur(gray, bin, Size(7.0, 7.0), 0.0)
        Imgproc.threshold(bin, bin, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        Imgproc.morphologyEx(bin, bin, Imgproc.MORPH_CLOSE, kernel)
        kernel.release()
        val q = largestQuad(bin, totalArea)
        bin.release()
        return q
    }

    private fun largestQuad(binary: Mat, totalArea: Double): Quad? {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        Imgproc.findContours(binary, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        hierarchy.release()
        var best: Quad? = null
        var bestArea = totalArea * MIN_AREA_FRACTION
        for (c in contours) {
            val area = Imgproc.contourArea(c)
            if (area < bestArea) { c.release(); continue }
            val c2f = MatOfPoint2f(*c.toArray())
            val peri = Imgproc.arcLength(c2f, true)
            val approx = MatOfPoint2f()
            Imgproc.approxPolyDP(c2f, approx, 0.02 * peri, true)
            val pts = approx.toArray()
            if (pts.size == 4) {
                val q = Quad.order(pts.map { Pt(it.x.toFloat(), it.y.toFloat()) })
                if (q.isConvex() && q.area() >= bestArea) {
                    best = q
                    bestArea = q.area().toDouble()
                }
            } else if (pts.size > 4) {
                // Contornos con esquinas redondeadas o dobladas: se usa el rectángulo mínimo.
                val rect = Imgproc.minAreaRect(c2f)
                if (area / (rect.size.area()) > 0.85 && rect.size.area() >= bestArea) {
                    val corners = arrayOfNulls<Point>(4)
                    rect.points(corners)
                    best = Quad.order(corners.filterNotNull().map { Pt(it.x.toFloat(), it.y.toFloat()) })
                    bestArea = rect.size.area()
                }
            }
            c2f.release(); approx.release(); c.release()
        }
        return best
    }

    /** Varianza del Laplaciano: valores bajos indican imagen borrosa. */
    fun sharpness(bitmap: Bitmap): Double {
        OpenCv.ensure()
        val src = Mat(); Utils.bitmapToMat(bitmap, src)
        val gray = Mat(); Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
        src.release()
        val small = Mat()
        val f = 800.0 / max(gray.cols(), gray.rows())
        if (f < 1) Imgproc.resize(gray, small, Size(gray.cols() * f, gray.rows() * f)) else gray.copyTo(small)
        gray.release()
        val lap = Mat()
        Imgproc.Laplacian(small, lap, CvType.CV_64F)
        val mean = org.opencv.core.MatOfDouble(); val std = org.opencv.core.MatOfDouble()
        Core.meanStdDev(lap, mean, std)
        val v = std.get(0, 0)[0]
        small.release(); lap.release(); mean.release(); std.release()
        return v * v
    }

    /** Por debajo de este valor se avisa que la foto parece borrosa. */
    const val BLUR_THRESHOLD = 60.0
}
