package pe.ecop.escaner.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewDay
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private fun iconFor(t: PdfTool): ImageVector = when (t) {
    PdfTool.MERGE -> Icons.Filled.CallMerge
    PdfTool.SPLIT -> Icons.Filled.CallSplit
    PdfTool.EXTRACT -> Icons.Filled.ContentCut
    PdfTool.DELETE -> Icons.Filled.DeleteSweep
    PdfTool.REORDER -> Icons.Filled.SwapVert
    PdfTool.ROTATE -> Icons.Filled.RotateRight
    PdfTool.COMPRESS -> Icons.Filled.Compress
    PdfTool.PROTECT -> Icons.Filled.Lock
    PdfTool.UNLOCK -> Icons.Filled.LockOpen
    PdfTool.DECORATE -> Icons.Filled.FormatListNumbered
    PdfTool.TO_IMAGES -> Icons.Filled.Image
    PdfTool.IMPORT_PDF -> Icons.Filled.FileOpen
    PdfTool.IMAGES_TO_PDF -> Icons.Filled.PhotoLibrary
    PdfTool.OCR_IMAGE -> Icons.AutoMirrored.Filled.TextSnippet
    PdfTool.LONG_IMAGE, PdfTool.PDF_LONG -> Icons.Filled.ViewDay
    PdfTool.TEXT_TO_PDF -> Icons.Filled.Article
    PdfTool.IMPORT_ZIP -> Icons.Filled.FolderZip
    PdfTool.COUNT -> Icons.Filled.Numbers
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(onTool: (String) -> Unit, onQr: () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text("Herramientas") }) }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            item {
                ListItem(
                    modifier = Modifier.clickable(onClick = onQr),
                    leadingContent = { Icon(Icons.Filled.QrCodeScanner, null) },
                    headlineContent = { Text("Leer código QR o de barras") },
                    supportingContent = { Text("Con la cámara, sin conexión") },
                )
            }
            items(PdfTool.entries) { t ->
                ListItem(
                    modifier = Modifier.clickable { onTool(t.id) },
                    leadingContent = { Icon(iconFor(t), null) },
                    headlineContent = { Text(t.title) },
                    supportingContent = { Text(t.description) },
                )
            }
            item {
                Text(
                    "Word, Excel o PowerPoint a PDF: esta app no incluye un motor de oficina (no es viable sin conexión con calidad fiel). " +
                        "Ábrelos en su app y usa Imprimir › Guardar como PDF; luego puedes importarlos aquí.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}
