package pe.ecop.escaner.ui.tools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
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
import pe.ecop.escaner.engine.pdf.PdfQuality
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.page.copy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolScreen(onBack: () -> Unit, onOpenDocument: (Long) -> Unit, viewModel: PdfToolsViewModel = hiltViewModel()) {
    val tool = viewModel.tool
    val inputs by viewModel.inputs.collectAsStateWithLifecycle()
    val pageCount by viewModel.pageCount.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val ocrText by viewModel.ocrText.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val range by viewModel.range.collectAsStateWithLifecycle()
    val chunk by viewModel.chunk.collectAsStateWithLifecycle()
    val degrees by viewModel.degrees.collectAsStateWithLifecycle()
    val password by viewModel.password.collectAsStateWithLifecycle()
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var pendingSave by remember { mutableStateOf<File?>(null) }
    var pendingTree by remember { mutableStateOf<ToolResult?>(null) }

    val pickPdfs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { viewModel.addInputs(it) }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> u?.let { viewModel.addInputs(listOf(it)) } }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { viewModel.addInputs(it) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> u?.let { viewModel.addInputs(listOf(it)) } }
    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val f = pendingSave; if (uri != null && f != null) viewModel.saveTo(uri, f); pendingSave = null
    }
    val openTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val r = pendingTree; if (uri != null && r != null) viewModel.saveToTree(uri, r.files, r.mime); pendingTree = null
    }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }

    fun pick() {
        when {
            tool.images && tool.multi -> pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            tool.images -> pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            tool == PdfTool.TEXT_TO_PDF -> pickPdfs.launch(arrayOf("text/plain", "text/markdown", "text/*", "application/octet-stream"))
            tool.multi -> pickPdfs.launch(arrayOf(tool.mime))
            else -> pickPdf.launch(arrayOf(tool.mime))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tool.title) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tool.description)
            OutlinedButton(onClick = { pick() }, modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    tool.images && tool.multi -> "Elegir imágenes"
                    tool.images -> "Elegir imagen"
                    tool == PdfTool.TEXT_TO_PDF -> "Elegir archivos de texto"
                    tool == PdfTool.IMPORT_ZIP -> "Elegir ZIP"
                    tool.multi -> if (inputs.isEmpty()) "Elegir PDF" else "Agregar más PDF"
                    else -> if (inputs.isEmpty()) "Elegir PDF" else "Cambiar PDF"
                })
            }
            inputs.forEachIndexed { i, (f, name) ->
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Description, null) },
                    headlineContent = { Text(name) },
                    supportingContent = { Text(Formats.size(f.length()) + if (!tool.images && i == 0 && pageCount > 0 && !tool.multi) " · $pageCount páginas" else "") },
                    trailingContent = {
                        Row {
                            if (tool.multi) {
                                IconButton(onClick = { viewModel.moveInput(i, -1) }) { Icon(Icons.Filled.ArrowUpward, "Subir") }
                                IconButton(onClick = { viewModel.moveInput(i, 1) }) { Icon(Icons.Filled.ArrowDownward, "Bajar") }
                            }
                            IconButton(onClick = { viewModel.removeInput(i) }) { Icon(Icons.Filled.Close, "Quitar") }
                        }
                    },
                )
            }

            when (tool) {
                PdfTool.SPLIT -> OutlinedTextField(chunk, { viewModel.chunk.value = it }, label = { Text("Páginas por archivo") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                PdfTool.EXTRACT, PdfTool.DELETE -> OutlinedTextField(range, { viewModel.range.value = it },
                    label = { Text("Páginas (ejemplo: 1-3, 5)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                PdfTool.REORDER -> OutlinedTextField(range, { viewModel.range.value = it },
                    label = { Text("Nuevo orden (ejemplo: 3,1,2,4-6)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                PdfTool.ROTATE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(90 to "90° derecha", 180 to "180°", 270 to "90° izquierda").forEach { (d, l) ->
                            FilterChip(selected = degrees == d, onClick = { viewModel.degrees.value = d }, label = { Text(l) })
                        }
                    }
                    OutlinedTextField(range, { viewModel.range.value = it }, label = { Text("Páginas (vacío = todas)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                PdfTool.COMPRESS -> Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfQuality.entries.filter { it != PdfQuality.LOSSLESS }.forEach { q ->
                        FilterChip(selected = quality == q, onClick = { viewModel.quality.value = q }, label = { Text("${q.label} (${q.dpi} ppp)") })
                    }
                }
                PdfTool.PROTECT, PdfTool.UNLOCK -> OutlinedTextField(
                    password, { viewModel.password.value = it },
                    label = { Text(if (tool == PdfTool.PROTECT) "Contraseña nueva (mínimo 4)" else "Contraseña actual del PDF") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                PdfTool.DECORATE -> {
                    ListItem(headlineContent = { Text("Numerar páginas") }, trailingContent = {
                        Switch(options.pageNumbers, { v -> viewModel.options.value = options.copy(pageNumbers = v) })
                    })
                    OutlinedTextField(options.header ?: "", { v -> viewModel.options.value = options.copy(header = v) }, label = { Text("Encabezado") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(options.footer ?: "", { v -> viewModel.options.value = options.copy(footer = v) }, label = { Text("Pie de página") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(options.watermark ?: "", { v -> viewModel.options.value = options.copy(watermark = v) }, label = { Text("Marca de agua") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                else -> Unit
            }

            Button(onClick = { viewModel.run(onOpenDocument) }, enabled = inputs.isNotEmpty() && busy == null, modifier = Modifier.fillMaxWidth()) {
                Text(when (tool) {
                    PdfTool.IMPORT_PDF, PdfTool.IMAGES_TO_PDF -> "Crear documento"
                    PdfTool.OCR_IMAGE -> "Reconocer texto"
                    else -> "Procesar"
                })
            }

            result?.let { r ->
                if (r.files.isEmpty()) { Card(Modifier.fillMaxWidth()) { Text("Listo: ${r.summary}", modifier = Modifier.padding(16.dp)) }; return@let }
                r.files.firstOrNull()?.takeIf { r.mime == "image/jpeg" && r.files.size == 1 }?.let { img ->
                    coil.compose.AsyncImage(img, "Resultado", modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp))
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Listo: ${r.summary}", style = MaterialTheme.typography.titleSmall)
                        r.files.take(5).forEach { Text("• ${it.name} (${Formats.size(it.length())})", style = MaterialTheme.typography.bodySmall) }
                        if (r.files.size > 5) Text("… y ${r.files.size - 5} más", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                if (r.files.size == 1 && r.mime == "application/pdf") { pendingSave = r.files[0]; createDoc.launch(r.files[0].name) }
                                else { pendingTree = r; openTree.launch(null) }
                            }) { Text("Guardar") }
                            Button(onClick = { context.startActivity(viewModel.exporter.shareIntent(r.files, r.mime)) }) { Text("Compartir") }
                        }
                    }
                }
            }

            ocrText?.let { t ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row {
                            Text("Texto reconocido", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { copy(context, t) }) { Icon(Icons.Filled.ContentCopy, "Copiar") }
                        }
                        SelectionContainer { Text(t) }
                    }
                }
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
