package pe.ecop.escaner.ui.annotate

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.io.File
import kotlin.math.min

private val palette = listOf(0xFF1A237E, 0xFF000000, 0xFFC62828, 0xFF2E7D32, 0xFFF9A825, 0xFFFFFFFF).map { it.toInt() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotateScreen(onDone: () -> Unit, viewModel: AnnotateViewModel = hiltViewModel()) {
    val bg by viewModel.background.collectAsStateWithLifecycle()
    val ops by viewModel.ops.collectAsStateWithLifecycle()
    val tool by viewModel.tool.collectAsStateWithLifecycle()
    val color by viewModel.color.collectAsStateWithLifecycle()
    val width by viewModel.width.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var textAt by remember { mutableStateOf<NPoint?>(null) }
    var pickSignature by remember { mutableStateOf<NPoint?>(null) }
    var confirmExit by remember { mutableStateOf(false) }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Anotar") },
                navigationIcon = { IconButton(onClick = { if (ops.isEmpty()) onDone() else confirmExit = true }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = viewModel::undo, enabled = ops.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.Undo, "Deshacer") }
                    IconButton(onClick = viewModel::redo) { Icon(Icons.AutoMirrored.Filled.Redo, "Rehacer") }
                    Button(onClick = { viewModel.save(onDone) }, enabled = !saving, modifier = Modifier.padding(end = 8.dp)) { Text("Guardar") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color(0xFF202426)), contentAlignment = Alignment.Center) {
                val b = bg
                if (b == null) CircularProgressIndicator()
                else DrawingSurface(b, ops, tool, color, width, active, viewModel,
                    onTextAt = { textAt = it }, onSignatureAt = { pickSignature = it })
                if (saving) CircularProgressIndicator()
            }
            if (tool == Tool.ERASE) {
                Text(
                    "Pinta sobre manchas, sellos o escritura a mano: al guardar se rellenan con el fondo cercano.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (tool == Tool.DATE) {
                Text("Toca donde quieras poner la fecha de hoy.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            }
            if (tool == Tool.REDACT) {
                TextButton(onClick = viewModel::autoRedact, modifier = Modifier.padding(horizontal = 4.dp)) { Text("Detectar datos personales (DNI, RUC, teléfonos, correos)") }
                Text(
                    "Las zonas ocultas se graban en la imagen y también reemplazan la foto original: no se podrán recuperar.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (active >= 0) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tamaño", Modifier.width(70.dp))
                    OutlinedButton(onClick = { viewModel.updateActive { scaleOp(it, 0.85f) } }) { Text("−") }
                    OutlinedButton(onClick = { viewModel.updateActive { scaleOp(it, 1.18f) } }, Modifier.padding(start = 8.dp)) { Text("+") }
                    TextButton(onClick = viewModel::clearActive) { Text("Listo") }
                    Text("Arrastra para mover", style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tool.entries.forEach { t -> FilterChip(selected = t == tool, onClick = { viewModel.setTool(t) }, label = { Text(t.label) }) }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                palette.forEach { c ->
                    Box(
                        Modifier.padding(end = 8.dp).size(28.dp).clip(CircleShape).background(Color(c))
                            .border(if (c == color) 3.dp else 1.dp, if (c == color) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                            .clickable { viewModel.setColor(c) },
                    )
                }
                Slider(value = width, onValueChange = viewModel::setWidth, valueRange = 0.0015f..0.02f, modifier = Modifier.weight(1f))
            }
        }
    }

    textAt?.let { at ->
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { textAt = null },
            title = { Text("Agregar texto") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Texto") }) },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) viewModel.add(Annotation.Text(text, at, (width * 8f).coerceIn(0.015f, 0.08f), color), activate = true)
                    textAt = null
                }) { Text("Agregar") }
            },
            dismissButton = { TextButton(onClick = { textAt = null }) { Text("Cancelar") } },
        )
    }

    pickSignature?.let { at ->
        SignaturePicker(viewModel, onPick = { file ->
            val img = viewModel.image(file)
            val aspect = if (img != null && img.width > 0) img.height.toFloat() / img.width else 0.4f
            val bgB = viewModel.background.value
            val pageAspect = if (bgB != null) bgB.width.toFloat() / bgB.height else 0.7f
            val w = 0.32f; val h = w * aspect * pageAspect
            viewModel.add(Annotation.Image(file, NRect(at.x - w / 2, at.y - h / 2, at.x + w / 2, at.y + h / 2)), activate = true)
            pickSignature = null
        }, onDismiss = { pickSignature = null })
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("¿Salir sin guardar?") },
            text = { Text("Se perderán las anotaciones no guardadas.") },
            confirmButton = { TextButton(onClick = { confirmExit = false; onDone() }) { Text("Salir") } },
            dismissButton = { TextButton(onClick = { confirmExit = false }) { Text("Seguir editando") } },
        )
    }
}

