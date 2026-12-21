package pe.ecop.escaner.ui.tools

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.data.repository.PendingPage
import pe.ecop.escaner.engine.ocr.OcrEngine
import pe.ecop.escaner.engine.pdf.PdfOptions
import pe.ecop.escaner.engine.pdf.PdfQuality
import pe.ecop.escaner.engine.pdf.PdfTools
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.engine.util.BitmapIo
import pe.ecop.escaner.ui.document.Busy
import pe.ecop.escaner.util.Exporter

/** Herramientas disponibles. [multi] = admite varios archivos de entrada. */
enum class PdfTool(val id: String, val title: String, val description: String, val multi: Boolean = false, val images: Boolean = false, val mime: String = "application/pdf") {
    MERGE("combinar", "Combinar PDF", "Une varios PDF en uno, en el orden elegido.", multi = true),
    SPLIT("dividir", "Dividir PDF", "Separa un PDF en archivos de N páginas."),
    EXTRACT("extraer", "Extraer páginas", "Crea un PDF solo con las páginas indicadas."),
    DELETE("eliminar", "Eliminar páginas", "Quita páginas de un PDF."),
    REORDER("reordenar", "Reordenar páginas", "Cambia el orden de las páginas (ejemplo: 3,1,2)."),
    ROTATE("rotar", "Rotar páginas", "Gira todas o algunas páginas."),
    COMPRESS("comprimir", "Comprimir PDF", "Reduce el tamaño recomprimiendo las imágenes."),
    PROTECT("proteger", "Proteger con contraseña", "Cifra el PDF con AES de 256 bits."),
    UNLOCK("desproteger", "Quitar contraseña", "Requiere la contraseña actual del PDF."),
    DECORATE("numerar", "Numerar y marca de agua", "Agrega numeración, encabezado, pie o marca de agua."),
    TO_IMAGES("pdf_imagenes", "PDF a imágenes", "Convierte cada página en una imagen JPG."),
    IMPORT_PDF("importar_pdf", "Importar PDF a la biblioteca", "Para editar, aplicar OCR o convertir a Word, Excel o TXT."),
    IMAGES_TO_PDF("imagenes_pdf", "Imágenes a PDF", "Crea un documento con fotos de la galería (JPG, PNG, WEBP).", multi = true, images = true),
    OCR_IMAGE("ocr_imagen", "Texto de una imagen (OCR)", "Reconoce el texto de una foto sin guardarla.", images = true),
    LONG_IMAGE("imagen_larga", "Unir imágenes en una larga", "Une fotos o capturas una debajo de otra.", multi = true, images = true),
    PDF_LONG("pdf_imagen_larga", "PDF a imagen larga", "Convierte todas las páginas en una sola imagen vertical."),
    TEXT_TO_PDF("texto_pdf", "Texto o Markdown a PDF", "Convierte archivos .txt o .md en un PDF A4.", multi = true, mime = "text/*"),
    IMPORT_ZIP("importar_zip", "Importar ZIP", "Crea documentos con las imágenes y PDF de un archivo ZIP.", mime = "application/zip"),
    COUNT("contar", "Contar objetos", "Cuenta objetos separados en una foto (aproximado: tubos, varillas, cajas).", images = true),
}

data class ToolResult(val files: List<File>, val mime: String, val summary: String)

