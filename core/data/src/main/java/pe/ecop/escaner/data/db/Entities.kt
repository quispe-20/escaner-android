package pe.ecop.escaner.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "folder",
    foreignKeys = [ForeignKey(
        entity = FolderEntity::class,
        parentColumns = ["id"],
        childColumns = ["parent_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("parent_id")],
)
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "parent_id") val parentId: Long?,
    val name: String,
    val color: Int? = null,
    val locked: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "document",
    foreignKeys = [ForeignKey(
        entity = FolderEntity::class,
        parentColumns = ["id"],
        childColumns = ["folder_id"],
        onDelete = ForeignKey.RESTRICT,
    )],
    indices = [Index("folder_id"), Index("deleted_at"), Index("updated_at")],
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "folder_id") val folderId: Long?,
    val title: String,
    /** Modo de escaneo con que se creó (documento, dni, libro, pizarra...). */
    val mode: String = "document",
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "page_count") val pageCount: Int = 0,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long = 0,
    val favorite: Boolean = false,
    val locked: Boolean = false,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
    /** 0 = sin OCR, 1 = en cola, 2 = completo, 3 = error. */
    @ColumnInfo(name = "ocr_state") val ocrState: Int = 0,
    @ColumnInfo(name = "last_opened_at") val lastOpenedAt: Long? = null,
    @ColumnInfo(name = "thumb_path") val thumbPath: String? = null,
    /** v3: nota del usuario, tipo detectado y datos extraídos (JSON). */
    val note: String? = null,
    @ColumnInfo(name = "doc_type") val docType: String? = null,
    @ColumnInfo(name = "fields_json") val fieldsJson: String? = null,
)

@Entity(
    tableName = "page",
    foreignKeys = [ForeignKey(
        entity = DocumentEntity::class,
        parentColumns = ["id"],
        childColumns = ["document_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["document_id", "position"])],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "document_id") val documentId: Long,
    val position: Int,
    @ColumnInfo(name = "original_path") val originalPath: String,
    @ColumnInfo(name = "processed_path") val processedPath: String?,
    @ColumnInfo(name = "thumb_path") val thumbPath: String?,
    /** Recorte como 8 números "x1,y1,...,x4,y4" en píxeles del original, para poder rehacerlo. */
    @ColumnInfo(name = "crop_quad") val cropQuad: String?,
    val filter: String = "original",
    val rotation: Int = 0,
    val width: Int,
    val height: Int,
    /** v2: ajustes manuales y si la página tiene anotaciones, firmas o redacciones grabadas. */
    @ColumnInfo(defaultValue = "0") val brightness: Int = 0,
    @ColumnInfo(defaultValue = "1.0") val contrast: Float = 1f,
    @ColumnInfo(defaultValue = "0") val annotated: Boolean = false,
    /** v3: más ajustes y giro fino (enderezado). */
    @ColumnInfo(defaultValue = "1.0") val saturation: Float = 1f,
    @ColumnInfo(defaultValue = "0") val temperature: Int = 0,
    @ColumnInfo(defaultValue = "0") val denoise: Boolean = false,
    @ColumnInfo(name = "fine_rotation", defaultValue = "0.0") val fineRotation: Float = 0f,
)

@Entity(
    tableName = "page_ocr",
    foreignKeys = [ForeignKey(
        entity = PageEntity::class,
        parentColumns = ["id"],
        childColumns = ["page_id"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class PageOcrEntity(
    @PrimaryKey @ColumnInfo(name = "page_id") val pageId: Long,
    val lang: String,
    val text: String,
    /** Palabras con coordenadas, para generar el PDF buscable. */
    @ColumnInfo(name = "blocks_json") val blocksJson: String,
    val engine: String,
    val confidence: Float,
)

/** Índice de texto completo sobre el OCR (Room soporta FTS4). */
@Fts4(contentEntity = PageOcrEntity::class)
@Entity(tableName = "page_ocr_fts")
data class PageOcrFts(
    val text: String,
)

@Entity(tableName = "tag", indices = [Index(value = ["name"], unique = true)])
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: Int? = null,
)

@Entity(
    tableName = "document_tag",
    primaryKeys = ["document_id", "tag_id"],
    foreignKeys = [
        ForeignKey(entity = DocumentEntity::class, parentColumns = ["id"], childColumns = ["document_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = TagEntity::class, parentColumns = ["id"], childColumns = ["tag_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tag_id")],
)
data class DocumentTagEntity(
    @ColumnInfo(name = "document_id") val documentId: Long,
    @ColumnInfo(name = "tag_id") val tagId: Long,
)
