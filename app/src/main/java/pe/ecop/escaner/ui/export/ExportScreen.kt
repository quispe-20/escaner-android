package pe.ecop.escaner.ui.export

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import pe.ecop.escaner.engine.pdf.Orientation
import pe.ecop.escaner.engine.pdf.PaperSize
import pe.ecop.escaner.engine.pdf.PdfQuality
import pe.ecop.escaner.util.ExportFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(onBack: () -> Unit, viewModel: ExportViewModel = hiltViewModel()) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val ready by viewModel.ready.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val pageCount by viewModel.pageCount.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var pendingSave by remember { mutableStateOf<File?>(null) }
    var pendingTree by remember { mutableStateOf<List<File>>(emptyList()) }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(form.format.mime)) { uri ->
        val f = pendingSave
        if (uri != null && f != null) viewModel.saveTo(uri, f)
        pendingSave = null
    }
    val openTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && pendingTree.isNotEmpty()) viewModel.saveToTree(uri, pendingTree, form.format.mime)
        pendingTree = emptyList()
    }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(ready) {
        val r = ready ?: return@LaunchedEffect
        viewModel.consumeReady()
        when (r.action) {
            ExportAction.SHARE -> {
                context.startActivity(viewModel.exporter.shareIntent(r.files, r.mime))
                if (viewModel.quick) onBack()
            }
            ExportAction.SAVE -> if (r.files.size == 1) {
                pendingSave = r.files[0]; createDoc.launch(r.files[0].name)
            } else {
                pendingTree = r.files; openTree.launch(null)
            }
            ExportAction.PRINT -> (context as? Activity)?.let { viewModel.exporter.print(it, r.files[0], r.files[0].nameWithoutExtension) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (viewModel.quick) "Compartiendo…" else "Exportar") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Section("Formato")
                Chips(ExportFormat.entries, form.format, { it.label }) { f -> viewModel.update { it.copy(format = f) } }
                if (form.format.needsOcr) {
                    Text(
                        "Se usará el texto reconocido (OCR); las páginas sin OCR se reconocerán ahora. " +
                            if (form.format == ExportFormat.DOCX || form.format == ExportFormat.XLSX)
                                "Se conservan el texto y el orden de líneas, no el diseño exacto ni las imágenes." else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedTextField(
                    value = form.fileName, onValueChange = { v -> viewModel.update { it.copy(fileName = v) } },
                    label = { Text("Nombre del archivo") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.pageRange, onValueChange = { v -> viewModel.update { it.copy(pageRange = v) } },
                    label = { Text("Páginas (vacío = las $pageCount)") }, placeholder = { Text("Ejemplo: 1-3, 5") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )

                when (form.format) {
                    ExportFormat.PDF -> PdfOptionsForm(viewModel)
                    ExportFormat.JPG, ExportFormat.PNG, ExportFormat.WEBP, ExportFormat.ZIP, ExportFormat.LONG, ExportFormat.PPTX -> {
                        Section("Calidad de imagen")
                        Chips(listOf(60, 75, 90, 100), form.imageQuality, { if (it == 100) "Máxima" else "$it %" }) { q -> viewModel.update { it.copy(imageQuality = q) } }
                        Section("Resolución")
                        Chips(listOf(0, 3000, 2000, 1200), form.imageMaxSide, { if (it == 0) "Original" else "$it px" }) { s -> viewModel.update { it.copy(imageMaxSide = s) } }
                    }
                    else -> Unit
                }
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(onClick = { viewModel.run(ExportAction.SAVE) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Save, null); Text(" Guardar") }
                if (form.format == ExportFormat.PDF) {
                    OutlinedButton(onClick = { viewModel.run(ExportAction.PRINT) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Print, null); Text(" Imprimir") }
                }
                Button(onClick = { viewModel.run(ExportAction.SHARE) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Share, null); Text(" Compartir") }
            }
        }
    }

    busy?.let { b ->
        Dialog(onDismissRequest = {}) {
            Card {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(b.label, style = MaterialTheme.typography.titleMedium)
                    if (b.total > 0) {
                        LinearProgressIndicator(progress = { b.done.toFloat() / b.total }, modifier = Modifier.fillMaxWidth())
                        Text("${b.done} de ${b.total}")
                    } else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun PdfOptionsForm(vm: ExportViewModel) {
    val form by vm.form.collectAsStateWithLifecycle()
    val o = form.pdf
    Section("Tamaño de página")
    Chips(PaperSize.entries, o.paper, { it.label }) { p -> vm.updatePdf { it.copy(paper = p) } }
    if (o.paper == PaperSize.CUSTOM) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Ancho (mm)", o.customWidthMm, Modifier.weight(1f)) { v -> vm.updatePdf { it.copy(customWidthMm = v) } }
            NumberField("Alto (mm)", o.customHeightMm, Modifier.weight(1f)) { v -> vm.updatePdf { it.copy(customHeightMm = v) } }
        }
    }
    Section("Orientación")
    Chips(Orientation.entries, o.orientation, { it.label }) { v -> vm.updatePdf { it.copy(orientation = v) } }
    Section("Márgenes")
    Chips(listOf(0f, 5f, 10f, 20f), o.marginMm, { if (it == 0f) "Sin margen" else "${it.toInt()} mm" }) { v -> vm.updatePdf { it.copy(marginMm = v) } }
    Section("Calidad y compresión")
    Chips(PdfQuality.entries, o.quality, { it.label }) { v -> vm.updatePdf { it.copy(quality = v) } }
    Text(
        when (o.quality) {
            PdfQuality.LOSSLESS -> "Imágenes sin recomprimir: archivos grandes."
            else -> "JPEG ${o.quality.jpeg} %, hasta ${o.quality.dpi} ppp."
        },
        style = MaterialTheme.typography.bodySmall,
    )
    ListItem(
        headlineContent = { Text("Texto buscable (OCR)") },
        supportingContent = { Text("Permite buscar y seleccionar texto en el PDF") },
        trailingContent = { Switch(o.ocrLayer, { v -> vm.updatePdf { it.copy(ocrLayer = v) } }) },
    )
    ListItem(
        headlineContent = { Text("Numerar páginas") },
        trailingContent = { Switch(o.pageNumbers, { v -> vm.updatePdf { it.copy(pageNumbers = v) } }) },
    )
    OutlinedTextField(o.header ?: "", { v -> vm.updatePdf { it.copy(header = v) } }, label = { Text("Encabezado (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(o.footer ?: "", { v -> vm.updatePdf { it.copy(footer = v) } }, label = { Text("Pie de página (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(o.watermark ?: "", { v -> vm.updatePdf { it.copy(watermark = v) } }, label = { Text("Marca de agua (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(
        o.password ?: "", { v -> vm.updatePdf { it.copy(password = v.ifEmpty { null }) } },
        label = { Text("Contraseña para abrir (opcional)") }, singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NumberField(label: String, value: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    var text by remember { mutableStateOf(value.toInt().toString()) }
    OutlinedTextField(
        value = text, onValueChange = { t -> text = t; t.toFloatOrNull()?.takeIf { it in 20f..2000f }?.let(onChange) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun Section(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun <T> Chips(items: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item -> FilterChip(selected = item == selected, onClick = { onSelect(item) }, label = { Text(label(item)) }) }
    }
}
