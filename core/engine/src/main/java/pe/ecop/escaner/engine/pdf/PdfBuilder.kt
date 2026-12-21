package pe.ecop.escaner.engine.pdf

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import pe.ecop.escaner.engine.ocr.OcrResult
import pe.ecop.escaner.engine.util.BitmapIo

/** Una página a incluir: imagen procesada y, opcionalmente, su OCR. */
data class PdfPageInput(val image: File, val ocr: OcrResult?)

object PdfBuilder {

    @Volatile private var initialized = false

    fun init(context: Context) {
        if (!initialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            initialized = true
        }
    }

    /**
     * Crea el PDF en [out]. Cada imagen se carga, se reduce a la resolución pedida y se libera
     * antes de la siguiente, para soportar documentos de cientos de páginas.
     */
    fun build(
        context: Context,
        pages: List<PdfPageInput>,
        options: PdfOptions,
        out: File,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) {
        init(context)
        require(pages.isNotEmpty()) { "El documento no tiene páginas" }
        val font = PDType1Font.HELVETICA
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            options.title?.let { doc.documentInformation.title = it }
            doc.documentInformation.producer = "Escáner (app personal)"
            pages.forEachIndexed { index, input ->
                val (imgW, imgH) = BitmapIo.bounds(input.image)
                val box = pageBox(options, imgW, imgH)
                val page = PDPage(box)
                doc.addPage(page)

                val margin = options.marginMm * MM_TO_PT
                val areaW = box.width - 2 * margin
                val areaH = box.height - 2 * margin
                val scale = min(areaW / imgW, areaH / imgH)
                val drawW = imgW * scale
                val drawH = imgH * scale
                val x0 = margin + (areaW - drawW) / 2
                val y0 = margin + (areaH - drawH) / 2

                // Píxeles necesarios para la resolución elegida (0 = sin reducir).
                val maxSide = if (options.quality.dpi > 0) {
                    (maxOf(drawW, drawH) / 72f * options.quality.dpi).roundToInt()
                } else 0
                val bmp = BitmapIo.decode(input.image, maxSide)
                val image = if (options.quality == PdfQuality.LOSSLESS) {
                    LosslessFactory.createFromImage(doc, bmp)
                } else {
                    JPEGFactory.createFromImage(doc, bmp, options.quality.jpeg / 100f)
                }
                bmp.recycle()

                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(image, x0, y0, drawW, drawH)
                    if (options.ocrLayer && input.ocr != null) {
                        drawTextLayer(cs, font, input.ocr, x0, y0, drawW, drawH)
                    }
                }
                decorate(doc, page, font, options, index + 1, pages.size)
                onProgress(index + 1, pages.size)
            }
            protectIfNeeded(doc, options.password)
            out.parentFile?.mkdirs()
            doc.save(out)
        }
    }

    internal fun pageBox(options: PdfOptions, imgW: Int, imgH: Int): PDRectangle {
        val landscapeImage = imgW > imgH
        val (wMm, hMm) = when (options.paper) {
            PaperSize.ORIGINAL -> {
                // Sin tamaño físico conocido: se conserva la proporción con el lado mayor de un A4.
                val longPt = 297f
                return if (landscapeImage) PDRectangle(longPt * MM_TO_PT, longPt * imgH / imgW * MM_TO_PT)
                else PDRectangle(longPt * imgW / imgH * MM_TO_PT, longPt * MM_TO_PT)
            }
            PaperSize.CUSTOM -> options.customWidthMm to options.customHeightMm
            else -> options.paper.widthMm to options.paper.heightMm
        }
        val landscape = when (options.orientation) {
            Orientation.AUTO -> landscapeImage
            Orientation.PORTRAIT -> false
            Orientation.LANDSCAPE -> true
        }
        val shortSide = min(wMm, hMm); val longSide = maxOf(wMm, hMm)
        return if (landscape) PDRectangle(longSide * MM_TO_PT, shortSide * MM_TO_PT)
        else PDRectangle(shortSide * MM_TO_PT, longSide * MM_TO_PT)
    }

    /** Texto invisible encima de cada palabra: el PDF se puede buscar y seleccionar. */
    private fun drawTextLayer(
        cs: PDPageContentStream, font: PDFont, ocr: OcrResult,
        x0: Float, y0: Float, drawW: Float, drawH: Float,
    ) {
        val sx = drawW / ocr.imageWidth
        val sy = drawH / ocr.imageHeight
        cs.beginText()
        cs.setRenderingMode(RenderingMode.NEITHER)
        for (line in ocr.lines) {
            for (w in line.words) {
                val text = PdfText.encodable(font, w.text)
                if (text.isBlank()) continue
                val boxW = w.box.width * sx
                val boxH = w.box.height * sy
                if (boxW <= 0f || boxH <= 0f) continue
                val fontSize = boxH.coerceIn(1f, 200f)
                val textW = font.getStringWidth(text) / 1000f * fontSize
                if (textW <= 0f) continue
                cs.setFont(font, fontSize)
                cs.setHorizontalScaling(boxW / textW * 100f)
                val x = x0 + w.box.left * sx
                val y = y0 + drawH - w.box.bottom * sy + boxH * 0.15f
                cs.setTextMatrix(Matrix.getTranslateInstance(x, y))
                cs.showText(text)
            }
        }
        cs.endText()
    }

    /** Marca de agua, numeración, encabezado y pie, en una capa encima de la página. */
    internal fun decorate(doc: PDDocument, page: PDPage, font: PDFont, options: PdfOptions, number: Int, total: Int) {
        val wm = options.watermark?.takeIf { it.isNotBlank() }
        val header = options.header?.takeIf { it.isNotBlank() }
        val footer = options.footer?.takeIf { it.isNotBlank() }
        if (wm == null && header == null && footer == null && !options.pageNumbers) return
        val box = page.mediaBox
        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
            if (wm != null) {
                val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.18f }
                cs.saveGraphicsState()
                cs.setGraphicsStateParameters(gs)
                cs.setNonStrokingColor(0.4f, 0.4f, 0.4f)
                val text = PdfText.encodable(font, wm)
                val size = (min(box.width, box.height) / 10f).coerceIn(18f, 72f)
                val tw = font.getStringWidth(text) / 1000f * size
                val angle = Math.toRadians(35.0)
                val cx = box.width / 2; val cy = box.height / 2
                val m = Matrix.getRotateInstance(angle, cx, cy)
                m.translate(-tw / 2, -size / 3)
                cs.beginText()
                cs.setFont(font, size)
                cs.setTextMatrix(m)
                cs.showText(text)
                cs.endText()
                cs.restoreGraphicsState()
            }
            cs.setNonStrokingColor(0.25f, 0.25f, 0.25f)
            val small = 9f
            fun centered(text: String, y: Float) {
                val t = PdfText.encodable(font, text)
                val w = font.getStringWidth(t) / 1000f * small
                cs.beginText(); cs.setFont(font, small)
                cs.newLineAtOffset((box.width - w) / 2, y)
                cs.showText(t); cs.endText()
            }
            header?.let { centered(it, box.height - 20f) }
            val bottom = buildList {
                footer?.let { add(it) }
                if (options.pageNumbers) add("$number / $total")
            }.joinToString("   ·   ")
            if (bottom.isNotEmpty()) centered(bottom, 14f)
        }
    }

    internal fun protectIfNeeded(doc: PDDocument, password: String?) {
        if (password.isNullOrEmpty()) return
        val policy = StandardProtectionPolicy(password, password, AccessPermission())
        policy.encryptionKeyLength = 256
        doc.protect(policy)
    }

    /** Miniatura en blanco para documentos sin imágenes (no se usa para exportar). */
    fun blank(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(-1) }
}

/** Texto compatible con la fuente estándar Helvetica (WinAnsi): acentos y ñ sí; otros símbolos se omiten. */
object PdfText {
    private val cache = HashMap<Char, Boolean>()

    fun encodable(font: PDFont, s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) {
            if (c == '\n' || c == '\r' || c == '\t') { sb.append(' '); continue }
            val ok = synchronized(cache) {
                cache.getOrPut(c) { runCatching { font.encode(c.toString()); true }.getOrDefault(false) }
            }
            if (ok) sb.append(c)
        }
        return sb.toString()
    }
}
