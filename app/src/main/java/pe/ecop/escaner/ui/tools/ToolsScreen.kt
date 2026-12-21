package pe.ecop.escaner.ui.tools

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private data class PlannedTool(val name: String, val phase: String)

private val planned = listOf(
    PlannedTool("Imágenes a PDF, tamaños de página y compresión", "Fase 3c"),
    PlannedTool("OCR y PDF con texto buscable", "Fase 4"),
    PlannedTool("Combinar, dividir, reordenar y rotar PDF", "Fase 4"),
    PlannedTool("Firmas, sellos, anotaciones y redacción", "Fase 4"),
    PlannedTool("Conversión a TXT, Word y Excel", "Fase 4"),
    PlannedTool("Contraseñas de PDF", "Fase 4"),
    PlannedTool("Bloqueo con PIN y huella, respaldo cifrado", "Fase 5"),
)

/** Lista informativa (sin botones) de lo que llegará; nada aquí simula una función. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen() {
    Scaffold(topBar = { TopAppBar(title = { Text("Herramientas") }) }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            item {
                Text(
                    "Estas herramientas se activarán en las próximas versiones:",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp),
                )
            }
            items(planned) { tool ->
                ListItem(
                    headlineContent = { Text(tool.name) },
                    supportingContent = { Text(tool.phase) },
                )
            }
        }
    }
}
