package pe.ecop.escaner.data.di

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import pe.ecop.escaner.data.db.AppDatabase
import pe.ecop.escaner.data.security.DbEncryption
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.data.repository.RoomLibraryRepository
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.domain.repository.SettingsRepository

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        val file = context.getDatabasePath(AppDatabase.NAME)
        DbEncryption.loadLibrary()
        // Cifra la base si viene sin cifrar (versión 1.0.0 o copia restaurada). Si falla, sigue sin cifrar.
        val encrypted = DbEncryption.encryptIfPlaintext(context, file)
        val builder = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        if (encrypted) builder.openHelperFactory(SupportOpenHelperFactory(DbEncryption.passphrase(context)))
        return builder.build()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds
    @Singleton
    abstract fun bindLibrary(impl: RoomLibraryRepository): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindSettings(impl: DataStoreSettingsRepository): SettingsRepository
}
