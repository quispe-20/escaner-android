package pe.ecop.escaner.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.repository.DocumentStore
import pe.ecop.escaner.engine.export.DocxWriter
import pe.ecop.escaner.engine.export.XlsxWriter
import pe.ecop.escaner.engine.export.ZipUtil
import pe.ecop.escaner.engine.pdf.PdfBuilder
import pe.ecop.escaner.engine.pdf.PdfOptions
import pe.ecop.escaner.engine.pdf.PdfPageInput
import pe.ecop.escaner.engine.util.BitmapIo

enum class ExportFormat(val label: String, val ext: String, val mime: String, val needsOcr: Boolean = false) {
    PDF("PDF", "pdf", "application/pdf"),
    JPG("JPG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    WEBP("WEBP", "webp", "image/webp"),
    ZIP("ZIP de imágenes", "zip", "application/zip"),
    LONG("Imagen larga (JPG)", "jpg", "image/jpeg"),
    PPTX("PowerPoint (PPTX)", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    TXT("Texto (TXT)", "txt", "text/plain", needsOcr = true),
    DOCX("Word (DOCX)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", needsOcr = true),
    XLSX("Excel (XLSX)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", needsOcr = true),
}

data class ExportRequest(
    val docId: Long,
    val format: ExportFormat,
    val fileName: String,
    val pdf: PdfOptions = PdfOptions(),
    /** Calidad JPEG/WEBP (1–100) y lado mayor máximo (0 = original) para formatos de imagen. */
    val imageQuality: Int = 90,
    val imageMaxSide: Int = 0,
    /** Índices de página (desde 0); vacío = todas. */
    val pages: Set<Int> = emptySet(),
)

/** Genera los archivos a exportar en cache/exportados y los comparte, guarda o imprime. */
@Singleton
class Exporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: DocumentStore,
) {
    val outDir: File get() = File(context.cacheDir, "exportados").apply { mkdirs() }

    fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(100).ifBlank { "documento" }

    /** Limpia exportaciones anteriores (se crean de nuevo cada vez). */
    fun cleanOld() { outDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.deleteRecursively() } }

    suspend fun export(req: ExportRequest, onProgress: (String, Int, Int) -> Unit): List<File> = withContext(Dispatchers.IO) {
        cleanOld()
        val doc = store.getDocument(req.docId) ?: error("El documento ya no existe")
        val all = store.getPages(req.docId)
        val pages = if (req.pages.isEmpty()) all else all.filterIndexed { i, _ -> i in req.pages }
        require(pages.isNotEmpty()) { "No hay páginas para exportar" }
        val base = safeName(req.fileName.ifBlank { doc.title })
        val dir = File(outDir, System.currentTimeMillis().toString()).apply { mkdirs() }

        if (req.format.needsOcr || (req.format == ExportFormat.PDF && req.pdf.ocrLayer)) {
            pages.forEachIndexed { i, p ->
                if (store.getOcrResult(p.id) == null) {
                    onProgress("Reconociendo texto", i + 1, pages.size)
                    runCatching { store.runOcr(p.id) }
                }
            }
        }

        when (req.format) {
            ExportFormat.PDF -> {
                val inputs = pages.map { PdfPageInput(File(it.processedPath ?: it.originalPath), if (req.pdf.ocrLayer) store.getOcrResult(it.id) else null) }
                val out = File(dir, "$base.pdf")
                PdfBuilder.build(context, inputs, req.pdf.copy(title = doc.title), out) { d, t -> onProgress("Creando PDF", d, t) }
                listOf(out)
            }
            ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP -> pages.mapIndexed { i, p ->
                onProgress("Exportando imágenes", i + 1, pages.size)
                writeImage(p.processedPath ?: p.originalPath, dir, if (pages.size == 1) base else "${base}_${i + 1}", req)
            }
            ExportFormat.ZIP -> {
                val imgs = pages.mapIndexed { i, p ->
                    onProgress("Preparando imágenes", i + 1, pages.size)
                    writeImage(p.processedPath ?: p.originalPath, File(dir, "img"), "${base}_${i + 1}", req.copy(format = ExportFormat.JPG))
                }
                val out = File(dir, "$base.zip")
                ZipUtil.zip(imgs, out)
                File(dir, "img").deleteRecursively()
                listOf(out)
            }
            ExportFormat.LONG -> {
                val width = if (req.imageMaxSide > 0) minOf(req.imageMaxSide, 1600) else 1400
                val bmps = pages.mapIndexed { i, p ->
                    onProgress("Uniendo páginas", i + 1, pages.size)
                    BitmapIo.decode(File(p.processedPath ?: p.originalPath), width)
                }
                val long = try { pe.ecop.escaner.engine.imaging.LongImage.join(bmps, width, gap = 12) } finally { bmps.forEach { it.recycle() } }
                val out = File(dir, "$base.jpg"); BitmapIo.saveJpeg(long, out, req.imageQuality.coerceAtMost(95)); long.recycle()
                listOf(out)
            }
            ExportFormat.PPTX -> {
                val imgs = pages.mapIndexed { i, p ->
                    onProgress("Preparando diapositivas", i + 1, pages.size)
                    writeImage(p.processedPath ?: p.originalPath, File(dir, "img"), "d_${i + 1}", req.copy(format = ExportFormat.JPG, imageMaxSide = if (req.imageMaxSide == 0) 2400 else req.imageMaxSide))
                }
                val out = File(dir, "$base.pptx")
                pe.ecop.escaner.engine.export.PptxWriter.write(imgs, out)
                File(dir, "img").deleteRecursively()
                listOf(out)
            }
            ExportFormat.TXT -> {
                val text = pages.mapIndexed { i, p ->
                    val t = store.getOcrResult(p.id)?.text?.trim().orEmpty()
                    if (pages.size > 1) "--- Página ${i + 1} ---\n$t" else t
                }.joinToString("\n\n")
                val out = File(dir, "$base.txt"); out.writeText(text, Charsets.UTF_8); listOf(out)
            }
            ExportFormat.DOCX -> {
                val out = File(dir, "$base.docx")
                DocxWriter.write(pages.map { store.getOcrResult(it.id) }, doc.title, out); listOf(out)
            }
            ExportFormat.XLSX -> {
                val out = File(dir, "$base.xlsx")
                XlsxWriter.write(pages.map { store.getOcrResult(it.id) }, out); listOf(out)
            }
        }
    }

