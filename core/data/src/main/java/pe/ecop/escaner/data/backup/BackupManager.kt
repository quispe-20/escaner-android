package pe.ecop.escaner.data.backup

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pe.ecop.escaner.data.db.AppDatabase
import pe.ecop.escaner.data.security.Crypto

data class BackupResult(val bytes: Long, val documents: Int)

/**
 * Copia de seguridad completa (base de datos, páginas, firmas y ajustes) en un único archivo
 * cifrado con contraseña. Se guarda donde el usuario elija (memoria, tarjeta, Drive vía SAF).
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val db: AppDatabase,
) {
    private val dbFile get() = context.getDatabasePath(AppDatabase.NAME)
    private val roots get() = listOf("docs", "firmas", "datastore").map { File(context.filesDir, it) }

    suspend fun export(dest: Uri, password: String): BackupResult = withContext(Dispatchers.IO) {
        require(password.length >= 6) { "La contraseña debe tener al menos 6 caracteres" }
        // La copia lleva la base SIN cifrar con la clave del teléfono (que no existe en otro equipo);
        // todo el archivo de respaldo va cifrado con la contraseña del usuario.
        val plainDb = File(context.cacheDir, "respaldo_bd.db").apply { delete() }
        val sdb = db.openHelper.writableDatabase
        if (pe.ecop.escaner.data.security.DbEncryption.isPlaintext(dbFile)) {
            sdb.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
            dbFile.copyTo(plainDb, overwrite = true)
        } else {
            sdb.execSQL("ATTACH DATABASE '${plainDb.absolutePath}' AS plano KEY ''")
            sdb.query("SELECT sqlcipher_export('plano')").use { it.moveToFirst() }
            sdb.execSQL("PRAGMA plano.user_version = ${sdb.version}")
            sdb.execSQL("DETACH DATABASE plano")
        }
        val docs = db.pageDao().allActiveDocuments().size
        val zip = File(context.cacheDir, "respaldo.zip")
        try {
            ZipOutputStream(FileOutputStream(zip)).use { z ->
                val manifest = JSONObject()
                    .put("app", "pe.ecop.escaner").put("formato", 1)
                    .put("esquema", db.openHelper.readableDatabase.version)
                    .put("fecha", System.currentTimeMillis()).put("documentos", docs)
                z.putNextEntry(ZipEntry("manifest.json")); z.write(manifest.toString().toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("db/${AppDatabase.NAME}")); plainDb.inputStream().use { it.copyTo(z) }; z.closeEntry()
                roots.filter { it.exists() }.forEach { root ->
                    root.walkTopDown().filter { it.isFile }.forEach { f ->
                        z.putNextEntry(ZipEntry("files/" + f.relativeTo(context.filesDir).invariantSeparatorsPath))
                        f.inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
                }
            }
            val out = context.contentResolver.openOutputStream(dest, "w") ?: error("No se pudo escribir en el destino")
            out.use { o -> zip.inputStream().use { Crypto.encrypt(it, o, password.toCharArray()) } }
            BackupResult(zip.length(), docs)
        } finally {
            zip.delete(); plainDb.delete()
        }
    }

    /**
     * Restaura una copia: reemplaza la biblioteca actual. Tras volver, la app debe reiniciarse
     * (la base de datos queda cerrada).
     */
    suspend fun restore(src: Uri, password: String): Int = withContext(Dispatchers.IO) {
        val zip = File(context.cacheDir, "restaurar.zip")
        val staging = File(context.cacheDir, "restaurar").apply { deleteRecursively(); mkdirs() }
        try {
            val input = context.contentResolver.openInputStream(src) ?: error("No se pudo abrir el archivo")
            input.use { i -> FileOutputStream(zip).use { Crypto.decrypt(i, it, password.toCharArray()) } }
            var documents = 0
            ZipInputStream(zip.inputStream()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val target = File(staging, e.name).canonicalFile
                    // Protección contra rutas maliciosas («../») dentro del ZIP.
                    require(target.path.startsWith(staging.canonicalPath)) { "Copia de seguridad no válida" }
                    if (!e.isDirectory) {
                        target.parentFile?.mkdirs()
                        FileOutputStream(target).use { z.copyTo(it) }
                    }
                    e = z.nextEntry
                }
            }
            val manifest = File(staging, "manifest.json")
            require(manifest.exists()) { "El archivo no es una copia de seguridad de esta app" }
            val m = JSONObject(manifest.readText())
            require(m.optString("app") == "pe.ecop.escaner") { "La copia pertenece a otra aplicación" }
            documents = m.optInt("documentos")
            val newDb = File(staging, "db/${AppDatabase.NAME}")
            require(newDb.exists()) { "La copia no contiene la base de datos" }

            // A partir de aquí se reemplaza la biblioteca actual.
            db.close()
            listOf("", "-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
            // Queda sin cifrar; se cifra con la clave de este teléfono al reiniciar la app.
            newDb.copyTo(dbFile, overwrite = true)
            roots.forEach { it.deleteRecursively() }
            File(staging, "files").takeIf { it.exists() }?.copyRecursively(context.filesDir, overwrite = true)
            documents
        } finally {
            zip.delete(); staging.deleteRecursively()
        }
    }
}
