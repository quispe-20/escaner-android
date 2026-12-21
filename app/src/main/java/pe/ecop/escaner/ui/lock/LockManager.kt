package pe.ecop.escaner.ui.lock

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.data.security.Crypto

/** Estado del bloqueo de la app con PIN o huella. */
@Singleton
class LockManager @Inject constructor(private val prefs: DataStoreSettingsRepository) {

    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var backgroundSince = 0L
    private var failed = 0
    private var blockedUntil = 0L

    /** Al abrir la app: bloquea si el usuario activó el bloqueo. */
    suspend fun onAppStart() {
        _locked.value = prefs.current().lockEnabled
    }

    fun onBackground() { backgroundSince = System.currentTimeMillis() }

    suspend fun onForeground() {
        val s = prefs.current()
        if (!s.lockEnabled) { _locked.value = false; return }
        if (backgroundSince > 0 && System.currentTimeMillis() - backgroundSince > s.lockTimeoutSeconds * 1000L) {
            _locked.value = true
            unlockedItems.clear()
        }
    }

    /** Segundos que faltan para poder reintentar tras varios errores (0 = puede intentar). */
    fun waitSeconds(): Int = ((blockedUntil - System.currentTimeMillis()) / 1000).toInt().coerceAtLeast(0)

    suspend fun tryPin(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val s = prefs.current()
        val ok = s.pinHash != null && s.pinSalt != null && Crypto.verifyPin(pin, s.pinHash!!, s.pinSalt!!)
        if (ok) { failed = 0; _locked.value = false }
        else {
            failed++
            // Tras 5 errores, espera creciente: 30 s, 60 s, 120 s…
            if (failed >= 5) blockedUntil = System.currentTimeMillis() + 30_000L * (1L shl (failed - 5).coerceAtMost(5))
        }
        return ok
    }

    /** Comprueba el PIN sin cambiar el estado de bloqueo (documentos y carpetas protegidos). */
    suspend fun verify(pin: String): Boolean {
        if (waitSeconds() > 0) return false
        val s = prefs.current()
        val ok = s.pinHash != null && s.pinSalt != null && Crypto.verifyPin(pin, s.pinHash!!, s.pinSalt!!)
        if (!ok) { failed++; if (failed >= 5) blockedUntil = System.currentTimeMillis() + 30_000L * (1L shl (failed - 5).coerceAtMost(5)) } else failed = 0
        return ok
    }

    suspend fun hasPin(): Boolean = prefs.current().pinHash != null

    /** Elementos protegidos ya abiertos en esta sesión (se vuelven a pedir al bloquear la app). */
    private val unlockedItems = HashSet<String>()
    fun isItemUnlocked(key: String) = key in unlockedItems
    fun markItemUnlocked(key: String) { unlockedItems += key }

    fun unlockedByBiometric() { failed = 0; _locked.value = false }

    suspend fun setPin(pin: String) {
        val (hash, salt) = Crypto.hashPin(pin)
        prefs.setPin(hash, salt)
        _locked.value = false
    }

    suspend fun disable() { prefs.disableLock(); _locked.value = false }
}
