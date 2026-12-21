package pe.ecop.escaner.ui.page

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.io.File
import pe.ecop.escaner.engine.imaging.Adjustments
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.ui.components.ConfirmDialog
import pe.ecop.escaner.ui.components.CropEditor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScreen(
    onBack: () -> Unit,
    onAnnotate: (Long) -> Unit,
    viewModel: PageViewModel = hiltViewModel(),
) {
    val page by viewModel.page.collectAsStateWithLifecycle()
    val ocr by viewModel.ocr.collectAsStateWithLifecycle()
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val original by viewModel.original.collectAsStateWithLifecycle()
    val editQuad by viewModel.editQuad.collectAsStateWithLifecycle()
    val working by viewModel.working.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val siblings by viewModel.siblings.collectAsStateWithLifecycle()
    val pageId by viewModel.pageId.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var showOriginal by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }
    var selectingRegion by remember { mutableStateOf(false) }
    val regionText by viewModel.regionText.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(showOriginal) { if (showOriginal) viewModel.loadOriginal() }

    val index = siblings.indexOf(pageId)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (index >= 0) "Página ${index + 1} de ${siblings.size}" else "Página") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = { if (index > 0) viewModel.goTo(siblings[index - 1]) }, enabled = index > 0) {
                        Icon(Icons.Filled.ChevronLeft, "Página anterior")
                    }
                    IconButton(onClick = { if (index in 0 until siblings.lastIndex) viewModel.goTo(siblings[index + 1]) }, enabled = index in 0 until siblings.lastIndex) {
                        Icon(Icons.Filled.ChevronRight, "Página siguiente")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            TabRow(selectedTabIndex = tab.ordinal) {
                PageTab.entries.forEach { t ->
                    Tab(selected = t == tab, onClick = { viewModel.select(t) }, text = { Text(t.label) })
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202426)), contentAlignment = Alignment.Center) {
                val p = page
                when {
                    p == null -> CircularProgressIndicator()
                    tab == PageTab.CROP -> {
                        val o = original; val q = editQuad
                        if (o != null && q != null) CropEditor(o.first, q, onQuadChange = viewModel::setEditQuad)
                        else CircularProgressIndicator()
                    }
                    tab == PageTab.TEXT && selectingRegion -> RegionSelector(p.processedPath?.let { File(it) }) { l, t, r, b ->
                        selectingRegion = false; viewModel.ocrRegion(l, t, r, b)
                    }
                    tab == PageTab.TEXT -> TextPanel(ocr?.text, onRun = viewModel::runOcr, onSave = viewModel::saveText, onCopy = { copy(context, it) },
                        onRegion = { selectingRegion = true })
                    showOriginal && original != null -> Image(original!!.first.asImageBitmap(), "Original", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                    else -> ZoomableImage(p.processedPath?.let { File(it) })
                }
                working?.let {
                    Column(Modifier.background(Color.Black.copy(alpha = 0.6f)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(); Text(it, color = Color.White, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            when (tab) {
                PageTab.VIEW -> Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { viewModel.rotate(-90) }) { Icon(Icons.AutoMirrored.Filled.RotateLeft, "Girar a la izquierda") }
                    IconButton(onClick = { viewModel.rotate(90) }) { Icon(Icons.AutoMirrored.Filled.RotateRight, "Girar a la derecha") }
                    IconButton(onClick = { showOriginal = !showOriginal }) {
                        Icon(Icons.Filled.CompareArrows, if (showOriginal) "Ver procesada" else "Comparar con el original",
                            tint = if (showOriginal) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
                    }
                    TextButton(onClick = { onAnnotate(pageId) }) { Icon(Icons.Filled.Draw, null); Text(" Anotar / firmar") }
                    TextButton(onClick = { confirmRestore = true }) { Icon(Icons.Filled.Restore, null); Text(" Restaurar") }
                }
                PageTab.CROP -> Row(
                    Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = viewModel::detectEdges) { Icon(Icons.Filled.AutoFixHigh, "Detectar bordes") }
                    IconButton(onClick = viewModel::fullCrop) { Icon(Icons.Filled.CropFree, "Imagen completa") }
                    Box(Modifier.weight(1f))
                    OutlinedButton(onClick = { viewModel.select(PageTab.VIEW) }) { Text("Cancelar") }
                    Button(onClick = viewModel::applyCrop) { Text("Aplicar") }
                }
                PageTab.ADJUST -> page?.let { AdjustPanel(it, viewModel) }
                PageTab.TEXT -> Unit
            }
        }
    }

    regionText?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::clearRegionText,
            title = { Text("Texto de la zona") },
            text = { androidx.compose.foundation.text.selection.SelectionContainer { Text(t) } },
            confirmButton = { TextButton(onClick = { copy(context, t); viewModel.clearRegionText() }) { Text("Copiar") } },
            dismissButton = { TextButton(onClick = viewModel::clearRegionText) { Text("Cerrar") } },
        )
    }

    if (confirmRestore) {
        ConfirmDialog(
            title = "¿Restaurar la página?",
            message = "Se volverá a generar desde la foto original con el recorte y filtro actuales. Se perderán anotaciones, firmas y redacciones de esta página.",
            confirmLabel = "Restaurar",
            onConfirm = { confirmRestore = false; viewModel.restoreOriginal() },
            onDismiss = { confirmRestore = false },
        )
    }
}

