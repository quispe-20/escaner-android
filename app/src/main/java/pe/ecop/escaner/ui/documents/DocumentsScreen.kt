package pe.ecop.escaner.ui.documents

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pe.ecop.escaner.domain.model.DocumentSummary
import pe.ecop.escaner.domain.model.Folder
import pe.ecop.escaner.domain.model.SortOrder
import pe.ecop.escaner.ui.common.Formats
import pe.ecop.escaner.ui.components.ConfirmDialog
import pe.ecop.escaner.ui.components.EmptyState
import pe.ecop.escaner.ui.components.NameDialog

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DocumentsScreen(
    onOpenTrash: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    viewModel: DocumentsViewModel = hiltViewModel(),
) {
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dialog by viewModel.dialog.collectAsStateWithLifecycle()
    val dialogError by viewModel.dialogError.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var sortMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = state.path.isNotEmpty()) { viewModel.goUp() }
    val tags by viewModel.tags.collectAsStateWithLifecycle()
    val tagFilter by viewModel.tagFilter.collectAsStateWithLifecycle()
    val taggedDocs by viewModel.taggedDocs.collectAsStateWithLifecycle()
    val lockMgr = pe.ecop.escaner.ui.lock.rememberLockManager()
    var pendingFolder by remember { mutableStateOf<Folder?>(null) }
    pendingFolder?.let { f ->
        pe.ecop.escaner.ui.lock.UnlockDialog("Carpeta protegida", onUnlocked = {
            lockMgr.markItemUnlocked("folder:${f.id}"); pendingFolder = null; viewModel.openFolder(f)
        }, onCancel = { pendingFolder = null })
    }
    val openFolderGuarded: (Folder) -> Unit = { f ->
        if (f.locked && !lockMgr.isItemUnlocked("folder:${f.id}")) pendingFolder = f else viewModel.openFolder(f)
    }

    LaunchedEffect(Unit) { viewModel.openRequests.collect { onOpenDocument(it) } }
    val shareFiles by viewModel.shareFiles.collectAsStateWithLifecycle()
    val sharing by viewModel.sharing.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(shareFiles) {
        if (shareFiles.isNotEmpty()) { ctx.startActivity(viewModel.exporter.shareIntent(shareFiles, "application/pdf")); viewModel.consumeShare() }
    }
    sharing?.let { androidx.compose.material3.AlertDialog(onDismissRequest = {}, confirmButton = {}, title = { Text(it) }, text = { androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth()) }) }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) TopAppBar(
                title = { Text("${selected.size} seleccionado(s)") },
                navigationIcon = { IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Outlined.Close, "Cancelar selección") } },
                actions = {
                    IconButton(onClick = { viewModel.shareSelected() }) { Icon(Icons.Outlined.Share, "Compartir como PDF") }
                    IconButton(onClick = viewModel::trashSelected) { Icon(Icons.Outlined.Delete, "Mover a la papelera") }
                },
            ) else TopAppBar(
                title = { Text(state.path.lastOrNull()?.name ?: "Documentos", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Ordenar")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(sortLabel(order)) },
                                    onClick = { viewModel.setSort(order); sortMenu = false },
                                    trailingIcon = { if (order == state.sort) Text("✓") },
                                )
                            }
                        }
                    }
                    IconButton(onClick = viewModel::toggleGrid) {
                        Icon(
                            if (state.grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                            contentDescription = if (state.grid) "Ver como lista" else "Ver como cuadrícula",
                        )
                    }
                    IconButton(onClick = onOpenTrash) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Papelera")
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.showDialog(DocumentsDialog.NewFolder) },
                icon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                text = { Text("Nueva carpeta") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Breadcrumbs(
                path = state.path,
                onRoot = viewModel::goToRoot,
                onLevel = viewModel::goToLevel,
            )
            HorizontalDivider()
            if (tags.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { t ->
                        androidx.compose.material3.FilterChip(
                            selected = tagFilter == t.id,
                            onClick = { viewModel.setTagFilter(if (tagFilter == t.id) null else t.id) },
                            label = { Text("${t.name} (${t.count})") },
                        )
                    }
                }
            }
            if (tagFilter != null) {
                LibraryList(DocumentsUiState(documents = taggedDocs, loading = false), viewModel, selected, openFolderGuarded)
                return@Column
            }
            when {
                state.loading -> Unit
                state.folders.isEmpty() && state.documents.isEmpty() -> EmptyState(
                    icon = Icons.Outlined.FolderOpen,
                    title = if (state.path.isEmpty()) "Tu biblioteca está vacía" else "Esta carpeta está vacía",
                    message = "Crea carpetas para organizar tus documentos. " +
                        "Los escaneos aparecerán aquí cuando el escáner esté disponible.",
                )
                state.grid -> LibraryGrid(state, viewModel, selected, openFolderGuarded)
                else -> LibraryList(state, viewModel, selected, openFolderGuarded)
            }
        }
    }

    when (val d = dialog) {
        null -> Unit
        DocumentsDialog.NewFolder -> NameDialog(
            title = "Nueva carpeta",
            initial = "",
            confirmLabel = "Crear",
            error = dialogError,
            onConfirm = viewModel::confirmNewFolder,
            onDismiss = viewModel::dismissDialog,
        )
        is DocumentsDialog.RenameFolder -> NameDialog(
            title = "Renombrar carpeta",
            initial = d.folder.name,
            confirmLabel = "Guardar",
            error = dialogError,
            onConfirm = { viewModel.confirmRenameFolder(d.folder, it) },
            onDismiss = viewModel::dismissDialog,
        )
        is DocumentsDialog.DeleteFolder -> ConfirmDialog(
            title = "¿Eliminar carpeta?",
            message = "Se eliminará «${d.folder.name}». Solo se pueden eliminar carpetas vacías.",
            confirmLabel = "Eliminar",
            onConfirm = { viewModel.confirmDeleteFolder(d.folder) },
            onDismiss = viewModel::dismissDialog,
        )
        is DocumentsDialog.RenameDocument -> NameDialog(
            title = "Renombrar documento",
            initial = d.doc.title,
            confirmLabel = "Guardar",
            error = dialogError,
            onConfirm = { viewModel.confirmRenameDocument(d.doc, it) },
            onDismiss = viewModel::dismissDialog,
        )
        is DocumentsDialog.TrashDocument -> ConfirmDialog(
            title = "¿Mover a la papelera?",
            message = "«${d.doc.title}» quedará en la papelera 30 días; puedes restaurarlo desde allí.",
            confirmLabel = "Mover",
            onConfirm = { viewModel.confirmTrashDocument(d.doc) },
            onDismiss = viewModel::dismissDialog,
        )
    }
}

