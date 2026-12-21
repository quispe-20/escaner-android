package pe.ecop.escaner.domain.repository

import kotlinx.coroutines.flow.Flow
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.model.Folder
import pe.ecop.escaner.domain.model.ThemeMode

interface LibraryRepository {
    fun observeFolders(parentId: Long?): Flow<List<Folder>>
    fun observeDocuments(folderId: Long?): Flow<List<DocumentSummary>>
    fun observeRecent(limit: Int): Flow<List<DocumentSummary>>
    fun observeTrash(): Flow<List<DocumentSummary>>
    fun searchByTitle(query: String): Flow<List<DocumentSummary>>

    suspend fun getFolder(id: Long): Folder?
    suspend fun folderNameExists(parentId: Long?, name: String, excludeId: Long? = null): Boolean
    suspend fun createFolder(parentId: Long?, name: String): Long
    suspend fun renameFolder(id: Long, name: String)
    suspend fun isFolderEmpty(id: Long): Boolean
    suspend fun deleteFolder(id: Long)

    suspend fun renameDocument(id: Long, title: String)
    suspend fun setFavorite(id: Long, favorite: Boolean)
    suspend fun moveDocumentToTrash(id: Long, now: Long)
    suspend fun restoreDocument(id: Long)
    /** Borra definitivamente documentos en papelera; devuelve cuántos se borraron. */
    suspend fun deleteDocumentsPermanently(ids: List<Long>): Int
    suspend fun trashedBefore(cutoff: Long): List<Long>
}

interface SettingsRepository {
    val themeMode: Flow<ThemeMode>
    suspend fun setThemeMode(mode: ThemeMode)
}