private fun scaleOp(op: Annotation, f: Float): Annotation = when (op) {
    is Annotation.Image -> op.copy(rect = op.rect.scaled(f))
    is Annotation.Text -> op.copy(size = (op.size * f).coerceIn(0.008f, 0.2f))
    else -> op
}

private fun bounds(op: Annotation): NRect? = when (op) {
    is Annotation.Image -> op.rect.normalized()
    is Annotation.Text -> NRect(op.at.x, op.at.y - op.size, op.at.x + op.size * op.text.length * 0.6f, op.at.y + op.size * 0.3f)
    else -> null
}

@Composable
private fun DrawingSurface(
    bg: Bitmap, ops: List<Annotation>, tool: Tool, color: Int, width: Float, active: Int,
    vm: AnnotateViewModel, onTextAt: (NPoint) -> Unit, onSignatureAt: (NPoint) -> Unit,
) {
    val image = remember(bg) { bg.asImageBitmap() }
    val currentTool by rememberUpdatedState(tool)
    val currentColor by rememberUpdatedState(color)
    val currentWidth by rememberUpdatedState(width)
    val currentActive by rememberUpdatedState(active)
    val currentOps by rememberUpdatedState(ops)

    BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
        val vw = constraints.maxWidth.toFloat(); val vh = constraints.maxHeight.toFloat()
        val scale = min(vw / bg.width, vh / bg.height)
        val dw = bg.width * scale; val dh = bg.height * scale
        val ox = (vw - dw) / 2; val oy = (vh - dh) / 2
        fun norm(o: Offset) = NPoint(((o.x - ox) / dw).coerceIn(0f, 1f), ((o.y - oy) / dh).coerceIn(0f, 1f))

        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(bg) {
                    detectTapGestures { o ->
                        val p = norm(o)
                        when (currentTool) {
                            Tool.TEXT -> onTextAt(p)
                            Tool.DATE -> vm.add(Annotation.Text(java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("es", "PE")).format(java.util.Date()), p, (currentWidth * 8f).coerceIn(0.015f, 0.08f), currentColor), activate = true)
                            Tool.SIGNATURE -> onSignatureAt(p)
                            else -> vm.clearActive()
                        }
                    }
                }
                .pointerInput(bg) {
                    var moving = false
                    var start = NPoint(0f, 0f)
                    detectDragGestures(
                        onDragStart = { o ->
                            val p = norm(o); start = p
                            val act = currentOps.getOrNull(currentActive)
                            val b = act?.let { bounds(it) }
                            moving = b != null && p.x in b.left..b.right && p.y in b.top..b.bottom
                            if (!moving) when (currentTool) {
                                Tool.PEN -> vm.add(Annotation.Stroke(listOf(p), currentColor, currentWidth, false))
                                Tool.HIGHLIGHT -> vm.add(Annotation.Stroke(listOf(p), 0xFFF9D71C.toInt(), currentWidth * 5f, true))
                                Tool.RECT -> vm.add(Annotation.Shape(NRect(p.x, p.y, p.x, p.y), currentColor, currentWidth, false))
                                Tool.LINE -> vm.add(Annotation.Shape(NRect(p.x, p.y, p.x, p.y), currentColor, currentWidth, true))
                                Tool.REDACT -> vm.add(Annotation.Redact(NRect(p.x, p.y, p.x, p.y)))
                                Tool.ERASE -> vm.add(Annotation.Erase(listOf(p), currentWidth * 6f))
                                else -> Unit
                            }
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            val p = norm(change.position)
                            if (moving) {
                                val dx = amount.x / dw; val dy = amount.y / dh
                                vm.updateActive { op ->
                                    when (op) {
                                        is Annotation.Image -> op.copy(rect = op.rect.offset(dx, dy))
                                        is Annotation.Text -> op.copy(at = NPoint(op.at.x + dx, op.at.y + dy))
                                        else -> op
                                    }
                                }
                                return@detectDragGestures
                            }
                            when (val last = currentOps.lastOrNull()) {
                                is Annotation.Stroke -> if (currentTool == Tool.PEN || currentTool == Tool.HIGHLIGHT) vm.replaceLast(last.copy(points = last.points + p))
                                is Annotation.Shape -> if (currentTool == Tool.RECT || currentTool == Tool.LINE) vm.replaceLast(last.copy(rect = NRect(start.x, start.y, p.x, p.y)))
                                is Annotation.Redact -> if (currentTool == Tool.REDACT) vm.replaceLast(last.copy(rect = NRect(start.x, start.y, p.x, p.y)))
                                is Annotation.Erase -> if (currentTool == Tool.ERASE) vm.replaceLast(last.copy(points = last.points + p))
                                else -> Unit
                            }
                        },
                    )
                }
        ) {
            drawImage(image, dstOffset = IntOffset(ox.toInt(), oy.toInt()), dstSize = IntSize(dw.toInt(), dh.toInt()))
            drawIntoCanvas { c ->
                val nc = c.nativeCanvas
                nc.save()
                nc.translate(ox, oy)
                nc.clipRect(0f, 0f, dw, dh)
                ops.forEach { AnnotationRenderer.drawOne(nc, dw, dh, it) { f -> vm.image(f) } }
                nc.restore()
            }
            ops.getOrNull(active)?.let { bounds(it) }?.let { b ->
                drawRect(
                    Color(0xFFE39B26), topLeft = Offset(ox + b.left * dw, oy + b.top * dh),
                    size = androidx.compose.ui.geometry.Size((b.right - b.left) * dw, (b.bottom - b.top) * dh),
                    style = Stroke(width = 2f),
                )
            }
        }
    }
}

