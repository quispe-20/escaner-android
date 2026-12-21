package pe.ecop.escaner.engine.ocr

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class OcrBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class OcrWord(val text: String, val box: OcrBox, val confidence: Float)

data class OcrLine(val text: String, val box: OcrBox, val words: List<OcrWord>)

/** Resultado del OCR de una página, en píxeles de la imagen reconocida. */
data class OcrResult(
    val text: String,
    val lines: List<OcrLine>,
    val imageWidth: Int,
    val imageHeight: Int,
    val confidence: Float,
    val lang: String,
) {
    fun toJson(): String {
        val root = JSONObject()
        root.put("w", imageWidth); root.put("h", imageHeight)
        val ls = JSONArray()
        lines.forEach { l ->
            val lo = JSONObject()
            lo.put("t", l.text); lo.put("b", boxJson(l.box))
            val ws = JSONArray()
            l.words.forEach { w ->
                ws.put(JSONObject().put("t", w.text).put("b", boxJson(w.box)).put("c", w.confidence.toDouble()))
            }
            lo.put("w", ws)
            ls.put(lo)
        }
        root.put("l", ls)
        return root.toString()
    }

    companion object {
        private fun boxJson(b: OcrBox) = JSONArray().put(b.left).put(b.top).put(b.right).put(b.bottom)
        private fun box(a: JSONArray) = OcrBox(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3))

        /** Reconstruye las líneas guardadas (el texto completo viene aparte). */
        fun fromJson(text: String, json: String, lang: String, confidence: Float): OcrResult {
            val root = JSONObject(json)
            val ls = root.getJSONArray("l")
            val lines = (0 until ls.length()).map { i ->
                val lo = ls.getJSONObject(i)
                val ws = lo.getJSONArray("w")
                OcrLine(
                    text = lo.getString("t"),
                    box = box(lo.getJSONArray("b")),
                    words = (0 until ws.length()).map { j ->
                        val wo = ws.getJSONObject(j)
                        OcrWord(wo.getString("t"), box(wo.getJSONArray("b")), wo.optDouble("c", 0.0).toFloat())
                    },
                )
            }
            return OcrResult(text, lines, root.getInt("w"), root.getInt("h"), confidence, lang)
        }
    }
}

/**
 * OCR local con Tesseract 5 (modelos tessdata_fast incluidos en el APK).
 * Una instancia por hilo: [TessBaseAPI] no es seguro entre hilos.
 */
class OcrEngine(private val context: Context) {

    /** Idiomas incluidos en el APK. */
    val bundledLanguages = listOf("spa", "eng")

    private val dataDir: File by lazy { prepareData() }

    /** Copia los modelos de assets a almacenamiento interno la primera vez (Tesseract necesita rutas). */
    private fun prepareData(): File {
        val base = File(context.filesDir, "tesseract")
        val tess = File(base, "tessdata").apply { mkdirs() }
        val names = context.assets.list("tessdata").orEmpty().filter { it.endsWith(".traineddata") }
        for (name in names) {
            val out = File(tess, name)
            if (!out.exists() || out.length() == 0L) {
                val tmp = File(tess, "$name.tmp")
                context.assets.open("tessdata/$name").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                tmp.renameTo(out)
            }
        }
        return base
    }

    fun availableLanguages(): List<String> =
        File(dataDir, "tessdata").listFiles().orEmpty()
            .map { it.name.removeSuffix(".traineddata") }
            .filter { it != "osd" && !it.endsWith(".tmp") }
            .sorted()

    /**
     * Reconoce [bitmap]. [lang] admite combinaciones como "spa+eng".
     * [onProgress] recibe 0–100 cuando Tesseract lo informa.
     */
    fun recognize(bitmap: Bitmap, lang: String = "spa+eng", onProgress: (Int) -> Unit = {}): OcrResult {
        val api = TessBaseAPI { p -> onProgress(p.percent) }
        try {
            check(api.init(dataDir.absolutePath, lang)) { "No se pudo iniciar el OCR para «$lang»" }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setImage(bitmap)
            // getHOCRText hace el reconocimiento con avance; después el texto y los iteradores ya están listos.
            api.getHOCRText(0)
            val text = api.getUTF8Text().orEmpty()
            val confidence = api.meanConfidence() / 100f

            val words = ArrayList<OcrWord>()
            api.getResultIterator()?.let { it ->
                it.begin()
                do {
                    val t = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim().orEmpty()
                    if (t.isNotEmpty()) {
                        val r = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                        words += OcrWord(t, OcrBox(r.left, r.top, r.right, r.bottom),
                            it.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD) / 100f)
                    }
                } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                it.delete()
            }

            val lines = ArrayList<OcrLine>()
            api.getResultIterator()?.let { it ->
                it.begin()
                do {
                    val t = it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)?.trim().orEmpty()
                    if (t.isNotEmpty()) {
                        val r = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                        lines += OcrLine(t, OcrBox(r.left, r.top, r.right, r.bottom), emptyList())
                    }
                } while (it.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))
                it.delete()
            }

            // Cada palabra pertenece a la línea que contiene su centro.
            val assigned = lines.map { line ->
                val ws = words.filter { w ->
                    val cx = (w.box.left + w.box.right) / 2
                    val cy = (w.box.top + w.box.bottom) / 2
                    cx in line.box.left..line.box.right && cy in line.box.top..line.box.bottom
                }.sortedBy { it.box.left }
                line.copy(words = ws)
            }
            return OcrResult(text, assigned, bitmap.width, bitmap.height, confidence, lang)
        } finally {
            api.recycle()
        }
    }
}
