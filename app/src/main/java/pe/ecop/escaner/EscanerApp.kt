package pe.ecop.escaner

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pe.ecop.escaner.domain.usecase.PurgeTrashUseCase

@HiltAndroidApp
class EscanerApp : Application() {

    @Inject lateinit var purgeTrash: PurgeTrashUseCase

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            // Vacía de la papelera lo que lleva más de 30 días.
            runCatching { purgeTrash(System.currentTimeMillis()) }
            // Restos de exportaciones e importaciones de sesiones anteriores.
            runCatching {
                listOf("exportados", "herramientas", "restaurar", "escaneo").forEach { File(cacheDir, it).deleteRecursively() }
                cacheDir.listFiles { f -> f.name.startsWith("entrante_") || f.name.startsWith("dup_") }?.forEach { it.delete() }
            }
        }
    }
}
