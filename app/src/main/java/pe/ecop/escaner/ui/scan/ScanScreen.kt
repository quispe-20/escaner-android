package pe.ecop.escaner.ui.scan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import pe.ecop.escaner.ui.components.EmptyState

/**
 * Fase 3a: la cámara todavía no está implementada. La pantalla lo dice claramente
 * en lugar de simular un escaneo. Se reemplaza en la Fase 3b.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen() {
    Scaffold(topBar = { TopAppBar(title = { Text("Escanear") }) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(
                icon = Icons.Filled.DocumentScanner,
                title = "Escáner en desarrollo",
                message = "La cámara con detección de bordes, recorte y filtros llega en la próxima versión (Fase 3b).",
            )
        }
    }
}
