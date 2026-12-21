package pe.ecop.escaner.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * Datos pequeños cifrados con una clave que nunca sale del Android Keystore
 * (en hardware seguro cuando el teléfono lo tiene).
 */
object KeystoreBox {
    private const val ALIAS = "escaner_clave_maestra"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun seal(plain: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(plain)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun open(sealed: String): ByteArray {
        val all = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all.copyOfRange(0, 12)))
        return c.doFinal(all, 12, all.size - 12)
    }
}

/**
 * Cifrado de la base de datos con SQLCipher (AES-256). La frase de paso es aleatoria y se guarda
 * sellada con el Keystore. Una base sin cifrar (versión anterior de la app o copia restaurada)
 * se cifra automáticamente al abrir.
 */
object DbEncryption {
    private const val TAG = "DbEncryption"
    @Volatile private var loaded = false

    fun loadLibrary() {
        if (!loaded) synchronized(this) { if (!loaded) { System.loadLibrary("sqlcipher"); loaded = true } }
    }

    /** Frase de paso (64 caracteres hexadecimales), creada la primera vez. */
    fun passphrase(context: Context): ByteArray {
        val f = File(context.filesDir, "bd.clave")
        if (f.exists()) return KeystoreBox.open(f.readText())
        val hex = Crypto.randomBytes(32).joinToString("") { "%02x".format(it) }.toByteArray()
        f.writeText(KeystoreBox.seal(hex))
        return hex
    }

    fun isPlaintext(db: File): Boolean {
        if (!db.exists() || db.length() < 16) return false
        val header = ByteArray(16)
        db.inputStream().use { it.read(header) }
        return String(header, Charsets.US_ASCII).startsWith("SQLite format 3")
    }

    /**
     * Si [db] existe sin cifrar, lo cifra en el mismo lugar. Devuelve false si falla
     * (entonces la app sigue con la base sin cifrar para no perder datos).
     */
    fun encryptIfPlaintext(context: Context, db: File): Boolean {
        if (!isPlaintext(db)) return true
        loadLibrary()
        val pass = String(passphrase(context), Charsets.US_ASCII)
        val tmp = File(db.parentFile, db.name + ".cifrando")
        tmp.delete()
        return try {
            val plain = SQLiteDatabase.openOrCreateDatabase(db, "", null, null, null)
            val version = plain.version
            plain.rawExecSQL("ATTACH DATABASE '${tmp.absolutePath}' AS cifrada KEY '$pass'")
            plain.rawExecSQL("SELECT sqlcipher_export('cifrada')")
            plain.rawExecSQL("PRAGMA cifrada.user_version = $version")
            plain.rawExecSQL("DETACH DATABASE cifrada")
            plain.close()
            listOf("-wal", "-shm", "-journal").forEach { File(db.path + it).delete() }
            check(tmp.renameTo(db) || run { tmp.copyTo(db, overwrite = true); tmp.delete() }) { "No se pudo reemplazar la base" }
            true
        } catch (e: Exception) {
            Log.e(TAG, "No se pudo cifrar la base de datos", e)
            tmp.delete()
            false
        }
    }
}
