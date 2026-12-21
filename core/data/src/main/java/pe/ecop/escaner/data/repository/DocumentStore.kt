package pe.ecop.escaner.data.repository

import android.content.Context
import android.graphics.Bitmap
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.db.AppDatabase
import pe.ecop.escaner.data.db.DocumentEntity
import pe.ecop.escaner.data.db.PageEntity
import pe.ecop.escaner.data.db.PageOcrEntity
import pe.ecop.escaner.data.files.DocumentFileStore
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.engine.export.DocAnalyzer
import pe.ecop.escaner.engine.export.ExtractedFields
import pe.ecop.escaner.engine.imaging.Adjustments
import pe.ecop.escaner.engine.imaging.Deskew
import pe.ecop.escaner.engine.imaging.Filters
import pe.ecop.escaner.engine.imaging.Perspective
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.engine.ocr.OcrEngine
import pe.ecop.escaner.engine.ocr.OcrResult
import pe.ecop.escaner.engine.util.BitmapIo

/** Página capturada pendiente de guardar: imagen original + recorte + filtro. */
data class PendingPage(
    val original: File,
    val quad: Quad?,
    val filter: ScanFilter,
    val rotation: Int = 0,
    /** Imagen ya compuesta (DNI, libro): se guarda tal cual, sin recorte. */
    val composed: Boolean = false,
)

/**
 * Documentos y páginas con sus archivos. Cada página guarda el original (para rehacer
 * recorte y filtro sin perder calidad), la imagen procesada y una miniatura.
 */
