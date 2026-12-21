package pe.ecop.escaner.ui.qr

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.io.File
import java.util.concurrent.Executors
import pe.ecop.escaner.ui.page.copy

private fun historyFile(c: Context) = File(c.filesDir, "qr_historial.txt")
private fun loadHistory(c: Context): List<String> =
    historyFile(c).takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() }?.map { it.replace("\\n", "\n") } ?: emptyList()
private fun saveHistory(c: Context, items: List<String>) =
    historyFile(c).writeText(items.take(30).joinToString("\n") { it.replace("\n", "\\n") })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var found by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(loadHistory(context)) }
    LaunchedEffect(Unit) { if (!granted) perm.launch(Manifest.permission.CAMERA) }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Código QR / barras") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } })
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                if (granted) {
                    val previewView = remember { PreviewView(context) }
                    val executor = remember { Executors.newSingleThreadExecutor() }
                    DisposableEffect(owner) {
                        val future = ProcessCameraProvider.getInstance(context)
                        val reader = MultiFormatReader().apply {
                            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to BarcodeFormat.entries.toList(), DecodeHintType.TRY_HARDER to true))
                        }
                        future.addListener({
                            val provider = future.get()
                            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                            val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                            analysis.setAnalyzer(executor) { img ->
                                try {
                                    if (found == null) {
                                        val plane = img.planes[0]
                                        val buf = plane.buffer
                                        val data = ByteArray(buf.remaining()).also { buf.get(it) }
                                        val source = PlanarYUVLuminanceSource(data, plane.rowStride, img.height, 0, 0, img.width, img.height, false)
                                        val result = try { reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))) } catch (e: NotFoundException) { null } finally { reader.reset() }
                                        if (result != null) {
                                            val text = result.text
                                            ContextCompat.getMainExecutor(context).execute {
                                                found = text
                                                history = (listOf(text) + history.filter { it != text }).take(30)
                                                saveHistory(context, history)
                                            }
                                        }
                                    }
                                } catch (_: Exception) {
                                } finally { img.close() }
                            }
                            runCatching {
                                provider.unbindAll()
                                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                            }
                        }, ContextCompat.getMainExecutor(context))
                        onDispose { runCatching { future.get().unbindAll() }; executor.shutdown() }
                    }
                    AndroidView({ previewView }, Modifier.fillMaxSize())
                } else Text("Se necesita permiso de cámara", modifier = Modifier.padding(24.dp))
            }
            Text("Historial", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 8.dp))
            LazyColumn(Modifier.heightIn(max = 220.dp)) {
                items(history) { h ->
                    ListItem(
                        headlineContent = { Text(h, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        trailingContent = { TextButton(onClick = { copy(context, h) }) { Text("Copiar") } },
                    )
                }
            }
        }
    }

    found?.let { text ->
        val isUrl = text.startsWith("http://") || text.startsWith("https://")
        AlertDialog(
            onDismissRequest = { found = null },
            title = { Text("Código leído") },
            text = { SelectionContainer { Text(text) } },
            confirmButton = {
                TextButton(onClick = { copy(context, text); found = null }) { Text("Copiar") }
                if (isUrl) TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(text))) }; found = null
                }) { Text("Abrir enlace") }
            },
            dismissButton = { TextButton(onClick = { found = null }) { Text("Seguir leyendo") } },
        )
    }
}
