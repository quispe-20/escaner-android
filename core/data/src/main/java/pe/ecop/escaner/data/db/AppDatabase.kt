package pe.ecop.escaner.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Versión 1 del esquema. Cada cambio futuro sube la versión y agrega una Migration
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
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        const val NAME = "biblioteca.db"
    }
}
