package pe.ecop.escaner.ui.review

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pe.ecop.escaner.engine.imaging.Quad
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.scan.CapturedPage
import pe.ecop.escaner.scan.ScanMode
import pe.ecop.escaner.ui.components.CropEditor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    onAddMore: () -> Unit,
    onSaved: (Long) -> Unit,
    onDiscarded: () -> Unit,
    viewModel: ReviewViewModel = hiltViewModel(),
) {
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val processed by viewModel.processed.collectAsStateWithLifecycle()
    val saving by viewModel.saving.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var confirmDiscard by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }

    BackHandler(enabled = saving == null) { onAddMore() }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it); viewModel.consumeError() } }
    LaunchedEffect(pages.isEmpty()) { if (pages.isEmpty() && saving == null) onAddMore() }
    LaunchedEffect(pager.currentPage) { viewModel.hideProcessed() }

    val current = pages.getOrNull(pager.currentPage)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Revisar · ${if (pages.isEmpty()) 0 else pager.currentPage + 1}/${pages.size}") },
                navigationIcon = { IconButton(onClick = onAddMore) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a la cámara") } },
                actions = { TextButton(onClick = { confirmDiscard = true }) { Text("Descartar") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (viewModel.mode == ScanMode.ID_CARD) {
                Text(
                    "Se colocarán anverso y reverso en una hoja A4 a tamaño real (cada 2 fotos = 1 hoja).",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else if (viewModel.mode == ScanMode.BOOK) {
                Text("Cada foto se separará en página izquierda y derecha.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            }
            HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = processed == null) { index ->
                val page = pages.getOrNull(index) ?: return@HorizontalPager
                PageCropper(page, viewModel, showProcessed = index == pager.currentPage && processed != null)
            }
            if (current != null) {
                if (current.blurry) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.tertiary)
                        Text(" Foto posiblemente borrosa", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    IconButton(onClick = { if (pager.currentPage > 0) { viewModel.move(pager.currentPage, pager.currentPage - 1); scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } } }) {
                        Icon(Icons.Filled.ChevronLeft, "Mover a la izquierda")
                    }
                    IconButton(onClick = { viewModel.rotate(current, -90) }) { Icon(Icons.AutoMirrored.Filled.RotateLeft, "Girar a la izquierda") }
                    IconButton(onClick = { viewModel.rotate(current, 90) }) { Icon(Icons.AutoMirrored.Filled.RotateRight, "Girar a la derecha") }
                    IconButton(onClick = { viewModel.autoDetect(current) }) { Icon(Icons.Filled.AutoFixHigh, "Detectar bordes") }
                    IconButton(onClick = { viewModel.fullImage(current) }) { Icon(Icons.Filled.CropFree, "Usar la imagen completa") }
                    IconButton(onClick = { if (processed == null) viewModel.showProcessed(current) else viewModel.hideProcessed() }) {
                        Icon(if (processed == null) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                            if (processed == null) "Ver resultado" else "Volver al recorte")
                    }
                    IconButton(onClick = { viewModel.delete(current) }) { Icon(Icons.Filled.Delete, "Eliminar esta foto") }
                    IconButton(onClick = { if (pager.currentPage < pages.lastIndex) { viewModel.move(pager.currentPage, pager.currentPage + 1); scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } } }) {
                        Icon(Icons.Filled.ChevronRight, "Mover a la derecha")
                    }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ScanFilter.entries.forEach { f ->
                        FilterChip(
                            selected = current.filter == f,
                            onClick = {
                                viewModel.setFilter(current, f)
                                if (processed != null) viewModel.showProcessed(current.copy(filter = f))
                            },
                            label = { Text(f.label) },
                        )
                    }
                }
                if (pages.size > 1) {
                    TextButton(onClick = { viewModel.setFilterAll(current.filter) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text("Aplicar «${current.filter.label}» a todas")
                    }
                }
            }
            if (!viewModel.addingToExisting) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it }, singleLine = true,
                    label = { Text("Nombre (opcional)") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onAddMore, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.AddAPhoto, null); Text("  Agregar")
                }
                Button(onClick = { viewModel.save(title) { onSaved(it) } }, modifier = Modifier.weight(1f), enabled = pages.isNotEmpty()) {
                    Text(if (viewModel.addingToExisting) "Agregar al documento" else "Guardar")
                }
            }
        }
    }

    saving?.let { s ->
        Dialog(onDismissRequest = {}) {
            Card {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(s.stage, style = MaterialTheme.typography.titleMedium)
                    if (s.total > 0 && s.done > 0) {
                        LinearProgressIndicator(progress = { s.done.toFloat() / s.total }, modifier = Modifier.fillMaxWidth())
                        Text("${s.done} de ${s.total}")
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("¿Descartar las fotos?") },
            text = { Text("Se eliminarán las ${pages.size} foto(s) sin guardar.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; viewModel.discardAll(); onDiscarded() }) { Text("Descartar", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun PageCropper(page: CapturedPage, viewModel: ReviewViewModel, showProcessed: Boolean) {
    val processed by viewModel.processed.collectAsStateWithLifecycle()
    val preview by produceState<PreviewImage?>(null, page.id) { value = viewModel.preview(page) }
    Box(Modifier.fillMaxSize().background(Color(0xFF202426)).padding(12.dp), contentAlignment = Alignment.Center) {
        val p = preview
        val proc = processed
        when {
            p == null -> CircularProgressIndicator()
            showProcessed && proc != null -> Image(
                proc.asImageBitmap(), "Resultado", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            )
            page.quad == null -> Image(p.bitmap.asImageBitmap(), "Foto", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else -> {
                // El recorte se edita sin girar; el giro se aplica al guardar.
                val q = page.quad.scale(p.factor)
                CropEditor(
                    bitmap = p.bitmap,
                    quad = q,
                    onQuadChange = { nq: Quad -> viewModel.updateQuad(page, nq, p.factor) },
                )
            }
        }
        if (page.rotation != 0 && !showProcessed) {
            Text("Giro: ${page.rotation}°", color = Color.White, modifier = Modifier.align(Alignment.TopStart).size(120.dp, 24.dp))
        }
    }
}
