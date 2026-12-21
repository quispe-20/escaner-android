package pe.ecop.escaner.domain.usecase

import javax.inject.Inject
import pe.ecop.escaner.domain.repository.LibraryRepository

/** Resultado de validar un nombre de carpeta o documento. */
sealed interface NameValidation {
    data class Valid(val name: String) : NameValidation
    data class Invalid(val message: String) : NameValidation
}

/**
 * Reglas de nombre compartidas por carpetas y documentos.
 * Se prohíben los caracteres que fallan al exportar a carpetas de Android o Windows.
 */
object NameRules {
    const val MAX_LENGTH = 120
    private val forbidden = charArrayOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    fun validate(raw: String): NameValidation {
        val name = raw.trim().replace(Regex("\\s+"), " ")
        return when {
            name.isEmpty() -> NameValidation.Invalid("El nombre no puede estar vacío.")
            name.length > MAX_LENGTH -> NameValidation.Invalid("El nombre admite hasta $MAX_LENGTH caracteres.")
            name.any { it in forbidden } -> NameValidation.Invalid("El nombre no puede contener / \\ : * ? \" < > |")
            name == "." || name == ".." -> NameValidation.Invalid("Nombre no válido.")
            else -> NameValidation.Valid(name)
        }
    }
}

class CreateFolderUseCase @Inject constructor(private val repo: LibraryRepository) {
    suspend operator fun invoke(parentId: Long?, rawName: String): Result<Long> {
        return when (val v = NameRules.validate(rawName)) {
            is NameValidation.Invalid -> Result.failure(IllegalArgumentException(v.message))
            is NameValidation.Valid ->
                if (repo.folderNameExists(parentId, v.name)) {
                    Result.failure(IllegalArgumentException("Ya existe una carpeta con ese nombre aquí."))
                } else {
                    Result.success(repo.createFolder(parentId, v.name))
                }
        }
    }
}

class RenameFolderUseCase @Inject constructor(private val repo: LibraryRepository) {
    suspend operator fun invoke(id: Long, rawName: String): Result<Unit> {
        val folder = repo.getFolder(id) ?: return Result.failure(IllegalStateException("La carpeta ya no existe."))
        return when (val v = NameRules.validate(rawName)) {
            is NameValidation.Invalid -> Result.failure(IllegalArgumentException(v.message))
            is NameValidation.Valid ->
                if (repo.folderNameExists(folder.parentId, v.name, excludeId = id)) {
                    Result.failure(IllegalArgumentException("Ya existe una carpeta con ese nombre aquí."))
                } else {
                    repo.renameFolder(id, v.name)
                    Result.success(Unit)
                }
        }
    }
}

class DeleteFolderUseCase @Inject constructor(private val repo: LibraryRepository) {
    /** Solo se borran carpetas vacías para no perder documentos por accidente. */
    suspend operator fun invoke(id: Long): Result<Unit> =
        if (!repo.isFolderEmpty(id)) {
            Result.failure(IllegalStateException("La carpeta no está vacía. Mueve o elimina su contenido primero."))
        } else {
            repo.deleteFolder(id)
            Result.success(Unit)
        }
}

class RenameDocumentUseCase @Inject constructor(private val repo: LibraryRepository) {
    suspend operator fun invoke(id: Long, rawTitle: String): Result<Unit> =
        when (val v = NameRules.validate(rawTitle)) {
            is NameValidation.Invalid -> Result.failure(IllegalArgumentException(v.message))
            is NameValidation.Valid -> {
                repo.renameDocument(id, v.name)
                Result.success(Unit)
            }
        }
}

/** Papelera: los documentos se conservan [RETENTION_DAYS] días antes de borrarse. */
class PurgeTrashUseCase @Inject constructor(private val repo: LibraryRepository) {
    suspend operator fun invoke(now: Long): Int {
        val cutoff = now - RETENTION_DAYS * DAY_MS
        val ids = repo.trashedBefore(cutoff)
        return if (ids.isEmpty()) 0 else repo.deleteDocumentsPermanently(ids)
    }

    companion object {
        const val RETENTION_DAYS = 30L
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
