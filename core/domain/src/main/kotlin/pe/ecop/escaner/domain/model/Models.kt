package pe.ecop.escaner.domain.model

/** Carpeta de la biblioteca. [parentId] nulo = carpeta en la raíz. */
data class Folder(
    val id: Long,
    val parentId: Long?,
    val name: String,
    val createdAt: Long,
)

/** Datos de un documento para listas (sin cargar páginas). */
data class DocumentSummary(
    val id: Long,
    val folderId: Long?,
    val title: String,
    val pageCount: Int,
    val sizeBytes: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val favorite: Boolean,
    val deletedAt: Long?,
    val thumbnailPath: String?,
)

/** Contenido de una carpeta: subcarpetas y documentos. */
data class FolderContent(
    val folders: List<Folder>,
    val documents: List<DocumentSummary>,
)

enum class SortOrder { DATE_DESC, DATE_ASC, NAME_ASC, NAME_DESC, SIZE_DESC, PAGES_DESC }

enum class ThemeMode { SYSTEM, LIGHT, DARK }