@Composable
private fun ZoomableImage(file: File?) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    AsyncImage(
        model = file, contentDescription = "Página", contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().padding(8.dp)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
    )
}

@Composable
private fun AdjustPanel(p: pe.ecop.escaner.data.db.PageEntity, vm: PageViewModel) {
    var b by remember(p.id, p.brightness) { mutableFloatStateOf(p.brightness.toFloat()) }
    var c by remember(p.id, p.contrast) { mutableFloatStateOf(p.contrast) }
    var sat by remember(p.id, p.saturation) { mutableFloatStateOf(p.saturation) }
    var temp by remember(p.id, p.temperature) { mutableFloatStateOf(p.temperature.toFloat()) }
    var dn by remember(p.id, p.denoise) { mutableStateOf(p.denoise) }
    var rot by remember(p.id, p.fineRotation) { mutableFloatStateOf(p.fineRotation) }
    Column(Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ScanFilter.entries.forEach { f ->
                FilterChip(selected = f.id == p.filter, onClick = { vm.setFilter(f) }, label = { Text(f.label) })
            }
        }
        SliderRow("Brillo", b, -80f..80f) { b = it }
        SliderRow("Contraste", c, 0.5f..2f) { c = it }
        SliderRow("Saturación", sat, 0f..2f) { sat = it }
        SliderRow("Temperatura", temp, -50f..50f) { temp = it }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Reducir ruido", Modifier.weight(1f))
            androidx.compose.material3.Switch(dn, { dn = it })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { b = 0f; c = 1f; sat = 1f; temp = 0f; dn = false; vm.setAdjustments(Adjustments()) }) { Text("Restablecer") }
            Button(onClick = { vm.setAdjustments(Adjustments(b.toInt(), c, sat, temp.toInt(), dn)) }) { Text("Aplicar ajustes") }
        }
        SliderRow("Giro fino %.1f°".format(rot), rot, -20f..20f) { rot = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.autoDeskew() }) { Text("Enderezar automático") }
            Button(onClick = { vm.setFineRotation(rot) }) { Text("Aplicar giro") }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TextPanel(text: String?, onRun: () -> Unit, onSave: (String) -> Unit, onCopy: (String) -> Unit, onRegion: () -> Unit) {
    var edited by remember(text) { mutableStateOf(text ?: "") }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
        if (text == null) {
            Text("Esta página aún no tiene texto reconocido.", modifier = Modifier.padding(bottom = 12.dp))
            Button(onClick = onRun) { Text("Reconocer texto (OCR)") }
            OutlinedButton(onClick = onRegion, modifier = Modifier.padding(top = 8.dp)) { Text("Reconocer solo una zona") }
        } else {
            OutlinedTextField(
                value = edited, onValueChange = { edited = it },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                label = { Text("Texto reconocido (editable)") },
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onCopy(edited) }) { Icon(Icons.Filled.ContentCopy, null); Text(" Copiar") }
                OutlinedButton(onClick = onRun) { Text("De nuevo") }
                OutlinedButton(onClick = onRegion) { Text("Zona") }
                Button(onClick = { onSave(edited) }, enabled = edited != text) { Text("Guardar") }
            }
        }
    }
}

fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Texto", text))
}

/** Selección de un rectángulo sobre la imagen; devuelve fracciones 0–1. */
@Composable
private fun RegionSelector(file: File?, onSelected: (Float, Float, Float, Float) -> Unit) {
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    val bmp = remember(file) { file?.let { pe.ecop.escaner.engine.util.BitmapIo.decode(it, 1600) } }
    Column(Modifier.fillMaxSize()) {
        Text("Arrastra para marcar la zona a reconocer", color = Color.White, modifier = Modifier.padding(8.dp))
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (bmp == null) return@BoxWithConstraints
            val vw = constraints.maxWidth.toFloat(); val vh = constraints.maxHeight.toFloat()
            val sc = minOf(vw / bmp.width, vh / bmp.height)
            val dw = bmp.width * sc; val dh = bmp.height * sc
            val ox = (vw - dw) / 2; val oy = (vh - dh) / 2
            val image = remember(bmp) { bmp.asImageBitmap() }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start = it; end = it },
                    onDrag = { ch, _ -> ch.consume(); end = ch.position },
                    onDragEnd = {
                        val s0 = start; val e0 = end
                        if (s0 != null && e0 != null) {
                            fun fx(x: Float) = ((x - ox) / dw).coerceIn(0f, 1f)
                            fun fy(y: Float) = ((y - oy) / dh).coerceIn(0f, 1f)
                            if (kotlin.math.abs(e0.x - s0.x) > 20 && kotlin.math.abs(e0.y - s0.y) > 20) onSelected(fx(s0.x), fy(s0.y), fx(e0.x), fy(e0.y))
                        }
                    },
                )
            }) {
                drawImage(image, dstOffset = androidx.compose.ui.unit.IntOffset(ox.toInt(), oy.toInt()), dstSize = androidx.compose.ui.unit.IntSize(dw.toInt(), dh.toInt()))
                val s0 = start; val e0 = end
                if (s0 != null && e0 != null) {
                    drawRect(Color(0x55E39B26), topLeft = Offset(minOf(s0.x, e0.x), minOf(s0.y, e0.y)),
                        size = androidx.compose.ui.geometry.Size(kotlin.math.abs(e0.x - s0.x), kotlin.math.abs(e0.y - s0.y)))
                }
            }
        }
    }
}
