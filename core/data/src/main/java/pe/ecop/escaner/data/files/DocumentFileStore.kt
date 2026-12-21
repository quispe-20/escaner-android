package pe.ecop.escaner.data.files

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Archivos de las páginas en el almacenamiento privado de la app:
 * files/docs/<documento>/<página>/original.jpg | processed.jpg | thumb.webp
 */
@Singleton
class DocumentFileStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val root: File get() = File(context.filesDir, "docs").apply { mkdirs() }

    fun documentDir(documentId: Long): File = File(root, documentId.toString())

    fun pageDir(documentId: Long, pageId: Long): File =
        File(documentDir(documentId), pageId.toString()).apply { mkdirs() }

    /** Borra la carpeta del documento sobrescribiendo antes cada archivo. */
    fun deleteDocumentFiles(documentId: Long): Boolean {
        val dir = documentDir(documentId)
        if (!dir.exists()) return true
        dir.walkBottomUp().filter { it.isFile }.forEach { secureDelete(it) }
        return dir.deleteRecursively()
    }

    companion object {
        /**
         * Sobrescribe el archivo con datos aleatorios antes de borrarlo. En memoria flash el
         * controlador puede conservar bloques antiguos: reduce el riesgo, no lo elimina.
         */
        fun secureDelete(f: File) {
            runCatching {
                java.io.RandomAccessFile(f, "rws").use { raf ->
                    val buf = ByteArray(64 * 1024); val rnd = java.security.SecureRandom()
                    var left = raf.length()
                    while (left > 0) { rnd.nextBytes(buf); val n = minOf(left, buf.size.toLong()).toInt(); raf.write(buf, 0, n); left -= n }
                }
            }
            f.delete()
        }
    }
}
