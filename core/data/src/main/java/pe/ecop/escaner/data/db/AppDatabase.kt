package pe.ecop.escaner.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Versión 2 del esquema (v1: Fase 3a). Cada cambio futuro sube la versión y agrega una Migration
 * (nunca fallbackToDestructiveMigration) para no perder documentos al actualizar el APK.
 */
@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        PageEntity::class,
        PageOcrEntity::class,
        PageOcrFts::class,
        TagEntity::class,
        DocumentTagEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao
    abstract fun pageDao(): PageDao
    abstract fun tagDao(): TagDao

    companion object {
        const val NAME = "biblioteca.db"

        /** v1 → v2: ajustes de brillo/contraste por página y marca de página anotada. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE page ADD COLUMN brightness INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE page ADD COLUMN contrast REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE page ADD COLUMN annotated INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v2 → v3: notas, tipo de documento, datos extraídos y más ajustes de página. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE document ADD COLUMN note TEXT")
                db.execSQL("ALTER TABLE document ADD COLUMN doc_type TEXT")
                db.execSQL("ALTER TABLE document ADD COLUMN fields_json TEXT")
                db.execSQL("ALTER TABLE page ADD COLUMN saturation REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE page ADD COLUMN temperature INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE page ADD COLUMN denoise INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE page ADD COLUMN fine_rotation REAL NOT NULL DEFAULT 0.0")
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
    }
}
