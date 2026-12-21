package pe.ecop.escaner.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import pe.ecop.escaner.domain.model.ThemeMode
import pe.ecop.escaner.domain.repository.SettingsRepository

private val Context.settingsStore by preferencesDataStore(name = "ajustes")

/** Calidad de captura: lado mayor máximo que se guarda de cada foto. */
enum class ScanQuality(val label: String, val maxSide: Int) {
    NORMAL("Normal (2.000 px)", 2000),
    HIGH("Alta (3.000 px)", 3000),
    MAX("Máxima (4.000 px)", 4000),
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val defaultFilter: String = "auto",
    val autoCapture: Boolean = true,
    val scanQuality: ScanQuality = ScanQuality.HIGH,
    val autoOcr: Boolean = true,
    val ocrLang: String = "spa+eng",
    val nameTemplate: String = "Escaneo {fecha}",
    val lockEnabled: Boolean = false,
    val biometricEnabled: Boolean = false,
    /** Hash PBKDF2 del PIN en Base64 y su sal. */
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val lockTimeoutSeconds: Int = 30,
)

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private object K {
        val theme = stringPreferencesKey("tema")
        val filter = stringPreferencesKey("filtro")
        val autoCapture = booleanPreferencesKey("disparo_auto")
        val quality = stringPreferencesKey("calidad")
        val autoOcr = booleanPreferencesKey("ocr_auto")
        val ocrLang = stringPreferencesKey("ocr_idioma")
        val nameTemplate = stringPreferencesKey("plantilla_nombre")
        val lock = booleanPreferencesKey("bloqueo")
        val bio = booleanPreferencesKey("biometria")
        val pinHash = stringPreferencesKey("pin_hash")
        val pinSalt = stringPreferencesKey("pin_sal")
        val lockTimeout = intPreferencesKey("bloqueo_segundos")
    }

    private fun read(p: Preferences) = AppSettings(
        theme = p[K.theme]?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } } ?: ThemeMode.SYSTEM,
        defaultFilter = p[K.filter] ?: "auto",
        autoCapture = p[K.autoCapture] ?: true,
        scanQuality = p[K.quality]?.let { q -> ScanQuality.entries.firstOrNull { it.name == q } } ?: ScanQuality.HIGH,
        autoOcr = p[K.autoOcr] ?: true,
        ocrLang = p[K.ocrLang] ?: "spa+eng",
        nameTemplate = p[K.nameTemplate] ?: "Escaneo {fecha}",
        lockEnabled = p[K.lock] ?: false,
        biometricEnabled = p[K.bio] ?: false,
        pinHash = p[K.pinHash],
        pinSalt = p[K.pinSalt],
        lockTimeoutSeconds = p[K.lockTimeout] ?: 30,
    )

    val settings: Flow<AppSettings> = context.settingsStore.data.map { read(it) }

    suspend fun current(): AppSettings = settings.first()

    override val themeMode: Flow<ThemeMode> = settings.map { it.theme }

    override suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsStore.edit { it[K.theme] = mode.name }
    }

    suspend fun setDefaultFilter(id: String) = context.settingsStore.edit { it[K.filter] = id }
    suspend fun setAutoCapture(v: Boolean) = context.settingsStore.edit { it[K.autoCapture] = v }
    suspend fun setScanQuality(q: ScanQuality) = context.settingsStore.edit { it[K.quality] = q.name }
    suspend fun setAutoOcr(v: Boolean) = context.settingsStore.edit { it[K.autoOcr] = v }
    suspend fun setOcrLang(v: String) = context.settingsStore.edit { it[K.ocrLang] = v }
    suspend fun setNameTemplate(v: String) = context.settingsStore.edit { it[K.nameTemplate] = v }
    suspend fun setBiometric(v: Boolean) = context.settingsStore.edit { it[K.bio] = v }
    suspend fun setLockTimeout(seconds: Int) = context.settingsStore.edit { it[K.lockTimeout] = seconds }

    suspend fun setPin(hash: String, salt: String) = context.settingsStore.edit {
        it[K.pinHash] = hash; it[K.pinSalt] = salt; it[K.lock] = true
    }

    suspend fun disableLock() = context.settingsStore.edit {
        it.remove(K.pinHash); it.remove(K.pinSalt); it[K.lock] = false; it[K.bio] = false
    }
}
