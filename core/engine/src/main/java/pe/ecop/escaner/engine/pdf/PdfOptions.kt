package pe.ecop.escaner.engine.pdf

/** Tamaños de papel en milímetros (ancho × alto en vertical). */
enum class PaperSize(val label: String, val widthMm: Float, val heightMm: Float) {
    A3("A3", 297f, 420f),
    A4("A4", 210f, 297f),
    A5("A5", 148f, 210f),
    A6("A6", 105f, 148f),
    LETTER("Carta", 215.9f, 279.4f),
    OFICIO("Oficio", 215.9f, 330.2f),
    LEGAL("Legal", 215.9f, 355.6f),
    ORIGINAL("Tamaño original", 0f, 0f),
    CUSTOM("Personalizado", 0f, 0f),
}

enum class Orientation(val label: String) { AUTO("Automática"), PORTRAIT("Vertical"), LANDSCAPE("Horizontal") }

/** Calidad de imagen dentro del PDF: calidad JPEG y resolución máxima. */
enum class PdfQuality(val label: String, val jpeg: Int, val dpi: Int) {
    LOW("Baja", 50, 100),
    MEDIUM("Media", 70, 150),
    HIGH("Alta", 85, 200),
    MAX("Máxima", 92, 300),
    LOSSLESS("Sin pérdida adicional", 100, 0),
}

data class PdfOptions(
    val paper: PaperSize = PaperSize.A4,
    val customWidthMm: Float = 210f,
    val customHeightMm: Float = 297f,
    val orientation: Orientation = Orientation.AUTO,
    val marginMm: Float = 0f,
    val quality: PdfQuality = PdfQuality.HIGH,
    /** Agrega texto invisible del OCR para que el PDF sea buscable y seleccionable. */
    val ocrLayer: Boolean = true,
    val password: String? = null,
    val watermark: String? = null,
    val pageNumbers: Boolean = false,
    val header: String? = null,
    val footer: String? = null,
    val title: String? = null,
)

internal const val MM_TO_PT = 72f / 25.4f