@Singleton
class DocumentStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
    private val files: DocumentFileStore,
    private val prefs: DataStoreSettingsRepository,
) {
    private val dao = db.pageDao()
    /** Evita procesar dos imágenes grandes a la vez (memoria). */
    private val heavy = Mutex()
    private val ocrEngine by lazy { OcrEngine(context) }

    fun observeDocument(id: Long): Flow<DocumentEntity?> = dao.observeDocument(id)
    fun observePages(docId: Long): Flow<List<PageEntity>> = dao.observePages(docId)
    fun observePage(id: Long): Flow<PageEntity?> = dao.observePage(id)
    fun observeOcr(pageId: Long): Flow<PageOcrEntity?> = dao.observeOcr(pageId)
    fun observeFavorites(): Flow<List<DocumentSummary>> = dao.observeFavorites().map { l -> l.map { it.toModel() } }

    suspend fun getDocument(id: Long) = dao.getDocument(id)
    suspend fun getPages(docId: Long) = dao.getPages(docId)
    suspend fun getPage(id: Long) = dao.getPage(id)
    suspend fun allActiveDocuments() = dao.allActiveDocuments()
    suspend fun allFolders() = dao.allFolders()
    suspend fun touchOpened(id: Long) = dao.touchOpened(id, System.currentTimeMillis())
    suspend fun moveDocument(id: Long, folderId: Long?) = dao.moveDocument(id, folderId, System.currentTimeMillis())

    /** Búsqueda en el texto OCR. Cada palabra se busca por prefijo. */
    fun searchContent(query: String): Flow<List<DocumentSummary>> {
        val terms = query.trim().split(Regex("\\s+"))
            .map { it.replace(Regex("[\"*()\\-:^]"), "") }
            .filter { it.length >= 2 }
        if (terms.isEmpty()) return kotlinx.coroutines.flow.flowOf(emptyList())
        val match = terms.joinToString(" ") { "$it*" }
        return dao.searchOcr(match).map { l -> l.map { it.toModel() } }
    }

    fun defaultTitle(template: String, now: Long = System.currentTimeMillis()): String {
        val fecha = SimpleDateFormat("yyyy-MM-dd HH.mm", Locale("es", "PE")).format(Date(now))
        return template.replace("{fecha}", fecha).ifBlank { "Escaneo $fecha" }
    }

    /** Crea un documento con [pages]. Devuelve su id. [onProgress] recibe (hechas, total). */
    suspend fun createDocument(
        title: String?, folderId: Long?, mode: String, pages: List<PendingPage>,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
    ): Long {
        val s = prefs.current()
        val now = System.currentTimeMillis()
        val docId = dao.insertDocument(
            DocumentEntity(
                folderId = folderId,
                title = title?.takeIf { it.isNotBlank() } ?: defaultTitle(s.nameTemplate, now),
                mode = mode, createdAt = now, updatedAt = now,
            )
        )
        addPages(docId, pages, onProgress)
        return docId
    }

    /** Agrega páginas al final del documento. */
    suspend fun addPages(docId: Long, pages: List<PendingPage>, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val s = prefs.current()
        pages.forEachIndexed { i, p ->
            val position = dao.maxPosition(docId) + 1
            val pageId = dao.insertPage(
                PageEntity(
                    documentId = docId, position = position, originalPath = "", processedPath = null,
                    thumbPath = null, cropQuad = p.quad?.serialize(), filter = p.filter.id,
                    rotation = p.rotation, width = 0, height = 0,
                )
            )
            val dir = files.pageDir(docId, pageId)
            val original = File(dir, "original.jpg")
            withContext(Dispatchers.IO) {
                if (!p.original.renameTo(original)) {
                    p.original.copyTo(original, overwrite = true); p.original.delete()
                }
            }
            val page = dao.getPage(pageId)!!.copy(
                originalPath = original.absolutePath,
                // Una imagen compuesta (DNI, libro) ya no necesita recorte.
                cropQuad = if (p.composed) null else p.quad?.serialize(),
            )
            dao.updatePage(page)
            reprocess(page, s.scanQuality.maxSide)
            onProgress(i + 1, pages.size)
        }
        refreshStats(docId)
    }

    /** Vuelve a generar la imagen procesada desde el original con el recorte, giro y filtro actuales. */
    suspend fun reprocess(page: PageEntity, maxSide: Int = 0): PageEntity = heavy.withLock {
        withContext(Dispatchers.Default) {
            val limit = if (maxSide > 0) maxSide else prefs.current().scanQuality.maxSide
            val original = File(page.originalPath)
            val (ow, oh) = BitmapIo.bounds(original)
            var bmp = BitmapIo.decode(original, limit)
            val quad = Quad.parse(page.cropQuad)
            if (quad != null) {
                // El recorte se guarda en píxeles del original; se ajusta si se decodificó más pequeño.
                val f = bmp.width.toFloat() / ow.coerceAtLeast(1)
                val warped = Perspective.warp(bmp, quad.scale(f, bmp.height.toFloat() / oh.coerceAtLeast(1)))
                bmp.recycle(); bmp = warped
            }
            bmp = BitmapIo.rotate(bmp, page.rotation)
            if (page.fineRotation != 0f) {
                val r = Deskew.rotateFree(bmp, page.fineRotation); bmp.recycle(); bmp = r
            }
            val filtered = Filters.apply(bmp, ScanFilter.fromId(page.filter), adjustmentsOf(page))
            bmp.recycle()
            val updated = writeProcessed(page, filtered, annotated = false)
            filtered.recycle()
            updated
        }
    }

    /** Guarda [bitmap] como imagen procesada (p. ej. tras anotar o firmar). */
    suspend fun replaceProcessed(page: PageEntity, bitmap: Bitmap, annotated: Boolean): PageEntity =
        heavy.withLock { withContext(Dispatchers.Default) { writeProcessed(page, bitmap, annotated) } }
            .also { refreshStats(page.documentId) }

    /**
     * Redacción irreversible: la imagen con las zonas tapadas reemplaza también al original
     * (si no, «Restaurar» podría recuperar lo ocultado) y se borra el texto OCR de la página.
     */
    suspend fun replaceWithRedacted(page: PageEntity, bitmap: Bitmap): PageEntity = heavy.withLock {
        withContext(Dispatchers.Default) {
            val original = File(page.originalPath)
            BitmapIo.saveJpeg(bitmap, original, 95)
            val reset = page.copy(cropQuad = null, filter = ScanFilter.ORIGINAL.id, rotation = 0, brightness = 0, contrast = 1f)
            dao.updatePage(reset)
            writeProcessed(reset, bitmap, annotated = true)
        }
    }.also { refreshStats(page.documentId) }

    private suspend fun writeProcessed(page: PageEntity, bmp: Bitmap, annotated: Boolean): PageEntity {
        val dir = files.pageDir(page.documentId, page.id)
        // Nombre nuevo en cada cambio: así las miniaturas en caché no muestran la versión anterior.
        val stamp = System.currentTimeMillis()
        val processed = File(dir, "processed_$stamp.jpg")
        val thumb = File(dir, "thumb_$stamp.jpg")
        BitmapIo.saveJpeg(bmp, processed, 92)
        val t = BitmapIo.scaleDown(bmp.copy(Bitmap.Config.ARGB_8888, false), 480)
        BitmapIo.saveJpeg(t, thumb, 80)
        t.recycle()
        page.processedPath?.let { if (it != processed.absolutePath) File(it).delete() }
        page.thumbPath?.let { if (it != thumb.absolutePath) File(it).delete() }
        val updated = page.copy(
            processedPath = processed.absolutePath, thumbPath = thumb.absolutePath,
            width = bmp.width, height = bmp.height, annotated = annotated,
        )
        dao.updatePage(updated)
        // El texto reconocido ya no corresponde a la imagen nueva.
        dao.deleteOcr(page.id)
        return updated
    }

    fun adjustmentsOf(p: PageEntity) = Adjustments(p.brightness, p.contrast, p.saturation, p.temperature, p.denoise)

    suspend fun updatePageSettings(
        pageId: Long, filter: ScanFilter? = null, rotation: Int? = null,
        quad: Quad? = null, clearQuad: Boolean = false, adjustments: Adjustments? = null,
        fineRotation: Float? = null,
    ): PageEntity {
        val p = dao.getPage(pageId) ?: error("La página ya no existe")
        val n = p.copy(
            filter = filter?.id ?: p.filter,
            rotation = rotation ?: p.rotation,
            cropQuad = if (clearQuad) null else quad?.serialize() ?: p.cropQuad,
            brightness = adjustments?.brightness ?: p.brightness,
            contrast = adjustments?.contrast ?: p.contrast,
            saturation = adjustments?.saturation ?: p.saturation,
            temperature = adjustments?.temperature ?: p.temperature,
            denoise = adjustments?.denoise ?: p.denoise,
            fineRotation = fineRotation ?: p.fineRotation,
        )
        dao.updatePage(n)
        val r = reprocess(n)
        refreshStats(p.documentId)
        return r
    }

    /** Endereza la página: calcula la inclinación del texto y la suma al giro fino actual. */
    suspend fun autoDeskew(pageId: Long): Float {
        val p = dao.getPage(pageId) ?: error("La página ya no existe")
        val angle = withContext(Dispatchers.Default) {
            val bmp = BitmapIo.decode(File(p.processedPath ?: p.originalPath), 1600)
            try { Deskew.estimate(bmp) } finally { bmp.recycle() }
        }
        if (kotlin.math.abs(angle) < 0.2f) return 0f
        updatePageSettings(pageId, fineRotation = (p.fineRotation + angle).coerceIn(-20f, 20f))
        return angle
    }

    /** Endereza todas las páginas del documento. */
    suspend fun autoDeskewAll(docId: Long, onProgress: (Int, Int) -> Unit) {
        val pages = dao.getPages(docId)
        pages.forEachIndexed { i, p -> runCatching { autoDeskew(p.id) }; onProgress(i + 1, pages.size) }
    }

    // ---------------- Notas, protección, análisis ----------------

    suspend fun setNote(docId: Long, note: String?) {
        val d = dao.getDocument(docId) ?: return
        dao.updateDocument(d.copy(note = note?.takeIf { it.isNotBlank() }))
    }

    suspend fun setDocumentLocked(docId: Long, locked: Boolean) {
        val d = dao.getDocument(docId) ?: return
        dao.updateDocument(d.copy(locked = locked))
    }

    suspend fun setFolderLocked(folderId: Long, locked: Boolean) = db.libraryDao().setFolderLocked(folderId, locked)

    /** Clasifica el documento y extrae RUC, DNI, fechas, importes, etc. del texto OCR. */
    suspend fun analyze(docId: Long): ExtractedFields {
        val text = documentText(docId).joinToString("\n") { it.second?.text.orEmpty() }
        require(text.isNotBlank()) { "El documento no tiene texto reconocido. Aplica OCR primero." }
        val f = DocAnalyzer.extract(text)
        val json = org.json.JSONObject().apply {
            put("tipo", f.type); f.series?.let { put("serie", it) }; f.total?.let { put("total", it) }
            put("ruc", org.json.JSONArray(f.ruc)); put("dni", org.json.JSONArray(f.dni))
            put("fechas", org.json.JSONArray(f.dates)); put("importes", org.json.JSONArray(f.amounts))
            put("correos", org.json.JSONArray(f.emails)); put("telefonos", org.json.JSONArray(f.phones))
        }
        dao.getDocument(docId)?.let { dao.updateDocument(it.copy(docType = f.type, fieldsJson = json.toString())) }
        return f
    }

    suspend fun documentPlainText(docId: Long): String = documentText(docId).joinToString("\n") { it.second?.text.orEmpty() }

    // ---------------- Etiquetas ----------------

    private val tags = db.tagDao()
    fun observeTags() = tags.observeTags()
    fun observeTagsOf(docId: Long) = tags.observeTagsOf(docId)
    fun observeTagIdsOf(docId: Long) = tags.observeTagIdsOf(docId)
    fun observeDocIdsWithTag(tagId: Long) = tags.observeDocIdsWithTag(tagId)
    fun documentsCreatedBetween(from: Long, to: Long): Flow<List<DocumentSummary>> =
        tags.documentsCreatedBetween(from, to).map { l -> l.map { it.toModel() } }

    suspend fun createTag(name: String): Long {
        val n = name.trim().take(40)
        require(n.isNotEmpty()) { "Escribe un nombre" }
        tags.findByName(n)?.let { return it.id }
        return tags.insert(pe.ecop.escaner.data.db.TagEntity(name = n))
    }
    suspend fun renameTag(id: Long, name: String) = tags.rename(id, name.trim().take(40))
    suspend fun deleteTag(id: Long) = tags.delete(id)
    suspend fun setTags(docId: Long, ids: List<Long>) = tags.setTags(docId, ids)

    /** Aplica el mismo filtro a todas las páginas del documento. */
    suspend fun applyFilterToAll(docId: Long, filter: ScanFilter, onProgress: (Int, Int) -> Unit) {
        val pages = dao.getPages(docId)
        pages.forEachIndexed { i, p ->
            val n = p.copy(filter = filter.id)
            dao.updatePage(n)
            reprocess(n)
            onProgress(i + 1, pages.size)
        }
        refreshStats(docId)
    }

    suspend fun deletePage(pageId: Long) {
        val p = dao.getPage(pageId) ?: return
        db.withTransaction {
            dao.deletePage(pageId)
            dao.getPages(p.documentId).forEachIndexed { i, q -> if (q.position != i) dao.setPosition(q.id, i) }
        }
        withContext(Dispatchers.IO) {
            val dir = files.pageDir(p.documentId, p.id)
            dir.listFiles()?.forEach { DocumentFileStore.secureDelete(it) }
            dir.deleteRecursively()
        }
        refreshStats(p.documentId)
    }

    /** Nuevo orden de páginas (lista de ids en el orden deseado). */
    suspend fun reorder(docId: Long, orderedIds: List<Long>) {
        db.withTransaction { orderedIds.forEachIndexed { i, id -> dao.setPosition(id, i) } }
        refreshStats(docId)
    }

    suspend fun duplicatePage(pageId: Long) {
        val p = dao.getPage(pageId) ?: return
        val tmp = File(context.cacheDir, "dup_${System.nanoTime()}.jpg")
        withContext(Dispatchers.IO) { File(p.originalPath).copyTo(tmp, overwrite = true) }
        addPages(p.documentId, listOf(PendingPage(tmp, Quad.parse(p.cropQuad), ScanFilter.fromId(p.filter), p.rotation)))
    }

    /** Copia completa de un documento (páginas incluidas). */
    suspend fun duplicateDocument(docId: Long): Long {
        val d = dao.getDocument(docId) ?: error("El documento ya no existe")
        val pending = dao.getPages(docId).map { p ->
            val tmp = File(context.cacheDir, "dup_${System.nanoTime()}.jpg")
            withContext(Dispatchers.IO) { File(p.originalPath).copyTo(tmp, overwrite = true) }
            PendingPage(tmp, Quad.parse(p.cropQuad), ScanFilter.fromId(p.filter), p.rotation)
        }
        return createDocument("${d.title} (copia)", d.folderId, d.mode, pending)
    }

    /** Recalcula páginas, tamaño y miniatura del documento. */
    suspend fun refreshStats(docId: Long) {
        val d = dao.getDocument(docId) ?: return
        val pages = dao.getPages(docId)
        val size = withContext(Dispatchers.IO) {
            pages.sumOf { p ->
                listOfNotNull(p.originalPath, p.processedPath, p.thumbPath).sumOf { File(it).takeIf { f -> f.exists() }?.length() ?: 0L }
            }
        }
        val ocrPages = dao.countOcrPages(docId)
        dao.updateDocument(
            d.copy(
                pageCount = pages.size, sizeBytes = size, thumbPath = pages.firstOrNull()?.thumbPath,
                updatedAt = System.currentTimeMillis(),
                ocrState = when {
                    pages.isEmpty() || ocrPages == 0 -> 0
                    ocrPages >= pages.size -> 2
                    else -> 1
                },
            )
        )
    }

    // ---------------- OCR ----------------

    suspend fun getOcrResult(pageId: Long): OcrResult? = dao.getOcr(pageId)?.let {
        runCatching { OcrResult.fromJson(it.text, it.blocksJson, it.lang, it.confidence) }.getOrNull()
    }

    /** Reconoce el texto de una página y lo guarda (sustituye el anterior). */
    suspend fun runOcr(pageId: Long, lang: String? = null, onProgress: (Int) -> Unit = {}): OcrResult {
        val p = dao.getPage(pageId) ?: error("La página ya no existe")
        val l = lang ?: prefs.current().ocrLang
        val result = heavy.withLock {
            withContext(Dispatchers.Default) {
                val bmp = BitmapIo.decode(File(p.processedPath ?: p.originalPath), 3000)
                try { ocrEngine.recognize(bmp, l, onProgress) } finally { bmp.recycle() }
            }
        }
        dao.upsertOcr(PageOcrEntity(p.id, result.lang, result.text, result.toJson(), "tesseract", result.confidence))
        refreshStats(p.documentId)
        return result
    }

    /** OCR de todas las páginas que aún no lo tienen. */
    suspend fun runOcrForDocument(docId: Long, force: Boolean = false, onProgress: (Int, Int) -> Unit) {
        val pages = dao.getPages(docId)
        pages.forEachIndexed { i, p ->
            if (force || dao.getOcr(p.id) == null) runOcr(p.id)
            onProgress(i + 1, pages.size)
        }
    }

    /** Guarda el texto editado a mano (las posiciones de palabras se conservan si existen). */
    suspend fun saveEditedText(pageId: Long, text: String) {
        val old = dao.getOcr(pageId)
        dao.upsertOcr(
            PageOcrEntity(pageId, old?.lang ?: "spa", text, old?.blocksJson ?: """{"w":1,"h":1,"l":[]}""", "manual", old?.confidence ?: 1f)
        )
    }

    suspend fun documentText(docId: Long): List<Pair<PageEntity, OcrResult?>> =
        dao.getPages(docId).map { it to getOcrResult(it.id) }

    fun ocrLanguages(): List<String> = ocrEngine.availableLanguages()
}
