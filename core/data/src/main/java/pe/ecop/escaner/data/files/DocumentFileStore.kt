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

    /** Borra la carpeta del documento. Devuelve true si no queda nada. */
    fun deleteDocumentFiles(documentId: Long): Boolean {
        val dir = documentDir(documentId)
        return !dir.exists() || dir.deleteRecursively()
    }
}
