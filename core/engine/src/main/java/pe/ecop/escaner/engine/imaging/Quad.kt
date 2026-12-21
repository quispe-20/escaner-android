package pe.ecop.escaner.engine.imaging

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

data class Pt(val x: Float, val y: Float)

/**
 * Cuadrilátero del documento en píxeles de la imagen: superior izquierda, superior derecha,
 * inferior derecha, inferior izquierda.
 */
data class Quad(val tl: Pt, val tr: Pt, val br: Pt, val bl: Pt) {

    val points: List<Pt> get() = listOf(tl, tr, br, bl)

    fun scale(f: Float) = Quad(
        Pt(tl.x * f, tl.y * f), Pt(tr.x * f, tr.y * f), Pt(br.x * f, br.y * f), Pt(bl.x * f, bl.y * f),
    )

    fun scale(fx: Float, fy: Float) = Quad(
        Pt(tl.x * fx, tl.y * fy), Pt(tr.x * fx, tr.y * fy), Pt(br.x * fx, br.y * fy), Pt(bl.x * fx, bl.y * fy),
    )

    fun clamp(w: Int, h: Int) = Quad(c(tl, w, h), c(tr, w, h), c(br, w, h), c(bl, w, h))

    /** Ancho y alto del rectángulo de salida (promedio de lados opuestos, como hacen los escáneres). */
    fun outputSize(): Pair<Int, Int> {
        val w = max(dist(tl, tr), dist(bl, br))
        val h = max(dist(tl, bl), dist(tr, br))
        return w.toInt().coerceAtLeast(1) to h.toInt().coerceAtLeast(1)
    }

    /** Área por la fórmula del polígono (shoelace). */
    fun area(): Float {
        val p = points
        var s = 0f
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % p.size]
            s += a.x * b.y - b.x * a.y
        }
        return abs(s) / 2f
    }

    /** Desplazamiento máximo de una esquina respecto de otro cuadrilátero. */
    fun maxCornerDistance(o: Quad): Float =
        points.zip(o.points).maxOf { (a, b) -> dist(a, b) }

    fun serialize(): String = points.joinToString(",") { "${it.x},${it.y}" }

    fun isConvex(): Boolean {
        val p = points
        var sign = 0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % 4]; val c = p[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val s = if (cross > 0) 1 else if (cross < 0) -1 else 0
            if (s != 0) {
                if (sign == 0) sign = s else if (s != sign) return false
            }
        }
        return true
    }

    companion object {
        fun full(w: Int, h: Int) = Quad(Pt(0f, 0f), Pt(w.toFloat(), 0f), Pt(w.toFloat(), h.toFloat()), Pt(0f, h.toFloat()))

        /** Rectángulo con margen interior, para recortes manuales iniciales. */
        fun inset(w: Int, h: Int, frac: Float): Quad {
            val dx = w * frac; val dy = h * frac
            return Quad(Pt(dx, dy), Pt(w - dx, dy), Pt(w - dx, h - dy), Pt(dx, h - dy))
        }

        fun parse(s: String?): Quad? {
            val v = s?.split(",")?.mapNotNull { it.toFloatOrNull() } ?: return null
            if (v.size != 8) return null
            return Quad(Pt(v[0], v[1]), Pt(v[2], v[3]), Pt(v[4], v[5]), Pt(v[6], v[7]))
        }

        /** Ordena 4 puntos arbitrarios: tl (menor x+y), br (mayor x+y), tr (menor y−x), bl (mayor y−x). */
        fun order(pts: List<Pt>): Quad {
            require(pts.size == 4)
            val tl = pts.minBy { it.x + it.y }
            val br = pts.maxBy { it.x + it.y }
            val tr = pts.minBy { it.y - it.x }
            val bl = pts.maxBy { it.y - it.x }
            return Quad(tl, tr, br, bl)
        }

        fun dist(a: Pt, b: Pt): Float = hypot(a.x - b.x, a.y - b.y)

        private fun c(p: Pt, w: Int, h: Int) = Pt(p.x.coerceIn(0f, w.toFloat()), p.y.coerceIn(0f, h.toFloat()))
    }
}