@HiltViewModel
class PdfToolsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val store: DocumentStore,
    val exporter: Exporter,
) : ViewModel() {

    val tool: PdfTool = PdfTool.entries.first { it.id == savedState.get<String>("tool") }

    private val _inputs = MutableStateFlow<List<Pair<File, String>>>(emptyList())
    /** Archivos copiados a caché con su nombre original. */
    val inputs: StateFlow<List<Pair<File, String>>> = _inputs.asStateFlow()

    private val _pageCount = MutableStateFlow(0)
    val pageCount: StateFlow<Int> = _pageCount.asStateFlow()

    private val _busy = MutableStateFlow<Busy?>(null)
    val busy: StateFlow<Busy?> = _busy.asStateFlow()

    private val _result = MutableStateFlow<ToolResult?>(null)
    val result: StateFlow<ToolResult?> = _result.asStateFlow()

    private val _ocrText = MutableStateFlow<String?>(null)
    val ocrText: StateFlow<String?> = _ocrText.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    // Parámetros
    val range = MutableStateFlow("")
    val chunk = MutableStateFlow("1")
    val degrees = MutableStateFlow(90)
    val password = MutableStateFlow("")
    val quality = MutableStateFlow(PdfQuality.MEDIUM)
    val options = MutableStateFlow(PdfOptions(pageNumbers = true, ocrLayer = false))

    private val work: File get() = File(context.cacheDir, "herramientas").apply { mkdirs() }

    fun consumeMessage() { _message.value = null }

    private fun displayName(uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "archivo"

    fun addInputs(uris: List<Uri>) = viewModelScope.launch {
        if (uris.isEmpty()) return@launch
        _busy.value = Busy("Leyendo archivos")
        try {
            val copied = withContext(Dispatchers.IO) {
                uris.map { u ->
                    val name = displayName(u)
                    val f = File(work, "${System.nanoTime()}_${name.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
                    context.contentResolver.openInputStream(u)?.use { i -> f.outputStream().use { i.copyTo(it) } }
                        ?: error("No se pudo leer $name")
                    f to name
                }
            }
            _inputs.value = if (tool.multi) _inputs.value + copied else copied.take(1)
            _result.value = null
            if (!tool.images && tool.mime == "application/pdf") {
                _pageCount.value = withContext(Dispatchers.IO) {
                    runCatching { PdfTools.info(context, _inputs.value.first().first).pages }.getOrDefault(0)
                }
            }
        } catch (e: Exception) {
            _message.value = e.message
        } finally {
            _busy.value = null
        }
    }

    fun removeInput(i: Int) { _inputs.value = _inputs.value.filterIndexed { k, _ -> k != i } }

    fun moveInput(i: Int, delta: Int) {
        val l = _inputs.value.toMutableList(); val j = i + delta
        if (j !in l.indices) return
        l.add(j, l.removeAt(i)); _inputs.value = l
    }

    /** «1-3,5» → índices desde 0. */
    private fun parse(text: String, total: Int, keepOrder: Boolean = false): List<Int> {
        require(text.isNotBlank()) { "Indica las páginas (ejemplo: 1-3, 5)" }
        val out = ArrayList<Int>()
        text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            val m = Regex("^(\\d+)(?:\\s*-\\s*(\\d+))?$").find(part) ?: throw IllegalArgumentException("«$part» no es válido")
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].ifEmpty { m.groupValues[1] }.toInt()
            require(a in 1..total && b in 1..total) { "El PDF tiene $total páginas" }
            if (a <= b) (a..b).forEach { out += it - 1 } else (a downTo b).forEach { out += it - 1 }
        }
        return if (keepOrder) out else out.distinct().sorted()
    }

    private fun outName(suffix: String, ext: String = "pdf"): File {
        val base = _inputs.value.firstOrNull()?.second?.substringBeforeLast('.') ?: "documento"
        return File(exporter.outDir, "${exporter.safeName(base)}_$suffix.$ext")
    }

    fun run(onOpenDocument: (Long) -> Unit) {
        val ins = _inputs.value
        if (ins.isEmpty()) { _message.value = "Elige un archivo primero"; return }
        _busy.value = Busy("Procesando")
        viewModelScope.launch {
            try {
                val src = ins.first().first
                val total = _pageCount.value
                val res: ToolResult? = withContext(Dispatchers.IO) {
                    when (tool) {
                        PdfTool.MERGE -> {
                            require(ins.size >= 2) { "Elige al menos dos PDF" }
                            val out = outName("combinado"); PdfTools.merge(context, ins.map { it.first }, out)
                            ToolResult(listOf(out), "application/pdf", "${ins.size} PDF combinados")
                        }
                        PdfTool.SPLIT -> {
                            val n = chunk.value.toIntOrNull()?.takeIf { it >= 1 } ?: throw IllegalArgumentException("Indica cuántas páginas por archivo")
                            val dir = File(exporter.outDir, "division_${System.currentTimeMillis()}")
                            val files = PdfTools.split(context, src, n, dir, exporter.safeName(ins.first().second.substringBeforeLast('.')))
                            ToolResult(files, "application/pdf", "${files.size} archivos creados")
                        }
                        PdfTool.EXTRACT -> {
                            val pages = parse(range.value, total)
                            val out = outName("extracto"); PdfTools.selectPages(context, src, pages, out)
                            ToolResult(listOf(out), "application/pdf", "${pages.size} página(s) extraída(s)")
                        }
                        PdfTool.DELETE -> {
                            val pages = parse(range.value, total).toSet()
                            val out = outName("editado"); PdfTools.deletePages(context, src, pages, out)
                            ToolResult(listOf(out), "application/pdf", "${pages.size} página(s) eliminada(s)")
                        }
                        PdfTool.REORDER -> {
                            val order = parse(range.value, total, keepOrder = true)
                            val out = outName("reordenado"); PdfTools.selectPages(context, src, order, out)
                            ToolResult(listOf(out), "application/pdf", "Nuevo orden: ${order.joinToString(",") { "${it + 1}" }}")
                        }
                        PdfTool.ROTATE -> {
                            val pages = if (range.value.isBlank()) emptySet() else parse(range.value, total).toSet()
                            val out = outName("rotado"); PdfTools.rotate(context, src, degrees.value, pages, out)
                            ToolResult(listOf(out), "application/pdf", "Páginas giradas ${degrees.value}°")
                        }
                        PdfTool.COMPRESS -> {
                            val before = src.length()
                            val out = outName("comprimido")
                            val after = PdfTools.compress(context, src, quality.value, out) { d, t -> _busy.value = Busy("Comprimiendo", d, t) }
                            val pct = if (before > 0) 100 - after * 100 / before else 0
                            ToolResult(listOf(out), "application/pdf",
                                "De ${pe.ecop.escaner.ui.common.Formats.size(before)} a ${pe.ecop.escaner.ui.common.Formats.size(after)} (${if (pct > 0) "−$pct %" else "sin reducción: el PDF ya estaba optimizado"})")
                        }
                        PdfTool.PROTECT -> {
                            val out = outName("protegido"); PdfTools.protect(context, src, password.value, out)
                            ToolResult(listOf(out), "application/pdf", "PDF cifrado con contraseña")
                        }
                        PdfTool.UNLOCK -> {
                            val out = outName("sin_clave"); PdfTools.unlock(context, src, password.value, out)
                            ToolResult(listOf(out), "application/pdf", "Contraseña eliminada")
                        }
                        PdfTool.DECORATE -> {
                            val out = outName("numerado"); PdfTools.decorate(context, src, options.value, out)
                            ToolResult(listOf(out), "application/pdf", "Listo")
                        }
                        PdfTool.TO_IMAGES -> {
                            val dir = File(exporter.outDir, "paginas_${System.currentTimeMillis()}").apply { mkdirs() }
                            val base = exporter.safeName(ins.first().second.substringBeforeLast('.'))
                            val files = ArrayList<File>()
                            PdfTools.renderPages(src, 170) { i, t, bmp ->
                                _busy.value = Busy("Convirtiendo", i + 1, t)
                                val f = File(dir, "${base}_${i + 1}.jpg"); BitmapIo.saveJpeg(bmp, f, 90); bmp.recycle(); files += f
                            }
                            ToolResult(files, "image/jpeg", "${files.size} imagen(es)")
                        }
                        PdfTool.IMPORT_PDF -> {
                            val pending = ArrayList<PendingPage>()
                            PdfTools.renderPages(src, 200) { i, t, bmp ->
                                _busy.value = Busy("Importando páginas", i + 1, t)
                                val f = File(work, "imp_${System.nanoTime()}.jpg"); BitmapIo.saveJpeg(bmp, f, 93); bmp.recycle()
                                pending += PendingPage(f, null, ScanFilter.ORIGINAL)
                            }
                            val id = store.createDocument(ins.first().second.substringBeforeLast('.'), null, "pdf", pending) { d, t -> _busy.value = Busy("Guardando", d, t) }
                            withContext(Dispatchers.Main) { onOpenDocument(id) }
                            null
                        }
                        PdfTool.IMAGES_TO_PDF -> {
                            val pending = ins.mapIndexed { i, (f, _) ->
                                _busy.value = Busy("Preparando imágenes", i + 1, ins.size)
                                val norm = File(work, "img_${System.nanoTime()}.jpg")
                                val b = BitmapIo.decode(f, 4000); BitmapIo.saveJpeg(b, norm, 93); b.recycle()
                                PendingPage(norm, null, ScanFilter.ORIGINAL)
                            }
                            val id = store.createDocument(null, null, "imagenes", pending) { d, t -> _busy.value = Busy("Guardando", d, t) }
                            withContext(Dispatchers.Main) { onOpenDocument(id) }
                            null
                        }
                        PdfTool.LONG_IMAGE -> {
                            val bmps = ins.map { BitmapIo.decode(it.first, 1600) }
                            val long = try { pe.ecop.escaner.engine.imaging.LongImage.join(bmps, 1400) } finally { bmps.forEach { it.recycle() } }
                            val out = outName("larga", "jpg"); BitmapIo.saveJpeg(long, out, 90); long.recycle()
                            ToolResult(listOf(out), "image/jpeg", "${ins.size} imágenes unidas")
                        }
                        PdfTool.PDF_LONG -> {
                            val bmps = ArrayList<android.graphics.Bitmap>()
                            PdfTools.renderPages(src, 110) { i, t, b -> _busy.value = Busy("Leyendo páginas", i + 1, t); bmps += BitmapIo.scaleDown(b, 1400) }
                            val long = try { pe.ecop.escaner.engine.imaging.LongImage.join(bmps, 1200, gap = 12) } finally { bmps.forEach { it.recycle() } }
                            val out = outName("larga", "jpg"); BitmapIo.saveJpeg(long, out, 88); long.recycle()
                            ToolResult(listOf(out), "image/jpeg", "${bmps.size} páginas en una imagen")
                        }
                        PdfTool.TEXT_TO_PDF -> {
                            val files = ins.map { (f, name) ->
                                val out = outName(exporter.safeName(name.substringBeforeLast('.')), "pdf")
                                pe.ecop.escaner.engine.export.TextToPdf.write(context, f.readText(), out, name.substringBeforeLast('.'))
                                out
                            }
                            ToolResult(files, "application/pdf", "${files.size} PDF creado(s)")
                        }
                        PdfTool.IMPORT_ZIP -> {
                            val dir = File(work, "zip_${System.nanoTime()}").apply { mkdirs() }
                            java.util.zip.ZipInputStream(src.inputStream()).use { z ->
                                var e = z.nextEntry
                                while (e != null) {
                                    val n = e.name.substringAfterLast('/')
                                    val ext = n.substringAfterLast('.', "").lowercase()
                                    if (!e.isDirectory && ext in setOf("jpg", "jpeg", "png", "webp", "pdf")) {
                                        File(dir, "${System.nanoTime()}_$n").outputStream().use { z.copyTo(it) }
                                    }
                                    e = z.nextEntry
                                }
                            }
                            val imgs = dir.listFiles().orEmpty().filter { it.extension.lowercase() != "pdf" }.sortedBy { it.name }
                            val pdfs = dir.listFiles().orEmpty().filter { it.extension.lowercase() == "pdf" }
                            require(imgs.isNotEmpty() || pdfs.isNotEmpty()) { "El ZIP no contiene imágenes ni PDF" }
                            var created = 0
                            if (imgs.isNotEmpty()) {
                                val pending = imgs.map { f ->
                                    val norm = File(work, "img_${System.nanoTime()}.jpg")
                                    val b = BitmapIo.decode(f, 4000); BitmapIo.saveJpeg(b, norm, 93); b.recycle()
                                    PendingPage(norm, null, ScanFilter.ORIGINAL)
                                }
                                store.createDocument(ins.first().second.substringBeforeLast('.'), null, "zip", pending) { d, t -> _busy.value = Busy("Importando imágenes", d, t) }
                                created++
                            }
                            pdfs.forEach { pdf ->
                                val pending = ArrayList<PendingPage>()
                                PdfTools.renderPages(pdf, 200) { i, t, bmp ->
                                    _busy.value = Busy("Importando ${pdf.name}", i + 1, t)
                                    val f = File(work, "imp_${System.nanoTime()}.jpg"); BitmapIo.saveJpeg(bmp, f, 93); bmp.recycle()
                                    pending += PendingPage(f, null, ScanFilter.ORIGINAL)
                                }
                                store.createDocument(pdf.name.substringAfter('_').substringBeforeLast('.'), null, "pdf", pending)
                                created++
                            }
                            dir.deleteRecursively()
                            ToolResult(emptyList(), "application/zip", "$created documento(s) creados en la biblioteca")
                        }
                        PdfTool.COUNT -> {
                            val bmp = BitmapIo.decode(src, 2000)
                            val r = try { pe.ecop.escaner.engine.imaging.ObjectCounter.count(bmp) } finally { bmp.recycle() }
                            val out = outName("conteo", "jpg"); BitmapIo.saveJpeg(r.marked, out, 90); r.marked.recycle()
                            ToolResult(listOf(out), "image/jpeg", "${r.count} objetos detectados (revisa la imagen marcada: el conteo es aproximado)")
                        }
                        PdfTool.OCR_IMAGE -> {
                            val bmp = BitmapIo.decode(src, 3000)
                            val text = try { OcrEngine(context).recognize(bmp) { p -> _busy.value = Busy("Reconociendo texto… $p %") }.text } finally { bmp.recycle() }
                            _ocrText.value = text.ifBlank { "(No se encontró texto)" }
                            null
                        }
                    }
                }
                _result.value = res
            } catch (e: Exception) {
                _message.value = e.message ?: "No se pudo completar la operación"
            } finally {
                _busy.value = null
            }
        }
    }

    fun saveTo(uri: Uri, file: File) = viewModelScope.launch {
        runCatching { exporter.copyTo(file, uri) }.onSuccess { _message.value = "Guardado" }.onFailure { _message.value = it.message }
    }

    fun saveToTree(uri: Uri, files: List<File>, mime: String) = viewModelScope.launch {
        runCatching { exporter.copyToTree(files, uri, mime) }.onSuccess { _message.value = "Se guardaron $it archivo(s)" }.onFailure { _message.value = it.message }
    }

    override fun onCleared() { work.listFiles()?.forEach { it.delete() } }
}
