package pe.ecop.escaner

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pe.ecop.escaner.data.prefs.AppSettings
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.domain.model.ThemeMode
import pe.ecop.escaner.navigation.EscanerNavHost
import pe.ecop.escaner.scan.ScanSession
import pe.ecop.escaner.ui.lock.LockManager
import pe.ecop.escaner.ui.lock.LockScreen
import pe.ecop.escaner.ui.theme.EscanerTheme
import pe.ecop.escaner.util.IncomingFiles

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject lateinit var settings: DataStoreSettingsRepository
    @Inject lateinit var lock: LockManager
    @Inject lateinit var session: ScanSession
    @Inject lateinit var incoming: IncomingFiles

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        publishShortcuts()
        if (savedInstanceState == null) {
            lifecycleScope.launch { lock.onAppStart() }
            intent?.let { handleIntent(it) }
        }
        // Con el bloqueo activo, la app no aparece en capturas ni en la vista de recientes.
        lifecycleScope.launch {
            settings.settings.map { it.lockEnabled }.distinctUntilChanged().collect { on ->
                if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val locked by lock.locked.collectAsStateWithLifecycle()
            val working by incoming.working.collectAsStateWithLifecycle()
            val error by incoming.error.collectAsStateWithLifecycle()
            val dark = when (s.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            EscanerTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize()) {
                    EscanerNavHost(session, incoming)
                    if (locked && s.lockEnabled) LockScreen(lock, s.biometricEnabled)
                }
                working?.let {
                    AlertDialog(onDismissRequest = {}, confirmButton = {}, title = { Text(it) }, text = { LinearProgressIndicator(Modifier.fillMaxWidth()) })
                }
                error?.let {
                    AlertDialog(
                        onDismissRequest = { incoming.consumeError() },
                        title = { Text("No se pudo importar") }, text = { Text(it) },
                        confirmButton = { TextButton(onClick = { incoming.consumeError() }) { Text("Aceptar") } },
                    )
                }
                LaunchedEffect(s.lockEnabled) { if (!s.lockEnabled) lock.onForeground() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_MAIN) return
        lifecycleScope.launch { if (!incoming.handleShortcut(intent.action)) incoming.handle(intent) }
    }

    /** Accesos directos al mantener pulsado el icono: Escanear, Leer QR, Importar imágenes. */
    private fun publishShortcuts() {
        fun sc(id: String, label: String, action: String, icon: Int) =
            androidx.core.content.pm.ShortcutInfoCompat.Builder(this, id)
                .setShortLabel(label)
                .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(this, icon))
                .setIntent(Intent(this, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                .build()
        runCatching {
            androidx.core.content.pm.ShortcutManagerCompat.setDynamicShortcuts(this, listOf(
                sc("escanear", "Escanear", IncomingFiles.ACTION_SCAN, R.drawable.ic_atajo_escanear),
                sc("qr", "Leer QR", IncomingFiles.ACTION_QR, R.drawable.ic_atajo_qr),
                sc("importar", "Importar imágenes", IncomingFiles.ACTION_IMPORT, R.drawable.ic_atajo_importar),
            ))
        }
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch { lock.onForeground() }
    }

    override fun onStop() {
        super.onStop()
        // Al cambiar de app (no al girar la pantalla) empieza a contar el tiempo de bloqueo.
        if (!isChangingConfigurations) lock.onBackground()
    }
}
