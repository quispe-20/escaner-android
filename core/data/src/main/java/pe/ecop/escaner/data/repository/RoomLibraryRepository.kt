package pe.ecop.escaner.data.repository

import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.db.AppDatabase
import pe.ecop.escaner.data.db.DocumentEntity
import pe.ecop.escaner.data.db.FolderEntity
import pe.ecop.escaner.data.files.DocumentFileStore
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.model.Folder
import pe.ecop.escaner.domain.repository.LibraryRepository

@Singleton
class RoomLibraryRepository @Inject constructor(
    private val db: AppDatabase,
    private val files: DocumentFileStore,
) : LibraryRepository {

    private val dao = db.libraryDao()

    override fun observeFolders(parentId: Long?): Flow<List<Folder>> =
        dao.observeFolders(parentId).map { list -> list.map { it.toModel() } }

    override fun observeDocuments(folderId: Long?): Flow<List<DocumentSummary>> =
        dao.observeDocuments(folderId).map { list -> list.map { it.toModel() } }

    override fun observeRecent(limit: Int): Flow<List<DocumentSummary>> =
        dao.observeRecent(limit).map { list -> list.map { it.toModel() } }

    override fun observeTrash(): Flow<List<DocumentSummary>> =
        dao.observeTrash().map { list -> list.map { it.toModel() } }

    override fun searchByTitle(query: String): Flow<List<DocumentSummary>> =
        dao.searchByTitle(query.trim()).map { list -> list.map { it.toModel() } }

    override suspend fun getFolder(id: Long): Folder? = dao.getFolder(id)?.toModel()

    override suspend fun folderNameExists(parentId: Long?, name: String, excludeId: Long?): Boolean =
        dao.countFoldersNamed(parentId, name, excludeId) > 0

    override suspend fun createFolder(parentId: Long?, name: String): Long =
        dao.insertFolder(FolderEntity(parentId = parentId, name = name, createdAt = System.currentTimeMillis()))

    override suspend fun renameFolder(id: Long, name: String) = dao.renameFolder(id, name)

    override suspend fun isFolderEmpty(id: Long): Boolean =
        dao.countSubfolders(id) == 0 && dao.countDocumentsIn(id) == 0

    override suspend fun deleteFolder(id: Long) = dao.deleteFolder(id)

    override suspend fun renameDocument(id: Long, title: String) =
        dao.renameDocument(id, title, System.currentTimeMillis())

    override suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    override suspend fun moveDocumentToTrash(id: Long, now: Long) = dao.moveToTrash(id, now)

    override suspend fun restoreDocument(id: Long) = dao.restore(id)

    override suspend fun deleteDocumentsPermanently(ids: List<Long>): Int {
        if (ids.isEmpty()) return 0
        // Primero la base de datos (en transacción); después los archivos, que ya no tienen referencias.
        val deleted = db.withTransaction { dao.deleteTrashed(ids) }
        withContext(Dispatchers.IO) { ids.forEach { files.deleteDocumentFiles(it) } }
        return deleted
    }

    override suspend fun trashedBefore(cutoff: Long): List<Long> = dao.trashedBefore(cutoff)
}

internal fun FolderEntity.toModel() = Folder(id = id, parentId = parentId, name = name, createdAt = createdAt, locked = locked)

internal fun DocumentEntity.toModel() = DocumentSummary(
    id = id,
    folderId = folderId,
    title = title,
    pageCount = pageCount,
    sizeBytes = sizeBytes,
    createdAt = createdAt,
    updatedAt = updatedAt,
    favorite = favorite,
    deletedAt = deletedAt,
    thumbnailPath = thumbPath,
    locked = locked,
    docType = docType,
)
