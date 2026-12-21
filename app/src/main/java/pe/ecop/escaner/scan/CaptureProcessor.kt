package pe.ecop.escaner.scan

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.engine.imaging.DocumentDetector
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.engine.util.BitmapIo

/** Prepara fotos de la cámara o de la galería: orienta, limita tamaño, detecta bordes y nitidez. */
@Singleton
class CaptureProcessor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val session: ScanSession,
    private val prefs: DataStoreSettingsRepository,
) {
    /** Filtro inicial según el modo. */
    suspend fun filterFor(mode: ScanMode): ScanFilter = when (mode) {
        ScanMode.WHITEBOARD -> ScanFilter.WHITEBOARD
        ScanMode.PHOTO -> ScanFilter.PHOTO
        ScanMode.ID_CARD, ScanMode.PASSPORT -> ScanFilter.ENHANCED
        else -> ScanFilter.fromId(prefs.current().defaultFilter)
    }

    /** [raw] es la foto de la cámara (con EXIF). Se reemplaza por una copia orientada. */
    suspend fun fromCamera(raw: File, mode: ScanMode): CapturedPage = withContext(Dispatchers.Default) {
        val maxSide = prefs.current().scanQuality.maxSide
        val out = session.newFile()
        val bmp = BitmapIo.decode(raw, maxSide)
        BitmapIo.saveJpeg(bmp, out, 95)
        raw.delete()
        analyze(out, bmp.width, bmp.height, mode, bmp).also { bmp.recycle() }
    }

    suspend fun fromUri(uri: Uri, mode: ScanMode): CapturedPage = withContext(Dispatchers.IO) {
        val maxSide = prefs.current().scanQuality.maxSide
        val out = session.newFile()
        BitmapIo.importUri(context, uri, out, maxSide)
        val bmp = BitmapIo.decode(out, 0)
        analyze(out, bmp.width, bmp.height, mode, bmp).also { bmp.recycle() }
    }

    private suspend fun analyze(file: File, w: Int, h: Int, mode: ScanMode, bmp: android.graphics.Bitmap): CapturedPage {
        val quad = if (mode == ScanMode.PHOTO) null else runCatching { DocumentDetector.detect(bmp) }.getOrNull()
        val sharp = runCatching { DocumentDetector.sharpness(bmp) }.getOrDefault(1000.0)
        return CapturedPage(
            id = System.nanoTime(),
            file = file, width = w, height = h,
            quad = quad ?: if (mode == ScanMode.PHOTO) null else Quad.full(w, h),
            filter = filterFor(mode),
            blurry = sharp < DocumentDetector.BLUR_THRESHOLD,
        )
    }
}
