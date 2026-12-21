package pe.ecop.escaner.engine.imaging

import android.graphics.Bitmap
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

object Perspective {

    /** Rectifica el cuadrilátero [quad] de [src] a un rectángulo. No recicla [src]. */
    fun warp(src: Bitmap, quad: Quad): Bitmap {
        OpenCv.ensure()
        val q = quad.clamp(src.width, src.height)
        val (w, h) = q.outputSize()
        val mSrc = Mat(); Utils.bitmapToMat(src, mSrc)
        val from = MatOfPoint2f(*q.points.map { Point(it.x.toDouble(), it.y.toDouble()) }.toTypedArray())
        val to = MatOfPoint2f(
            Point(0.0, 0.0), Point(w - 1.0, 0.0), Point(w - 1.0, h - 1.0), Point(0.0, h - 1.0),
        )
        val m = Imgproc.getPerspectiveTransform(from, to)
        val out = Mat()
        Imgproc.warpPerspective(mSrc, out, m, Size(w.toDouble(), h.toDouble()), Imgproc.INTER_CUBIC)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(out, bmp)
        mSrc.release(); from.release(); to.release(); m.release(); out.release()
        return bmp
    }
}
