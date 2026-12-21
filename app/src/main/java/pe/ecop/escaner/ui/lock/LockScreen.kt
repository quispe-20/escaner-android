package pe.ecop.escaner.ui.lock

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch

fun canUseBiometric(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
        BiometricManager.BIOMETRIC_SUCCESS

fun showBiometric(activity: FragmentActivity, onOk: () -> Unit) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Desbloquear Escáner")
            .setNegativeButtonText("Usar PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
    )
}

/** Pantalla de bloqueo: teclado numérico y huella. */
@Composable
fun LockScreen(lock: LockManager, biometricEnabled: Boolean) {
    val activity = LocalContext.current as FragmentActivity
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val bioAvailable = biometricEnabled && canUseBiometric(activity)

    LaunchedEffect(Unit) { if (bioAvailable) showBiometric(activity) { lock.unlockedByBiometric() } }

    fun submit() {
        scope.launch {
            val wait = lock.waitSeconds()
            if (wait > 0) { error = "Demasiados intentos. Espera $wait s."; pin = ""; return@launch }
            if (!lock.tryPin(pin)) { error = "PIN incorrecto"; pin = "" }
        }
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Ingresa tu PIN", style = MaterialTheme.typography.titleLarge)
            Text("●".repeat(pin.length).ifEmpty { " " }, fontSize = 28.sp, letterSpacing = 6.sp)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("bio", "0", "del"))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { k ->
                        Box(
                            Modifier.size(72.dp).clip(CircleShape)
                                .background(if (k.length == 1) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background)
                                .clickable {
                                    when (k) {
                                        "del" -> pin = pin.dropLast(1)
                                        "bio" -> if (bioAvailable) showBiometric(activity) { lock.unlockedByBiometric() }
                                        else -> if (pin.length < 12) { pin += k; error = null }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            when (k) {
                                "del" -> Icon(Icons.AutoMirrored.Filled.Backspace, "Borrar")
                                "bio" -> if (bioAvailable) Icon(Icons.Filled.Fingerprint, "Usar huella")
                                else -> Text(k, fontSize = 26.sp)
                            }
                        }
                    }
                }
            }
            androidx.compose.material3.Button(onClick = { submit() }, enabled = pin.length >= 4) { Text("Desbloquear") }
        }
    }
}
