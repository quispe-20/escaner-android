package pe.ecop.escaner.ui.lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LockEntryPoint {
    fun lockManager(): LockManager
    fun settings(): DataStoreSettingsRepository
}

@Composable
fun rememberLockManager(): LockManager {
    val ctx = LocalContext.current.applicationContext
    return remember { EntryPointAccessors.fromApplication(ctx, LockEntryPoint::class.java).lockManager() }
}

/**
 * Pide el PIN (o la huella) para abrir un documento o carpeta protegidos.
 * Si no hay PIN configurado, explica cómo crearlo.
 */
@Composable
fun UnlockDialog(title: String, onUnlocked: () -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val entry = remember { EntryPointAccessors.fromApplication(ctx.applicationContext, LockEntryPoint::class.java) }
    val lock = entry.lockManager()
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var hasPin by remember { mutableStateOf<Boolean?>(null) }
    var bio by remember { mutableStateOf(false) }
    val activity = ctx as? FragmentActivity

    LaunchedEffect(Unit) {
        hasPin = lock.hasPin()
        bio = entry.settings().current().biometricEnabled && activity != null && canUseBiometric(activity)
        if (bio && activity != null) showBiometric(activity) { onUnlocked() }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (hasPin) {
                    null -> Unit
                    false -> Text("Para proteger documentos primero crea un PIN en Configuración › Seguridad.")
                    true -> {
                        OutlinedTextField(
                            pin, { pin = it.filter(Char::isDigit).take(12); error = null }, label = { Text("PIN") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            isError = error != null,
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        if (bio && activity != null) OutlinedButton(onClick = { showBiometric(activity) { onUnlocked() } }) { Text("Usar huella o rostro") }
                    }
                }
            }
        },
        confirmButton = {
            if (hasPin == true) TextButton(enabled = pin.length >= 4, onClick = {
                scope.launch {
                    val w = lock.waitSeconds()
                    when {
                        w > 0 -> error = "Demasiados intentos. Espera $w s."
                        lock.verify(pin) -> onUnlocked()
                        else -> { error = "PIN incorrecto"; pin = "" }
                    }
                }
            }) { Text("Abrir") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(if (hasPin == false) "Entendido" else "Cancelar") } },
    )
}
