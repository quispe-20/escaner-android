package pe.ecop.escaner.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlin.system.exitProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pe.ecop.escaner.BuildConfig
import pe.ecop.escaner.data.backup.BackupManager
import pe.ecop.escaner.data.prefs.AppSettings
import pe.ecop.escaner.data.prefs.DataStoreSettingsRepository
import pe.ecop.escaner.data.prefs.ScanQuality
import pe.ecop.escaner.data.security.WrongPasswordException
import pe.ecop.escaner.domain.model.ThemeMode
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.lock.LockManager
import pe.ecop.escaner.ui.lock.canUseBiometric

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val prefs: DataStoreSettingsRepository,
    private val lock: LockManager,
    private val backup: BackupManager,
) : ViewModel() {
    val settings: StateFlow<AppSettings> = prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _storage = MutableStateFlow("")
    val storage: StateFlow<String> = _storage.asStateFlow()
    private val _restored = MutableStateFlow(false)
    val restored: StateFlow<Boolean> = _restored.asStateFlow()

    fun consumeMessage() { _message.value = null }

    fun set(block: suspend DataStoreSettingsRepository.() -> Unit) = viewModelScope.launch { prefs.block() }

    fun setPin(pin: String) = viewModelScope.launch { lock.setPin(pin); _message.value = "Bloqueo con PIN activado" }
    fun disableLock() = viewModelScope.launch { lock.disable(); _message.value = "Bloqueo desactivado" }

    fun computeStorage() = viewModelScope.launch {
        _storage.value = withContext(Dispatchers.IO) {
            fun size(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { size(it) } ?: 0L
            "Documentos: ${Formats.size(size(File(context.filesDir, "docs")))} · Caché: ${Formats.size(size(context.cacheDir))}"
        }
    }

    fun clearCache() = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            listOf("exportados", "herramientas", "image_cache").forEach { File(context.cacheDir, it).deleteRecursively() }
        }
        _message.value = "Caché limpiada"; computeStorage()
    }

    fun exportBackup(uri: Uri, password: String) = viewModelScope.launch {
        _busy.value = "Creando copia de seguridad cifrada…"
        runCatching { backup.export(uri, password) }
            .onSuccess { _message.value = "Copia creada: ${it.documents} documento(s), ${Formats.size(it.bytes)} sin comprimir" }
            .onFailure { _message.value = "No se pudo crear la copia: ${it.message}" }
        _busy.value = null
    }

    fun restoreBackup(uri: Uri, password: String) = viewModelScope.launch {
        _busy.value = "Restaurando…"
        runCatching { backup.restore(uri, password) }
            .onSuccess { _restored.value = true }
            .onFailure { _message.value = if (it is WrongPasswordException) it.message else "No se pudo restaurar: ${it.message}" }
        _busy.value = null
    }

    /** Copia un modelo .traineddata elegido por el usuario (descargado de tessdata_fast). */
    fun addOcrLanguage(uri: Uri) = viewModelScope.launch {
        runCatching {
            withContext(Dispatchers.IO) {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                } ?: error("Archivo sin nombre")
                require(name.endsWith(".traineddata")) { "Elige un archivo .traineddata (por ejemplo por.traineddata)" }
                val dir = File(context.filesDir, "tesseract/tessdata").apply { mkdirs() }
                context.contentResolver.openInputStream(uri)?.use { i -> File(dir, name).outputStream().use { i.copyTo(it) } }
                name.removeSuffix(".traineddata")
            }
        }.onSuccess { _message.value = "Idioma OCR «$it» agregado. Selecciónalo en Idioma del OCR." }
            .onFailure { _message.value = it.message }
    }

    fun dbEncrypted(): Boolean = !pe.ecop.escaner.data.security.DbEncryption.isPlaintext(context.getDatabasePath(pe.ecop.escaner.data.db.AppDatabase.NAME))

    fun configureAutoBackup(tree: Uri, password: String, days: Int) = viewModelScope.launch {
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            val sealed = pe.ecop.escaner.data.security.KeystoreBox.seal(password.toByteArray(Charsets.UTF_8))
            prefs.setAutoBackup(tree.toString(), sealed, days)
            pe.ecop.escaner.work.AutoBackupWorker.schedule(context, days)
            pe.ecop.escaner.work.AutoBackupWorker.runNow(context)
        }.onSuccess { _message.value = "Copia automática activada; se hace una ahora" }
            .onFailure { _message.value = "No se pudo activar: ${it.message}" }
    }

    fun setAutoBackupDays(days: Int) = viewModelScope.launch {
        val s = prefs.current()
        prefs.setAutoBackup(s.autoBackupUri, null, days)
        pe.ecop.escaner.work.AutoBackupWorker.schedule(context, days)
    }

    fun backupNow() { pe.ecop.escaner.work.AutoBackupWorker.runNow(context); _message.value = "Copia en curso en segundo plano" }

    fun ocrLanguages(): List<String> =
        File(context.filesDir, "tesseract/tessdata").listFiles().orEmpty()
            .map { it.name.removeSuffix(".traineddata") }.filter { it != "osd" && !it.contains('.') }
            .ifEmpty { listOf("spa", "eng") }.sorted()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onOpenTrash: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val s by viewModel.settings.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val restored by viewModel.restored.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var pinDialog by remember { mutableStateOf(false) }
    var backupDialog by remember { mutableStateOf<Uri?>(null) }
    var restoreDialog by remember { mutableStateOf<Uri?>(null) }
    var templateDialog by remember { mutableStateOf(false) }
    var autoTree by remember { mutableStateOf<Uri?>(null) }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let { u -> autoTree = u } }

    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { it?.let { u -> backupDialog = u } }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> restoreDialog = u } }
    val addLang = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { u -> viewModel.addOcrLanguage(u) } }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(Unit) { viewModel.computeStorage() }

    Scaffold(topBar = { TopAppBar(title = { Text("Configuración") }) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            Header("Apariencia")
            ChipRow(ThemeMode.entries, s.theme, { when (it) { ThemeMode.SYSTEM -> "Según el sistema"; ThemeMode.LIGHT -> "Claro"; ThemeMode.DARK -> "Oscuro" } }) {
                viewModel.set { setThemeMode(it) }
            }

            Header("Escaneo")
            Text("Filtro predeterminado", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
            ChipRow(ScanFilter.entries, ScanFilter.fromId(s.defaultFilter), { it.label }) { viewModel.set { setDefaultFilter(it.id) } }
            Text("Calidad de captura", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
            ChipRow(ScanQuality.entries, s.scanQuality, { it.label }) { viewModel.set { setScanQuality(it) } }
            SwitchItem("Captura automática", "Toma la foto cuando el documento está quieto y enfocado", s.autoCapture) { viewModel.set { setAutoCapture(it) } }
            SwitchItem("OCR automático al guardar", "Reconoce el texto para buscar y copiar", s.autoOcr) { viewModel.set { setAutoOcr(it) } }
            Text("Idioma del OCR", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
            val langs = viewModel.ocrLanguages()
            val combos = (listOf("spa+eng") + langs).distinct()
            ChipRow(combos, s.ocrLang, { langLabel(it) }) { viewModel.set { setOcrLang(it) } }
            ListItem(
                headlineContent = { Text("Agregar idioma OCR desde archivo") },
                supportingContent = { Text("Descarga el .traineddata del idioma (tessdata_fast) y elígelo aquí. La app no usa Internet.") },
                modifier = Modifier.clickable { addLang.launch(arrayOf("*/*")) },
            )
            ListItem(
                headlineContent = { Text("Nombre automático de documentos") },
                supportingContent = { Text(s.nameTemplate) },
                modifier = Modifier.clickable { templateDialog = true },
            )

            Header("Seguridad")
            SwitchItem("Bloquear con PIN", if (s.lockEnabled) "Activado" else "Pide un PIN al abrir la app", s.lockEnabled) { on ->
                if (on) { pinDialog = true } else { viewModel.disableLock() }
            }
            if (s.lockEnabled) {
                ListItem(headlineContent = { Text("Cambiar PIN") }, modifier = Modifier.clickable { pinDialog = true })
                val activity = context as? FragmentActivity
                if (activity != null && canUseBiometric(activity)) {
                    SwitchItem("Desbloquear con huella o rostro", null, s.biometricEnabled) { viewModel.set { setBiometric(it) } }
                }
                Text("Bloquear al salir de la app después de", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                ChipRow(listOf(0, 30, 120, 600), s.lockTimeoutSeconds, { if (it == 0) "Inmediato" else if (it < 60) "$it s" else "${it / 60} min" }) { viewModel.set { setLockTimeout(it) } }
            }

            Header("Copia de seguridad")
            ListItem(
                headlineContent = { Text("Crear copia cifrada") },
                supportingContent = { Text("Toda la biblioteca, firmas y ajustes en un archivo protegido con contraseña. Guárdalo en tu memoria, tarjeta o Drive.") },
                modifier = Modifier.clickable { createBackup.launch("escaner_respaldo_${System.currentTimeMillis() / 1000}.escb") },
            )
            ListItem(
                headlineContent = { Text("Restaurar copia") },
                supportingContent = { Text("Reemplaza la biblioteca actual por la de la copia") },
                modifier = Modifier.clickable { openBackup.launch(arrayOf("*/*")) },
            )

            if (s.autoBackupUri == null) {
                ListItem(
                    headlineContent = { Text("Copia automática") },
                    supportingContent = { Text("Elige una carpeta (por ejemplo la de Drive o una tarjeta) y la app guardará allí copias cifradas periódicas. Conserva las 3 últimas.") },
                    modifier = Modifier.clickable { pickTree.launch(null) },
                )
            } else {
                Text("Copia automática cada", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
                ChipRow(listOf(1, 7, 30, 0), s.autoBackupDays, { when (it) { 0 -> "Desactivada"; 1 -> "Día"; 7 -> "Semana"; else -> "Mes" } }) { viewModel.setAutoBackupDays(it) }
                ListItem(
                    headlineContent = { Text("Última copia automática") },
                    supportingContent = {
                        Text(
                            (if (s.lastAutoBackup > 0) Formats.date(s.lastAutoBackup) else "Aún no se ha hecho") +
                                (s.lastAutoBackupError?.let { "\nÚltimo error: $it" } ?: "")
                        )
                    },
                    trailingContent = { TextButton(onClick = viewModel::backupNow) { Text("Hacer ahora") } },
                )
            }

            Header("Almacenamiento")
            ListItem(headlineContent = { Text("Espacio usado") }, supportingContent = { Text(storage) })
            ListItem(
                headlineContent = { Text("Cifrado de la base de datos") },
                supportingContent = { Text(if (viewModel.dbEncrypted()) "Activo: AES-256 (SQLCipher) con clave guardada en el Keystore del teléfono" else "No disponible en este equipo: la base sigue sin cifrar") },
            )
            ListItem(headlineContent = { Text("Limpiar caché") }, supportingContent = { Text("Borra exportaciones temporales") }, modifier = Modifier.clickable { viewModel.clearCache() })
            ListItem(headlineContent = { Text("Papelera") }, modifier = Modifier.clickable(onClick = onOpenTrash))

            Header("Acerca de")
            ListItem(headlineContent = { Text("Versión") }, supportingContent = { Text(BuildConfig.VERSION_NAME) })
            ListItem(
                headlineContent = { Text("Privacidad") },
                supportingContent = { Text("Sin publicidad, sin cuentas y sin telemetría. La app no tiene permiso de Internet: tus documentos no salen del teléfono salvo que los compartas.") },
            )
            ListItem(
                headlineContent = { Text("Licencias de código abierto") },
                supportingContent = { Text("OpenCV (Apache 2.0), Tesseract y tessdata_fast (Apache 2.0), PdfBox-Android (Apache 2.0), ZXing (Apache 2.0), AndroidX y Jetpack Compose (Apache 2.0), Coil (Apache 2.0).") },
            )
        }
    }

    if (busy != null) {
        AlertDialog(onDismissRequest = {}, confirmButton = {}, title = { Text(busy!!) }, text = { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) })
    }

    if (restored) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Copia restaurada") },
            text = { Text("La app se reiniciará para cargar la biblioteca restaurada.") },
            confirmButton = {
                TextButton(onClick = {
                    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    context.startActivity(intent)
                    exitProcess(0)
                }) { Text("Reiniciar") }
            },
        )
    }

    if (pinDialog) {
        var pin by remember { mutableStateOf("") }
        var pin2 by remember { mutableStateOf("") }
        val valid = pin.length in 4..12 && pin.all { it.isDigit() } && pin == pin2
        AlertDialog(
            onDismissRequest = { pinDialog = false },
            title = { Text("PIN de 4 a 12 dígitos") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(12) }, label = { Text("PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                    OutlinedTextField(pin2, { pin2 = it.filter(Char::isDigit).take(12) }, label = { Text("Repite el PIN") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pin2.isNotEmpty() && pin != pin2)
                    Text("Si olvidas el PIN tendrás que borrar los datos de la app. Guarda una copia de seguridad.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(enabled = valid, onClick = { viewModel.setPin(pin); pinDialog = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { pinDialog = false }) { Text("Cancelar") } },
        )
    }

    backupDialog?.let { uri ->
        PasswordDialog(
            title = "Contraseña de la copia", hint = "Mínimo 6 caracteres. Sin ella no se podrá restaurar.", confirm = true,
            onOk = { viewModel.exportBackup(uri, it); backupDialog = null }, onCancel = { backupDialog = null },
        )
    }
    restoreDialog?.let { uri ->
        PasswordDialog(
            title = "Restaurar copia", hint = "Se reemplazará la biblioteca actual.", confirm = false,
            onOk = { viewModel.restoreBackup(uri, it); restoreDialog = null }, onCancel = { restoreDialog = null },
        )
    }
    autoTree?.let { tree ->
        PasswordDialog(
            title = "Contraseña de las copias automáticas", hint = "Mínimo 6 caracteres. Se guarda protegida en el Keystore del teléfono; la necesitarás para restaurar.", confirm = true,
            onOk = { viewModel.configureAutoBackup(tree, it, 7); autoTree = null }, onCancel = { autoTree = null },
        )
    }
    if (templateDialog) {
        var t by remember { mutableStateOf(s.nameTemplate) }
        AlertDialog(
            onDismissRequest = { templateDialog = false },
            title = { Text("Nombre automático") },
            text = { Column { OutlinedTextField(t, { t = it }, singleLine = true); Text("{fecha} se reemplaza por la fecha y hora.", style = MaterialTheme.typography.bodySmall) } },
            confirmButton = { TextButton(onClick = { viewModel.set { setNameTemplate(t.ifBlank { "Escaneo {fecha}" }) }; templateDialog = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { templateDialog = false }) { Text("Cancelar") } },
        )
    }
}

private fun langLabel(code: String) = when (code) {
    "spa+eng" -> "Español + inglés"; "spa" -> "Español"; "eng" -> "Inglés"; "por" -> "Portugués"
    "fra" -> "Francés"; "ita" -> "Italiano"; "deu" -> "Alemán"; "que" -> "Quechua"; else -> code
}

@Composable
private fun PasswordDialog(title: String, hint: String, confirm: Boolean, onOk: (String) -> Unit, onCancel: () -> Unit) {
    var p by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    val ok = if (confirm) p.length >= 6 && p == p2 else p.isNotEmpty()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(p, { p = it }, label = { Text("Contraseña") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (confirm) OutlinedTextField(p2, { p2 = it }, label = { Text("Repite la contraseña") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), isError = p2.isNotEmpty() && p != p2)
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = { onOk(p) }) { Text("Continuar") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancelar") } },
    )
}

@Composable
private fun Header(t: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp))
}

@Composable
private fun SwitchItem(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (subtitle != null) { { Text(subtitle) } } else null,
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    )
}

@Composable
private fun <T> ChipRow(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { FilterChip(selected = it == selected, onClick = { onSelect(it) }, label = { Text(label(it)) }) }
    }
}