@Composable
private fun Breadcrumbs(path: List<Folder>, onRoot: () -> Unit, onLevel: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onRoot) { Text("Inicio") }
        path.forEachIndexed { i, folder ->
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            TextButton(onClick = { onLevel(i) }, enabled = i < path.lastIndex) {
                Text(folder.name, maxLines = 1)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryList(state: DocumentsUiState, vm: DocumentsViewModel, selected: Set<Long>, openFolder: (Folder) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        items(state.folders, key = { "f${it.id}" }) { folder ->
            ListItem(
                modifier = Modifier.clickable { openFolder(folder) },
                leadingContent = { Icon(if (folder.locked) Icons.Outlined.Lock else Icons.Outlined.Folder, contentDescription = null) },
                headlineContent = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingContent = { FolderMenu(folder, vm) },
            )
        }
        items(state.documents, key = { "d${it.id}" }) { doc ->
            val isSel = doc.id in selected
            ListItem(
                modifier = Modifier.combinedClickable(
                    onClick = { if (selected.isNotEmpty()) vm.toggleSelect(doc.id) else vm.open(doc.id) },
                    onLongClick = { vm.toggleSelect(doc.id) },
                ),
                colors = if (isSel) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
                leadingContent = { Thumb(doc.thumbnailPath, 48) },
                headlineContent = { Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = { Text(Formats.documentLine(doc)) },
                trailingContent = { DocumentMenu(doc, vm) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGrid(state: DocumentsUiState, vm: DocumentsViewModel, selected: Set<Long>, openFolder: (Folder) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(state.folders, key = { "f${it.id}" }) { folder ->
            Card(modifier = Modifier.clickable { openFolder(folder) }) {
                Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Folder, contentDescription = null)
                    Text(
                        folder.name,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FolderMenu(folder, vm)
                }
            }
        }
        if (state.folders.isNotEmpty() && state.documents.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(4.dp)) }
        }
        items(state.documents, key = { "d${it.id}" }) { doc ->
            val isSel = doc.id in selected
            Card(
                modifier = Modifier.combinedClickable(
                    onClick = { if (selected.isNotEmpty()) vm.toggleSelect(doc.id) else vm.open(doc.id) },
                    onLongClick = { vm.toggleSelect(doc.id) },
                ),
                colors = if (isSel) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Box(Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) { Thumb(doc.thumbnailPath, 150) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            doc.title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        DocumentMenu(doc, vm)
                    }
                    Text(Formats.documentLine(doc), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun FolderMenu(folder: Folder, vm: DocumentsViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones de ${folder.name}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("Renombrar") }, onClick = {
                open = false; vm.showDialog(DocumentsDialog.RenameFolder(folder))
            })
            DropdownMenuItem(text = { Text(if (folder.locked) "Quitar protección" else "Proteger con PIN") }, onClick = {
                open = false; vm.setFolderProtected(folder, !folder.locked)
            })
            DropdownMenuItem(text = { Text("Eliminar") }, onClick = {
                open = false; vm.showDialog(DocumentsDialog.DeleteFolder(folder))
            })
        }
    }
}

@Composable
private fun DocumentMenu(doc: DocumentSummary, vm: DocumentsViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "Opciones de ${doc.title}") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(if (doc.favorite) "Quitar de favoritos" else "Agregar a favoritos") },
                leadingIcon = { Icon(if (doc.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = null) },
                onClick = { open = false; vm.toggleFavorite(doc) },
            )
            DropdownMenuItem(text = { Text("Renombrar") }, onClick = {
                open = false; vm.showDialog(DocumentsDialog.RenameDocument(doc))
            })
            DropdownMenuItem(text = { Text("Mover a la papelera") }, onClick = {
                open = false; vm.showDialog(DocumentsDialog.TrashDocument(doc))
            })
        }
    }
}

@Composable
private fun Thumb(path: String?, sizeDp: Int) {
    if (path == null) Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(sizeDp.dp / 2))
    else AsyncImage(model = java.io.File(path), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(sizeDp.dp))
}

private fun sortLabel(order: SortOrder) = when (order) {
    SortOrder.DATE_DESC -> "Más recientes"
    SortOrder.DATE_ASC -> "Más antiguos"
    SortOrder.NAME_ASC -> "Nombre (A–Z)"
    SortOrder.NAME_DESC -> "Nombre (Z–A)"
    SortOrder.SIZE_DESC -> "Tamaño"
    SortOrder.PAGES_DESC -> "Número de páginas"
}
