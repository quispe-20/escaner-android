package pe.ecop.escaner.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {

    // ---- Carpetas ----

    @Query("SELECT * FROM folder WHERE parent_id IS :parentId ORDER BY name COLLATE NOCASE")
    fun observeFolders(parentId: Long?): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folder WHERE id = :id")
    suspend fun getFolder(id: Long): FolderEntity?

    @Query(
        "SELECT COUNT(*) FROM folder WHERE parent_id IS :parentId AND name = :name COLLATE NOCASE " +
            "AND (:excludeId IS NULL OR id != :excludeId)"
    )
    suspend fun countFoldersNamed(parentId: Long?, name: String, excludeId: Long?): Int

    @Insert
    suspend fun insertFolder(folder: FolderEntity): Long

    @Query("UPDATE folder SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String)

    @Query("SELECT COUNT(*) FROM folder WHERE parent_id = :id")
    suspend fun countSubfolders(id: Long): Int

    /** Cuenta también los documentos en papelera: la carpeta no se borra mientras existan. */
    @Query("SELECT COUNT(*) FROM document WHERE folder_id = :id")
    suspend fun countDocumentsIn(id: Long): Int

    @Query("UPDATE folder SET locked = :locked WHERE id = :id")
    suspend fun setFolderLocked(id: Long, locked: Boolean)

    @Query("DELETE FROM folder WHERE id = :id")
    suspend fun deleteFolder(id: Long)

    // ---- Documentos ----

    @Query("SELECT * FROM document WHERE folder_id IS :folderId AND deleted_at IS NULL ORDER BY updated_at DESC")
    fun observeDocuments(folderId: Long?): Flow<List<DocumentEntity>>

    @Query(
        "SELECT * FROM document WHERE deleted_at IS NULL " +
            "ORDER BY COALESCE(last_opened_at, updated_at) DESC LIMIT :limit"
    )
    fun observeRecent(limit: Int): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM document WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    fun observeTrash(): Flow<List<DocumentEntity>>

    @Query(
        "SELECT * FROM document WHERE deleted_at IS NULL AND title LIKE '%' || :query || '%' " +
            "ORDER BY updated_at DESC"
    )
    fun searchByTitle(query: String): Flow<List<DocumentEntity>>

    @Insert
    suspend fun insertDocument(document: DocumentEntity): Long

    @Query("UPDATE document SET title = :title, updated_at = :now WHERE id = :id")
    suspend fun renameDocument(id: Long, title: String, now: Long)

    @Query("UPDATE document SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE document SET deleted_at = :now WHERE id = :id")
    suspend fun moveToTrash(id: Long, now: Long)

    @Query("UPDATE document SET deleted_at = NULL WHERE id = :id")
    suspend fun restore(id: Long)

    @Query("SELECT id FROM document WHERE deleted_at IS NOT NULL AND deleted_at < :cutoff")
    suspend fun trashedBefore(cutoff: Long): List<Long>

    @Query("SELECT * FROM page WHERE document_id IN (:ids)")
    suspend fun pagesOf(ids: List<Long>): List<PageEntity>

    @Query("DELETE FROM document WHERE id IN (:ids) AND deleted_at IS NOT NULL")
    suspend fun deleteTrashed(ids: List<Long>): Int
}
