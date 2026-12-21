package pe.ecop.escaner.ui.annotate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File

/** Punto normalizado (0–1) respecto de la página. */
data class NPoint(val x: Float, val y: Float)

/** Rectángulo normalizado. */
data class NRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun normalized() = NRect(minOf(left, right), minOf(top, bottom), maxOf(left, right), maxOf(top, bottom))
    fun offset(dx: Float, dy: Float) = NRect(left + dx, top + dy, right + dx, bottom + dy)
    fun scaled(f: Float): NRect {
        val cx = (left + right) / 2; val cy = (top + bottom) / 2
        val hw = (right - left) / 2 * f; val hh = (bottom - top) / 2 * f
        return NRect(cx - hw, cy - hh, cx + hw, cy + hh)
    }
}

enum class Tool(val label: String) {
    PEN("Lápiz"), HIGHLIGHT("Resaltador"), RECT("Rectángulo"), LINE("Línea"),
    TEXT("Texto"), DATE("Fecha"), SIGNATURE("Firma o sello"), ERASE("Borrador inteligente"), REDACT("Ocultar (redactar)"),
}

/** Operaciones de anotación. Se dibujan sobre la imagen al guardar; ancho relativo al ancho de la página. */
sealed interface Annotation {
    data class Stroke(val points: List<NPoint>, val color: Int, val width: Float, val highlight: Boolean) : Annotation
    data class Shape(val rect: NRect, val color: Int, val width: Float, val line: Boolean) : Annotation
    data class Redact(val rect: NRect) : Annotation
    data class Text(val text: String, val at: NPoint, val size: Float, val color: Int) : Annotation
    data class Image(val file: File, val rect: NRect) : Annotation
    /** Zona a borrar rellenándola con el entorno (inpainting al guardar). */
    data class Erase(val points: List<NPoint>, val width: Float) : Annotation
}

object AnnotationRenderer {

    /**
     * Graba [ops] sobre [target] (mutable). Primero el borrado inteligente (inpainting) y luego el resto.
     * Devuelve el bitmap resultante (puede ser otro si hubo borrado).
     */
    fun draw(target: Bitmap, ops: List<Annotation>, images: (File) -> Bitmap?): Bitmap {
        var base = target
        val erases = ops.filterIsInstance<Annotation.Erase>()
        if (erases.isNotEmpty()) {
            val mask = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
            val mc = Canvas(mask)
            val w = base.width.toFloat(); val h = base.height.toFloat()
            erases.forEach { e ->
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = e.width * w; strokeCap = Paint.Cap.ROUND; color = android.graphics.Color.BLACK }
                val path = Path(); path.moveTo(e.points[0].x * w, e.points[0].y * h); e.points.drop(1).forEach { path.lineTo(it.x * w, it.y * h) }
                mc.drawPath(path, p)
            }
            val erased = pe.ecop.escaner.engine.imaging.SmartErase.apply(base, mask)
            mask.recycle(); base.recycle()
            base = erased
        }
        val c = Canvas(base)
        val w = base.width.toFloat(); val h = base.height.toFloat()
        ops.filterNot { it is Annotation.Erase }.forEach { op -> drawOne(c, w, h, op, images) }
        return base
    }

    fun drawOne(c: Canvas, w: Float, h: Float, op: Annotation, images: (File) -> Bitmap?) {
        when (op) {
            is Annotation.Stroke -> {
                if (op.points.size < 2) return
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = op.color; style = Paint.Style.STROKE; strokeWidth = op.width * w
                    strokeCap = if (op.highlight) Paint.Cap.SQUARE else Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    if (op.highlight) alpha = 90
                }
                val path = Path()
                path.moveTo(op.points[0].x * w, op.points[0].y * h)
                op.points.drop(1).forEach { path.lineTo(it.x * w, it.y * h) }
                c.drawPath(path, p)
            }
            is Annotation.Shape -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = op.color; style = Paint.Style.STROKE; strokeWidth = op.width * w }
                if (op.line) c.drawLine(op.rect.left * w, op.rect.top * h, op.rect.right * w, op.rect.bottom * h, p)
                else { val r = op.rect.normalized(); c.drawRect(r.left * w, r.top * h, r.right * w, r.bottom * h, p) }
            }
            is Annotation.Redact -> {
                val r = op.rect.normalized()
                c.drawRect(r.left * w, r.top * h, r.right * w, r.bottom * h, Paint().apply { color = android.graphics.Color.BLACK })
            }
            is Annotation.Text -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = op.color; textSize = op.size * w; typeface = Typeface.DEFAULT
                }
                op.text.split('\n').forEachIndexed { i, line ->
                    c.drawText(line, op.at.x * w, op.at.y * h + i * p.textSize * 1.2f, p)
                }
            }
            is Annotation.Erase -> {
                if (op.points.size < 2) return
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.argb(110, 233, 30, 99); style = Paint.Style.STROKE
                    strokeWidth = op.width * w; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                }
                val path = Path()
                path.moveTo(op.points[0].x * w, op.points[0].y * h)
                op.points.drop(1).forEach { path.lineTo(it.x * w, it.y * h) }
                c.drawPath(path, p)
            }
            is Annotation.Image -> {
                val b = images(op.file) ?: return
                val r = op.rect.normalized()
                c.drawBitmap(b, null, RectF(r.left * w, r.top * h, r.right * w, r.bottom * h), Paint(Paint.FILTER_BITMAP_FLAG))
            }
        }
    }
}
