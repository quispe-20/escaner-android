package pe.ecop.escaner.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.min
import pe.ecop.escaner.engine.imaging.Pt
import pe.ecop.escaner.engine.imaging.Quad

/**
 * Muestra [bitmap] y permite mover las 4 esquinas del recorte. [quad] está en píxeles de [bitmap].
 * Al arrastrar una esquina se muestra una lupa para ajustarla con precisión.
 */
@Composable
fun CropEditor(
    bitmap: Bitmap,
    quad: Quad,
    onQuadChange: (Quad) -> Unit,
    modifier: Modifier = Modifier,
) {
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val currentQuad by rememberUpdatedState(quad)
    val onChange by rememberUpdatedState(onQuadChange)
    var dragging by remember { mutableIntStateOf(-1) }
    val density = LocalDensity.current
    val accent = Color(0xFFE39B26)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val viewW = constraints.maxWidth.toFloat()
        val viewH = constraints.maxHeight.toFloat()
        val scale = min(viewW / bitmap.width, viewH / bitmap.height)
        val ox = (viewW - bitmap.width * scale) / 2
        val oy = (viewH - bitmap.height * scale) / 2
        val touchRadius = with(density) { 36f * this.density }

        fun toView(p: Pt) = Offset(ox + p.x * scale, oy + p.y * scale)
        fun toImage(o: Offset) = Pt(
            ((o.x - ox) / scale).coerceIn(0f, bitmap.width.toFloat()),
            ((o.y - oy) / scale).coerceIn(0f, bitmap.height.toFloat()),
        )

        Box(
            Modifier.fillMaxSize().pointerInput(bitmap, scale) {
                detectDragGestures(
                    onDragStart = { start ->
                        val pts = currentQuad.points.map { toView(it) }
                        val nearest = pts.indices.minBy { (pts[it] - start).getDistance() }
                        dragging = if ((pts[nearest] - start).getDistance() <= touchRadius * 1.6f) nearest else -1
                    },
                    onDragEnd = { dragging = -1 },
                    onDragCancel = { dragging = -1 },
                    onDrag = { change, amount ->
                        val i = dragging
                        if (i >= 0) {
                            change.consume()
                            val pts = currentQuad.points.toMutableList()
                            val v = toView(pts[i]) + amount
                            pts[i] = toImage(v)
                            onChange(Quad(pts[0], pts[1], pts[2], pts[3]))
                        }
                    },
                )
            }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawImage(
                    image,
                    dstOffset = IntOffset(ox.toInt(), oy.toInt()),
                    dstSize = IntSize((bitmap.width * scale).toInt(), (bitmap.height * scale).toInt()),
                )
                val pts = quad.points.map { toView(it) }
                // Oscurece lo que queda fuera del recorte.
                val outside = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(androidx.compose.ui.geometry.Rect(Offset(ox, oy), Size(bitmap.width * scale, bitmap.height * scale)))
                    moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close()
                }
                drawPath(outside, Color.Black.copy(alpha = 0.45f))
                val border = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                drawPath(border, accent, style = Stroke(width = 2.5f * density.density))
                pts.forEachIndexed { i, p ->
                    drawCircle(Color.White, radius = 11f * density.density, center = p)
                    drawCircle(accent, radius = 11f * density.density, center = p, style = Stroke(3f * density.density))
                    if (i == dragging) drawCircle(accent.copy(alpha = 0.3f), radius = touchRadius, center = p)
                }
                // Lupa: zona ampliada ×2,5 alrededor de la esquina que se arrastra.
                if (dragging >= 0) {
                    val p = quad.points[dragging]
                    val r = 60f * density.density
                    val zoom = 2.5f
                    val center = if (pts[dragging].y < size.height / 2) Offset(size.width - r - 16f, size.height - r - 16f) else Offset(r + 16f, r + 16f)
                    val srcHalf = (r / (scale * zoom)).toInt().coerceAtLeast(4)
                    val sx = (p.x.toInt() - srcHalf).coerceIn(0, (bitmap.width - 2 * srcHalf).coerceAtLeast(0))
                    val sy = (p.y.toInt() - srcHalf).coerceIn(0, (bitmap.height - 2 * srcHalf).coerceAtLeast(0))
                    val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
                    drawContext.canvas.save()
                    drawContext.canvas.clipPath(clip)
                    drawImage(
                        image,
                        srcOffset = IntOffset(sx, sy),
                        srcSize = IntSize(min(2 * srcHalf, bitmap.width), min(2 * srcHalf, bitmap.height)),
                        dstOffset = IntOffset((center.x - r).toInt(), (center.y - r).toInt()),
                        dstSize = IntSize((2 * r).toInt(), (2 * r).toInt()),
                    )
                    drawContext.canvas.restore()
                    drawCircle(Color.White, radius = r, center = center, style = Stroke(3f * density.density))
                    drawLine(accent, center - Offset(12f, 0f), center + Offset(12f, 0f), strokeWidth = 2f)
                    drawLine(accent, center - Offset(0f, 12f), center + Offset(0f, 12f), strokeWidth = 2f)
                }
            }
        }
    }
}
