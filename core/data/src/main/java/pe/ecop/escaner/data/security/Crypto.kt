package pe.ecop.escaner.data.security

import android.util.Base64
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPasswordException : Exception("La contraseña no es correcta o el archivo está dañado.")

object Crypto {
    private const val ITERATIONS = 120_000
    private val random = SecureRandom()

    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    fun deriveKey(password: CharArray, salt: ByteArray, bits: Int = 256): ByteArray {
        val spec = PBEKeySpec(password, salt, ITERATIONS, bits)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded.also { spec.clearPassword() }
    }

    // ---------- PIN ----------

    fun hashPin(pin: String): Pair<String, String> {
        val salt = randomBytes(16)
        return b64(deriveKey(pin.toCharArray(), salt)) to b64(salt)
    }

    fun verifyPin(pin: String, hash: String, salt: String): Boolean {
        val computed = deriveKey(pin.toCharArray(), unb64(salt))
        return MessageDigest.isEqual(computed, unb64(hash))
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    // ---------- Archivos cifrados por bloques ----------
    // Formato: "ESCB" v1 | sal(16) | nonce base(12) | bloques [long(4) | cifrado+etiqueta]
    // Cada bloque usa nonce = base XOR índice y AAD = índice + marca de último bloque,
    // así se detecta cualquier bloque alterado, reordenado o truncado.

    private val MAGIC = byteArrayOf('E'.code.toByte(), 'S'.code.toByte(), 'C'.code.toByte(), 'B'.code.toByte(), 1)
    private const val CHUNK = 1 shl 20

    fun encrypt(input: InputStream, output: OutputStream, password: CharArray) {
        val salt = randomBytes(16)
        val base = randomBytes(12)
        val key = SecretKeySpec(deriveKey(password, salt), "AES")
        val out = DataOutputStream(output)
        out.write(MAGIC); out.write(salt); out.write(base)
        val buf = ByteArray(CHUNK)
        var index = 0L
        var n = readFully(input, buf)
        while (true) {
            val next = ByteArray(CHUNK)
            val m = if (n == CHUNK) readFully(input, next) else 0
            val last = m <= 0
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce(base, index)))
            c.updateAAD(aad(index, last))
            val ct = c.doFinal(buf, 0, maxOf(n, 0))
            out.writeInt(ct.size); out.write(ct)
            if (last) break
            System.arraycopy(next, 0, buf, 0, m)
            n = m; index++
        }
        out.flush()
    }

    fun decrypt(input: InputStream, output: OutputStream, password: CharArray) {
        val inp = DataInputStream(input)
        val magic = ByteArray(MAGIC.size)
        try { inp.readFully(magic) } catch (e: EOFException) { throw WrongPasswordException() }
        if (!magic.contentEquals(MAGIC)) throw IllegalArgumentException("El archivo no es una copia de seguridad de esta app.")
        val salt = ByteArray(16).also { inp.readFully(it) }
        val base = ByteArray(12).also { inp.readFully(it) }
        val key = SecretKeySpec(deriveKey(password, salt), "AES")
        var index = 0L
        var pending: ByteArray = readChunk(inp) ?: throw WrongPasswordException()
        while (true) {
            val next = readChunk(inp)
            val last = next == null
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce(base, index)))
            c.updateAAD(aad(index, last))
            val plain = try { c.doFinal(pending) } catch (e: AEADBadTagException) { throw WrongPasswordException() }
            output.write(plain)
            if (last) break
            pending = next!!; index++
        }
        output.flush()
    }

    private fun readChunk(inp: DataInputStream): ByteArray? {
        val len = try { inp.readInt() } catch (e: EOFException) { return null }
        require(len in 16..(CHUNK + 16)) { "Copia de seguridad dañada" }
        return ByteArray(len).also { inp.readFully(it) }
    }

    private fun readFully(input: InputStream, buf: ByteArray): Int {
        var total = 0
        while (total < buf.size) {
            val r = input.read(buf, total, buf.size - total)
            if (r < 0) break
            total += r
        }
        return total
    }

    private fun nonce(base: ByteArray, index: Long): ByteArray {
        val n = base.copyOf()
        val idx = ByteBuffer.allocate(8).putLong(index).array()
        for (i in 0 until 8) n[4 + i] = (n[4 + i].toInt() xor idx[i].toInt()).toByte()
        return n
    }

    private fun aad(index: Long, last: Boolean): ByteArray =
        ByteBuffer.allocate(9).putLong(index).put((if (last) 1 else 0).toByte()).array()
}
