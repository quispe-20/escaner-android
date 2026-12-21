package pe.ecop.escaner

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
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
        // Vacía de la papelera lo que lleva más de 30 días. Se pasará a WorkManager en la Fase 3c.
        appScope.launch { runCatching { purgeTrash(System.currentTimeMillis()) } }
    }
}
