package pe.ecop.escaner.engine.imaging

import org.opencv.android.OpenCVLoader

/** Carga perezosa de la librería nativa de OpenCV (incluida en el APK, sin descargas). */
object OpenCv {
    @Volatile private var loaded = false

    fun ensure() {
        if (loaded) return
        synchronized(this) {
            if (!loaded) {
                check(OpenCVLoader.initLocal()) { "No se pudo cargar OpenCV" }
                loaded = true
            }
        }
    }
}
