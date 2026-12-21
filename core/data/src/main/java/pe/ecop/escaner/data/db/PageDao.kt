package pe.ecop.escaner.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PageDao {

    @Query("SELECT * FROM document WHERE id = :id")
    fun observeDocument(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM document WHERE id = :id")
    suspend fun getDocument(id: Long): DocumentEntity?

    @Insert
    suspend fun insertDocument(d: DocumentEntity): Long

    @Update
    suspend fun updateDocument(d: DocumentEntity)

    @Query("UPDATE document SET folder_id = :folderId, updated_at = :now WHERE id = :id")
    suspend fun moveDocument(id: Long, folderId: Long?, now: Long)

    @Query("UPDATE document SET last_opened_at = :now WHERE id = :id")
    suspend fun touchOpened(id: Long, now: Long)

    @Query("SELECT * FROM page WHERE document_id = :docId ORDER BY position")
    fun observePages(docId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM page WHERE document_id = :docId ORDER BY position")
    suspend fun getPages(docId: Long): List<PageEntity>

    @Query("SELECT * FROM page WHERE id = :id")
    suspend fun getPage(id: Long): PageEntity?

    @Query("SELECT * FROM page WHERE id = :id")
    fun observePage(id: Long): Flow<PageEntity?>

    @Query("SELECT COALESCE(MAX(position), -1) FROM page WHERE document_id = :docId")
    suspend fun maxPosition(docId: Long): Int

    @Insert
    suspend fun insertPage(p: PageEntity): Long

    @Update
    suspend fun updatePage(p: PageEntity)

    @Query("UPDATE page SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("DELETE FROM page WHERE id = :id")
    suspend fun deletePage(id: Long)

    // ---- OCR ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOcr(o: PageOcrEntity)

    @Query("SELECT * FROM page_ocr WHERE page_id = :pageId")
    suspend fun getOcr(pageId: Long): PageOcrEntity?

    @Query("SELECT * FROM page_ocr WHERE page_id = :pageId")
    fun observeOcr(pageId: Long): Flow<PageOcrEntity?>

    @Query("DELETE FROM page_ocr WHERE page_id = :pageId")
    suspend fun deleteOcr(pageId: Long)

    @Query("SELECT o.* FROM page_ocr o JOIN page p ON p.id = o.page_id WHERE p.document_id = :docId ORDER BY p.position")
    suspend fun getDocumentOcr(docId: Long): List<PageOcrEntity>

    @Query("SELECT COUNT(*) FROM page_ocr o JOIN page p ON p.id = o.page_id WHERE p.document_id = :docId")
    suspend fun countOcrPages(docId: Long): Int

    /** Documentos cuyo texto reconocido coincide con [match] (sintaxis FTS4, p. ej. «factura*»). */
    @Query(
        "SELECT d.* FROM document d WHERE d.deleted_at IS NULL AND d.id IN (" +
            "SELECT p.document_id FROM page p JOIN page_ocr_fts f ON f.rowid = p.id " +
            "WHERE page_ocr_fts MATCH :match) ORDER BY d.updated_at DESC"
    )
    fun searchOcr(match: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM document WHERE deleted_at IS NULL AND favorite = 1 ORDER BY updated_at DESC")
    fun observeFavorites(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM document WHERE deleted_at IS NULL ORDER BY title COLLATE NOCASE")
    suspend fun allActiveDocuments(): List<DocumentEntity>

    @Query("SELECT * FROM folder ORDER BY name COLLATE NOCASE")
    suspend fun allFolders(): List<FolderEntity>
}
