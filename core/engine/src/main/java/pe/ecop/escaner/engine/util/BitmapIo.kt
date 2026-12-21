package pe.ecop.escaner.engine.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/** Lectura y escritura de imágenes respetando la orientación EXIF y limitando la memoria. */
object BitmapIo {

    /** Lee las dimensiones sin decodificar la imagen. */
    fun bounds(file: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        return o.outWidth to o.outHeight
    }

    /**
     * Decodifica [file] con el lado mayor ≤ [maxSide] (0 = sin límite) y la rotación EXIF aplicada.
     * Primero submuestrea por potencias de 2 (barato) y luego escala exacto.
     */
    fun decode(file: File, maxSide: Int = 0): Bitmap {
        val (w, h) = bounds(file)
        require(w > 0 && h > 0) { "No se pudo leer la imagen ${file.name}" }
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = if (maxSide > 0) sampleSize(max(w, h), maxSide) else 1
        }
        var bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: error("No se pudo decodificar ${file.name}")
        bmp = applyExif(bmp, exifRotation(file))
        return if (maxSide > 0) scaleDown(bmp, maxSide) else bmp
    }

    fun decodeStream(open: () -> InputStream, maxSide: Int): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, o) }
        require(o.outWidth > 0) { "El archivo no es una imagen válida" }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(max(o.outWidth, o.outHeight), maxSide) }
        val bmp = open().use { BitmapFactory.decodeStream(it, null, opts) } ?: error("Imagen no válida")
        return scaleDown(bmp, maxSide)
    }

    /** Copia una imagen de la galería a [dest] aplicando la orientación EXIF. */
    fun importUri(context: Context, uri: Uri, dest: File, maxSide: Int) {
        val rotation = context.contentResolver.openInputStream(uri)?.use { exifRotation(it) } ?: 0
        var bmp = decodeStream({ context.contentResolver.openInputStream(uri) ?: error("No se pudo abrir la imagen") }, maxSide)
        bmp = applyExif(bmp, rotation)
        saveJpeg(bmp, dest, 95)
        bmp.recycle()
    }

    fun saveJpeg(bmp: Bitmap, file: File, quality: Int = 92) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    fun save(bmp: Bitmap, file: File, format: Bitmap.CompressFormat, quality: Int) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bmp.compress(format, quality, it) }
    }

    fun scaleDown(bmp: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bmp.width, bmp.height)
        if (maxSide <= 0 || longest <= maxSide) return bmp
        val f = maxSide.toFloat() / longest
        val out = Bitmap.createScaledBitmap(bmp, (bmp.width * f).roundToInt(), (bmp.height * f).roundToInt(), true)
        if (out !== bmp) bmp.recycle()
        return out
    }

    fun rotate(bmp: Bitmap, degrees: Int): Bitmap {
        val d = ((degrees % 360) + 360) % 360
        if (d == 0) return bmp
        val m = Matrix().apply { postRotate(d.toFloat()) }
        val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (out !== bmp) bmp.recycle()
        return out
    }

    private fun sampleSize(longest: Int, maxSide: Int): Int {
        var s = 1
        while (longest / (s * 2) >= maxSide) s *= 2
        return s
    }

    private fun exifRotation(file: File): Int =
        runCatching { orientationToDegrees(ExifInterface(file.absolutePath)) }.getOrDefault(0)

    private fun exifRotation(stream: InputStream): Int =
        runCatching { orientationToDegrees(ExifInterface(stream)) }.getOrDefault(0)

    private fun orientationToDegrees(exif: ExifInterface): Int =
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private fun applyExif(bmp: Bitmap, degrees: Int): Bitmap = rotate(bmp, degrees)
}
