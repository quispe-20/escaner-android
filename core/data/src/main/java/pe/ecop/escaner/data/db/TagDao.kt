package pe.ecop.escaner.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class TagWithCount(val id: Long, val name: String, val color: Int?, val count: Int)

@Dao
interface TagDao {
    @Query(
        "SELECT t.id, t.name, t.color, (SELECT COUNT(*) FROM document_tag dt JOIN document d ON d.id = dt.document_id " +
            "WHERE dt.tag_id = t.id AND d.deleted_at IS NULL) AS count FROM tag t ORDER BY t.name COLLATE NOCASE"
    )
    fun observeTags(): Flow<List<TagWithCount>>

    @Query("SELECT * FROM tag WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(tag: TagEntity): Long

    @Query("UPDATE tag SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM tag WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT tag_id FROM document_tag WHERE document_id = :docId")
    fun observeTagIdsOf(docId: Long): Flow<List<Long>>

    @Query("SELECT t.* FROM tag t JOIN document_tag dt ON dt.tag_id = t.id WHERE dt.document_id = :docId ORDER BY t.name")
    fun observeTagsOf(docId: Long): Flow<List<TagEntity>>

    @Query("DELETE FROM document_tag WHERE document_id = :docId")
    suspend fun clearDocument(docId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun link(links: List<DocumentTagEntity>)

    @Transaction
    suspend fun setTags(docId: Long, tagIds: List<Long>) {
        clearDocument(docId)
        link(tagIds.map { DocumentTagEntity(docId, it) })
    }

    @Query("SELECT document_id FROM document_tag WHERE tag_id = :tagId")
    fun observeDocIdsWithTag(tagId: Long): Flow<List<Long>>

    @Query("SELECT * FROM document WHERE deleted_at IS NULL AND created_at BETWEEN :from AND :to ORDER BY created_at DESC")
    fun documentsCreatedBetween(from: Long, to: Long): Flow<List<DocumentEntity>>
}