    private fun writeImage(path: String, dir: File, name: String, req: ExportRequest): File {
        val (fmt, ext) = when (req.format) {
            ExportFormat.PNG -> Bitmap.CompressFormat.PNG to "png"
            ExportFormat.WEBP -> (if (req.imageQuality >= 100) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY) to "webp"
            else -> Bitmap.CompressFormat.JPEG to "jpg"
        }
        val out = File(dir, "$name.$ext")
        val src = File(path)
        if (fmt == Bitmap.CompressFormat.JPEG && req.imageMaxSide == 0 && req.imageQuality >= 92) {
            // Sin cambios: se copia el archivo tal cual (sin recomprimir).
            src.copyTo(out, overwrite = true)
        } else {
            val bmp = BitmapIo.decode(src, req.imageMaxSide)
            BitmapIo.save(bmp, out, fmt, req.imageQuality)
            bmp.recycle()
        }
        return out
    }

    // ---------------- Destinos ----------------

    fun uriFor(f: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.archivos", f)

    /** Intent para compartir (WhatsApp, correo, Bluetooth, Drive…). */
    fun shareIntent(files: List<File>, mime: String): Intent {
        val uris = files.map { uriFor(it) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = mime
        intent.clipData = ClipData.newRawUri(files.first().name, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(intent, "Compartir").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Copia un archivo a la ubicación elegida por el usuario (Storage Access Framework). */
    suspend fun copyTo(file: File, dest: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(dest, "w")?.use { o -> file.inputStream().use { it.copyTo(o) } }
            ?: error("No se pudo escribir en el destino")
    }

    /** Copia varios archivos a una carpeta elegida por el usuario. */
    suspend fun copyToTree(files: List<File>, tree: Uri, mime: String): Int = withContext(Dispatchers.IO) {
        val dir = DocumentFile.fromTreeUri(context, tree) ?: error("Carpeta no válida")
        files.count { f ->
            val doc = dir.createFile(mime, f.name) ?: return@count false
            context.contentResolver.openOutputStream(doc.uri)?.use { o -> f.inputStream().use { it.copyTo(o) } } != null
        }
    }

    fun print(activityContext: Context, pdf: File, jobName: String) {
        val pm = activityContext.getSystemService(Context.PRINT_SERVICE) as PrintManager
        pm.print(jobName, PdfPrintAdapter(pdf, jobName), PrintAttributes.Builder().build())
    }
}

/** Envía un PDF ya generado al sistema de impresión de Android. */
private class PdfPrintAdapter(private val file: File, private val name: String) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?, newAttributes: PrintAttributes, cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback, extras: Bundle?,
    ) {
        if (cancellationSignal.isCanceled) { callback.onLayoutCancelled(); return }
        val info = PrintDocumentInfo.Builder(name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal,
        callback: WriteResultCallback,
    ) {
        try {
            file.inputStream().use { input -> FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) } }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}
