package pe.ecop.escaner.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.model.Folder
import pe.ecop.escaner.domain.repository.LibraryRepository
import pe.ecop.escaner.domain.usecase.CreateFolderUseCase
import pe.ecop.escaner.domain.usecase.DeleteFolderUseCase
import pe.ecop.escaner.domain.usecase.NameRules
import pe.ecop.escaner.domain.usecase.NameValidation
import pe.ecop.escaner.domain.usecase.PurgeTrashUseCase
import pe.ecop.escaner.domain.usecase.RenameFolderUseCase

private class FakeLibrary : LibraryRepository {
    val folders = MutableStateFlow<List<Folder>>(emptyList())
    val docs = MutableStateFlow<List<DocumentSummary>>(emptyList())
    private var nextId = 1L

    override fun observeFolders(parentId: Long?): Flow<List<Folder>> =
        folders.map { l -> l.filter { it.parentId == parentId } }
    override fun observeDocuments(folderId: Long?): Flow<List<DocumentSummary>> =
        docs.map { l -> l.filter { it.folderId == folderId && it.deletedAt == null } }
    override fun observeRecent(limit: Int) = docs.map { it.take(limit) }
    override fun observeTrash() = docs.map { l -> l.filter { it.deletedAt != null } }
    override fun searchByTitle(query: String) = docs.map { l -> l.filter { query in it.title } }
    override suspend fun getFolder(id: Long) = folders.value.firstOrNull { it.id == id }
    override suspend fun folderNameExists(parentId: Long?, name: String, excludeId: Long?) =
        folders.value.any { it.parentId == parentId && it.name.equals(name, ignoreCase = true) && it.id != excludeId }
    override suspend fun createFolder(parentId: Long?, name: String): Long {
        val id = nextId++
        folders.value = folders.value + Folder(id, parentId, name, 0L)
        return id
    }
    override suspend fun renameFolder(id: Long, name: String) {
        folders.value = folders.value.map { if (it.id == id) it.copy(name = name) else it }
    }
    override suspend fun isFolderEmpty(id: Long) =
        folders.value.none { it.parentId == id } && docs.value.none { it.folderId == id }
    override suspend fun deleteFolder(id: Long) {
        folders.value = folders.value.filterNot { it.id == id }
    }
    override suspend fun renameDocument(id: Long, title: String) {}
    override suspend fun setFavorite(id: Long, favorite: Boolean) {}
    override suspend fun moveDocumentToTrash(id: Long, now: Long) {}
    override suspend fun restoreDocument(id: Long) {}
    override suspend fun deleteDocumentsPermanently(ids: List<Long>): Int {
        val before = docs.value.size
        docs.value = docs.value.filterNot { it.id in ids }
        return before - docs.value.size
    }
    override suspend fun trashedBefore(cutoff: Long) =
        docs.value.filter { (it.deletedAt ?: Long.MAX_VALUE) < cutoff }.map { it.id }
}

private fun doc(id: Long, folderId: Long? = null, deletedAt: Long? = null) =
    DocumentSummary(id, folderId, "Doc $id", 1, 100, 0, 0, false, deletedAt, null)

class FolderUseCasesTest {

    @Test
    fun nameRules_trimsAndCollapsesSpaces() {
        val v = NameRules.validate("  Facturas   2026  ")
        assertEquals(NameValidation.Valid("Facturas 2026"), v)
    }

    @Test
    fun nameRules_rejectsEmptyAndForbiddenChars() {
        assertTrue(NameRules.validate("   ") is NameValidation.Invalid)
        assertTrue(NameRules.validate("a/b") is NameValidation.Invalid)
        assertTrue(NameRules.validate("x".repeat(NameRules.MAX_LENGTH + 1)) is NameValidation.Invalid)
    }

    @Test
    fun createFolder_rejectsDuplicateIgnoringCase() = runTest {
        val repo = FakeLibrary()
        val create = CreateFolderUseCase(repo)
        assertTrue(create(null, "Contratos").isSuccess)
        assertTrue(create(null, "contratos").isFailure)
        // El mismo nombre en otra carpeta sí se permite.
        assertTrue(create(1L, "Contratos").isSuccess)
    }

    @Test
    fun renameFolder_allowsSameNameOnItself() = runTest {
        val repo = FakeLibrary()
        val id = CreateFolderUseCase(repo)(null, "Obras").getOrThrow()
        assertTrue(RenameFolderUseCase(repo)(id, "OBRAS").isSuccess)
        assertEquals("OBRAS", repo.getFolder(id)?.name)
    }

    @Test
    fun deleteFolder_refusesWhenNotEmpty() = runTest {
        val repo = FakeLibrary()
        val id = CreateFolderUseCase(repo)(null, "Planos").getOrThrow()
        repo.docs.value = listOf(doc(10, folderId = id))
        assertTrue(DeleteFolderUseCase(repo)(id).isFailure)
        repo.docs.value = emptyList()
        assertTrue(DeleteFolderUseCase(repo)(id).isSuccess)
    }

    @Test
    fun purgeTrash_deletesOnlyOlderThanRetention() = runTest {
        val repo = FakeLibrary()
        val now = 100L * PurgeTrashUseCase.DAY_MS
        repo.docs.value = listOf(
            doc(1, deletedAt = now - 31 * PurgeTrashUseCase.DAY_MS),
            doc(2, deletedAt = now - 5 * PurgeTrashUseCase.DAY_MS),
            doc(3),
        )
        assertEquals(1, PurgeTrashUseCase(repo)(now))
        assertEquals(listOf(2L, 3L), repo.docs.value.map { it.id })
    }
}