@Composable
private fun SignaturePicker(vm: AnnotateViewModel, onPick: (File) -> Unit, onDismiss: () -> Unit) {
    val items by vm.signatures.items.collectAsStateWithLifecycle()
    var drawing by remember { mutableStateOf(false) }
    val importSignature = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.importSignature(it, false) } }
    val importStamp = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { vm.importSignature(it, true) } }

    if (drawing) {
        SignaturePad(onSave = { b -> vm.saveDrawnSignature(b); drawing = false }, onCancel = { drawing = false })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Firmas y sellos") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (items.isEmpty()) Text("Aún no tienes firmas guardadas.")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items, key = { it.absolutePath }) { f ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(
                                model = f, contentDescription = "Firma",
                                modifier = Modifier.size(110.dp, 60.dp).background(Color.White).border(1.dp, Color.LightGray).clickable { onPick(f) },
                            )
                            IconButton(onClick = { vm.signatures.delete(f) }) { Icon(Icons.Filled.Delete, "Eliminar") }
                        }
                    }
                }
                OutlinedButton(onClick = { drawing = true }, modifier = Modifier.fillMaxWidth()) { Text("Dibujar firma nueva") }
                OutlinedButton(onClick = { importSignature.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Importar firma desde foto")
                }
                OutlinedButton(onClick = { importStamp.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Importar sello propio desde foto")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Panel para dibujar una firma con el dedo. */
@Composable
fun SignaturePad(onSave: (Bitmap) -> Unit, onCancel: () -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var inkBlue by remember { mutableStateOf(true) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val ink = if (inkBlue) Color(0xFF1A237E) else Color.Black

    Dialog(onDismissRequest = onCancel) {
        Column(Modifier.background(MaterialTheme.colorScheme.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Firma dentro del recuadro", style = MaterialTheme.typography.titleMedium)
            Box(Modifier.fillMaxWidth().height(220.dp).background(Color.White).border(1.dp, Color.Gray)) {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        canvasSize = IntSize(size.width, size.height)
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { ch, _ -> ch.consume(); current = current + ch.position },
                            onDragEnd = { strokes.add(current); current = emptyList() },
                        )
                    }
                ) {
                    (strokes + listOf(current)).forEach { s ->
                        for (i in 1 until s.size) drawLine(ink, s[i - 1], s[i], strokeWidth = 5f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = inkBlue, onClick = { inkBlue = true }, label = { Text("Azul") })
                FilterChip(selected = !inkBlue, onClick = { inkBlue = false }, label = { Text("Negro") }, modifier = Modifier.padding(start = 8.dp))
                Box(Modifier.weight(1f))
                TextButton(onClick = { strokes.clear() }) { Text("Borrar") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCancel) { Text("Cancelar") }
                Button(enabled = strokes.isNotEmpty(), onClick = {
                    // Se dibuja al doble de resolución para que la firma se vea nítida al imprimir.
                    val f = 2f
                    val bmp = Bitmap.createBitmap((canvasSize.width * f).toInt().coerceAtLeast(2), (canvasSize.height * f).toInt().coerceAtLeast(2), Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(bmp)
                    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        this.color = ink.toArgb(); strokeWidth = 5f * f; style = android.graphics.Paint.Style.STROKE
                        strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
                    }
                    strokes.forEach { s ->
                        val path = android.graphics.Path()
                        s.firstOrNull()?.let { path.moveTo(it.x * f, it.y * f) }
                        s.drop(1).forEach { path.lineTo(it.x * f, it.y * f) }
                        c.drawPath(path, p)
                    }
                    onSave(bmp)
                }) { Text("Guardar firma") }
            }
        }
    }
}
