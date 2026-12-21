package pe.ecop.escaner.ui.document

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.io.File
import pe.ecop.escaner.data.db.PageEntity
import pe.ecop.escaner.engine.imaging.ScanFilter
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.components.ConfirmDialog
import pe.ecop.escaner.ui.components.NameDialog
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(
    onBack: () -> Unit,
    onOpenPage: (Long) -> Unit,
    onExport: (Long) -> Unit,
    onQuickShare: (Long) -> Unit,
    onText: (Long) -> Unit,
    onAddPages: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    viewModel: DocumentViewModel = hiltViewModel(),
) {
    val doc by viewModel.document.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var renameError by remember { mutableStateOf<String?>(null) }
    var confirmTrash by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showTags by remember { mutableStateOf(false) }
    var showNote by remember { mutableStateOf(false) }
    val analysis by viewModel.analysis.collectAsStateWithLifecycle()
    val docTags by viewModel.docTags.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val lock = pe.ecop.escaner.ui.lock.rememberLockManager()
    var unlocked by remember { mutableStateOf(false) }
    val d0 = doc
    if (d0 != null && d0.locked && !unlocked && !lock.isItemUnlocked("doc:${d0.id}")) {
        pe.ecop.escaner.ui.lock.UnlockDialog(
            title = "Documento protegido",
            onUnlocked = { lock.markItemUnlocked("doc:${d0.id}"); unlocked = true },
            onCancel = onBack,
        )
        return
    }

    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() } }
    LaunchedEffect(Unit) { viewModel.loadFolders() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(doc?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { renaming = true })
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    IconButton(onClick = { viewModel.toggleFavorite() }) {
                        Icon(if (doc?.favorite == true) Icons.Filled.Star else Icons.Outlined.StarBorder, "Favorito")
                    }
                    IconButton(onClick = { onQuickShare(viewModel.docId) }) { Icon(Icons.Filled.IosShare, "Compartir PDF") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Más opciones") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Exportar…") }, onClick = { menu = false; onExport(viewModel.docId) })
                            DropdownMenuItem(text = { Text("Texto reconocido (OCR)") }, onClick = { menu = false; onText(viewModel.docId) })
                            DropdownMenuItem(text = { Text("Reconocer texto de todas las páginas") }, onClick = { menu = false; viewModel.ocrAll(force = true) })
                            DropdownMenuItem(text = { Text("Aplicar filtro a todas") }, onClick = { menu = false; showFilters = true })
                            DropdownMenuItem(text = { Text("Renombrar") }, onClick = { menu = false; renaming = true })
                            DropdownMenuItem(text = { Text("Mover a carpeta") }, onClick = { menu = false; viewModel.loadFolders(); showMove = true })
                            DropdownMenuItem(text = { Text("Duplicar documento") }, onClick = { menu = false; viewModel.duplicateDocument(onOpenDocument) })
                            DropdownMenuItem(text = { Text("Etiquetas") }, onClick = { menu = false; showTags = true })
                            DropdownMenuItem(text = { Text("Nota") }, onClick = { menu = false; showNote = true })
                            DropdownMenuItem(text = { Text("Analizar datos (RUC, fechas, importes)") }, onClick = { menu = false; viewModel.analyze() })
                            DropdownMenuItem(text = { Text("Enderezar todas las páginas") }, onClick = { menu = false; viewModel.deskewAll() })
                            DropdownMenuItem(text = { Text("Crear contacto (tarjeta de visita)") }, onClick = {
                                menu = false
                                scope.launch {
                                    runCatching {
                                        val vcf = java.io.File(ctx.cacheDir, "exportados/contacto.vcf").apply { parentFile?.mkdirs(); writeText(viewModel.vCard()) }
                                        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".archivos", vcf)
                                        ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "text/x-vcard")
                                            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                    }
                                }
                            })
                            DropdownMenuItem(
                                text = { Text(if (doc?.locked == true) "Quitar protección" else "Proteger con PIN") },
                                onClick = { menu = false; viewModel.setProtected(doc?.locked != true) },
                            )
                            DropdownMenuItem(text = { Text("Propiedades") }, onClick = { menu = false; showInfo = true })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Mover a la papelera", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; confirmTrash = true })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.startAddPages(); onAddPages() },
                icon = { Icon(Icons.Filled.AddAPhoto, null) },
                text = { Text("Agregar páginas") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            doc?.let { d ->
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${Formats.pages(d.pageCount)} · ${Formats.size(d.sizeBytes)} · " + when (d.ocrState) {
                            2 -> "texto reconocido"; 1 -> "texto parcial"; else -> "sin OCR"
                        },
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onText(viewModel.docId) }) {
                        Icon(Icons.AutoMirrored.Filled.TextSnippet, null); Text(" Texto")
                    }
                }
            }
            if (docTags.isNotEmpty() || !doc?.note.isNullOrBlank()) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    if (docTags.isNotEmpty()) Text("Etiquetas: " + docTags.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodySmall)
                    doc?.note?.takeIf { it.isNotBlank() }?.let { Text("Nota: $it", style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(pages, key = { _, p -> p.id }) { i, p ->
                    PageCard(i, p, pages.size, onOpen = { onOpenPage(p.id) }, viewModel)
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

    if (renaming) {
        NameDialog(
            title = "Renombrar documento", initial = doc?.title ?: "", confirmLabel = "Guardar", error = renameError,
            onConfirm = { viewModel.renameTo(it, onError = { e -> renameError = e }, onOk = { renaming = false; renameError = null }) },
            onDismiss = { renaming = false; renameError = null },
        )
    }
    if (confirmTrash) {
        ConfirmDialog(
            title = "¿Mover a la papelera?",
            message = "Podrás restaurarlo durante 30 días desde Documentos › Papelera.",
            confirmLabel = "Mover",
            onConfirm = { confirmTrash = false; viewModel.moveToTrash(onBack) },
            onDismiss = { confirmTrash = false },
        )
    }
    if (showFilters) {
        AlertDialog(
            onDismissRequest = { showFilters = false },
            title = { Text("Filtro para todas las páginas") },
            text = {
                LazyColumn {
                    items(ScanFilter.entries) { f ->
                        ListItem(headlineContent = { Text(f.label) }, modifier = Modifier.clickable { showFilters = false; viewModel.filterAll(f) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFilters = false }) { Text("Cerrar") } },
        )
    }
    if (showMove) {
        AlertDialog(
            onDismissRequest = { showMove = false },
            title = { Text("Mover a…") },
            text = {
                LazyColumn {
                    item { ListItem(headlineContent = { Text("Inicio (raíz)") }, modifier = Modifier.clickable { showMove = false; viewModel.moveTo(null) }) }
                    items(folders) { (f, path) ->
                        ListItem(headlineContent = { Text(path) }, modifier = Modifier.clickable { showMove = false; viewModel.moveTo(f.id) })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMove = false }) { Text("Cancelar") } },
        )
    }
    if (showTags) TagsDialog(viewModel, onDismiss = { showTags = false })
    if (showNote) {
        var text by remember { mutableStateOf(doc?.note ?: "") }
        AlertDialog(
            onDismissRequest = { showNote = false },
            title = { Text("Nota del documento") },
            text = { androidx.compose.material3.OutlinedTextField(text, { text = it }, minLines = 4, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { viewModel.saveNote(text); showNote = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { showNote = false }) { Text("Cancelar") } },
        )
    }
    analysis?.let { f ->
        AlertDialog(
            onDismissRequest = viewModel::closeAnalysis,
            title = { Text("Datos encontrados") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (f.isEmpty()) Text("No se encontraron RUC, fechas ni importes en el texto.")
                    f.summary().forEach { (k, v) -> Text("$k: $v") }
                    Text("Detección local por reglas: revisa los datos antes de usarlos.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = viewModel::applySuggestedTitle) { Text("Renombrar: ${pe.ecop.escaner.engine.export.DocAnalyzer.suggestTitle(f)}") } },
            dismissButton = { TextButton(onClick = viewModel::closeAnalysis) { Text("Cerrar") } },
        )
    }
    if (showInfo) {
        val d = doc
        val first = pages.firstOrNull()
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text("Propiedades") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (d != null) {
                        Text("Nombre: ${d.title}")
                        Text("Creado: ${Formats.date(d.createdAt)}")
                        Text("Modificado: ${Formats.date(d.updatedAt)}")
                        Text("Páginas: ${d.pageCount}")
                        Text("Tamaño: ${Formats.size(d.sizeBytes)} (originales + procesadas)")
                        Text("Formato: imágenes JPEG; se exporta a PDF u otros formatos")
                        if (first != null) Text("Resolución (pág. 1): ${first.width} × ${first.height} px")
                        Text("Ubicación: ${viewModel.folderPath()}")
                        Text("OCR: " + when (d.ocrState) { 2 -> "completo"; 1 -> "parcial"; else -> "no realizado" })
                        Text("Modo de escaneo: ${d.mode}")
                        d.docType?.let { Text("Tipo detectado: $it") }
                        Text("Protegido: " + if (d.locked) "sí" else "no")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Cerrar") } },
        )
    }
}

@Composable
private fun PageCard(index: Int, page: PageEntity, total: Int, onOpen: () -> Unit, vm: DocumentViewModel) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.clickable(onClick = onOpen)) {
        Box {
            AsyncImage(
                model = page.thumbPath?.let { File(it) },
                contentDescription = "Página ${index + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().aspectRatio(0.72f).padding(6.dp),
            )
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                if (page.annotated) Icon(Icons.Filled.Edit, "Con anotaciones", Modifier.padding(end = 2.dp))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Opciones de la página ${index + 1}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (index > 0) DropdownMenuItem(text = { Text("Mover antes") }, onClick = { menu = false; vm.movePage(page, -1) })
                        if (index < total - 1) DropdownMenuItem(text = { Text("Mover después") }, onClick = { menu = false; vm.movePage(page, 1) })
                        DropdownMenuItem(text = { Text("Duplicar") }, onClick = { menu = false; vm.duplicatePage(page) })
                        DropdownMenuItem(text = { Text("Eliminar") }, onClick = { menu = false; vm.deletePage(page) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TagsDialog(vm: DocumentViewModel, onDismiss: () -> Unit) {
    val all by vm.allTags.collectAsStateWithLifecycle()
    val current by vm.docTagIds.collectAsStateWithLifecycle()
    var selected by remember(current) { mutableStateOf(current.toSet()) }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Etiquetas") },
        text = {
            Column {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    items(all, key = { it.id }) { t ->
                        ListItem(
                            headlineContent = { Text(t.name) },
                            supportingContent = { Text("${t.count} documento(s)") },
                            leadingContent = { androidx.compose.material3.Checkbox(checked = t.id in selected, onCheckedChange = null) },
                            modifier = Modifier.clickable { selected = if (t.id in selected) selected - t.id else selected + t.id },
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(newName, { newName = it }, label = { Text("Nueva etiqueta") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(enabled = newName.isNotBlank(), onClick = {
                        vm.createTag(newName, selected) { id -> selected = selected + id }; newName = ""
                    }) { Text("Crear") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.setTags(selected.toList()); onDismiss() }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
