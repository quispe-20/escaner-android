package pe.ecop.escaner.ui.scan

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoMode
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import java.util.concurrent.Executors
import kotlin.math.max
import kotlinx.coroutines.launch
import pe.ecop.escaner.scan.ScanMode

@Composable
fun ScanScreen(
    onReview: () -> Unit,
    onClose: () -> Unit,
    onQr: () -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        viewModel.importFromGallery(uris) { onReview() }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraContent(viewModel, onReview)
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    "Para escanear se necesita permiso de cámara. También puedes importar fotos de la galería.",
                    color = Color.White, textAlign = TextAlign.Center,
                )
                Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Permitir cámara") }
            }
        }

        // Barra superior
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Cerrar", tint = Color.White) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onQr) { Icon(Icons.Filled.QrCodeScanner, "Leer código QR", tint = Color.White) }
            IconButton(onClick = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Icon(Icons.Filled.PhotoLibrary, "Importar de la galería", tint = Color.White) }
        }
    }
}

@Composable
private fun CameraContent(viewModel: ScanViewModel, onReview: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val detection by viewModel.detection.collectAsStateWithLifecycle()
    val stability by viewModel.stability.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val autoOverride by viewModel.autoCapture.collectAsStateWithLifecycle()
    val autoDefault by viewModel.autoCaptureDefault.collectAsStateWithLifecycle()
    val autoOn = (autoOverride ?: autoDefault) && mode != ScanMode.PHOTO
    val snackbar = remember { SnackbarHostState() }

    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var showExposure by remember { mutableStateOf(false) }
    var exposure by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(0f) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                    .build()
            ).build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    fun takePhoto() {
        if (viewModel.busy.value) return
        viewModel.setBusy(true)
        val file = viewModel.newCaptureFile()
        imageCapture.flashMode = flashMode
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    viewModel.onCaptured(file) { goReview -> if (goReview) onReview() }
                }
                override fun onError(exception: ImageCaptureException) {
                    viewModel.onCaptureError(exception.message ?: "desconocido")
                }
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val selector43 = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
            val preview = Preview.Builder().setResolutionSelector(selector43).build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                        .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build()
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(analysisExecutor) { proxy ->
                try {
                    val raw = proxy.toBitmap()
                    val rot = proxy.imageInfo.rotationDegrees
                    val frame = if (rot != 0) {
                        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
                    } else raw
                    if (viewModel.onFrame(frame)) {
                        scope.launch { takePhoto() }
                    }
                    if (frame !== raw) frame.recycle()
                    raw.recycle()
                } catch (_: Exception) {
                } finally {
                    proxy.close()
                }
            }
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis,
                )
            } catch (e: Exception) {
                viewModel.onCaptureError(e.message ?: "no se pudo abrir la cámara")
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { providerFuture.get().unbindAll() }
        }
    }
    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); viewModel.consumeMessage() }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                previewView.apply {
                    setOnTouchListener { v, ev ->
                        if (ev.action == android.view.MotionEvent.ACTION_UP) {
                            // Tocar para enfocar y medir la exposición en ese punto.
                            val point = meteringPointFactory.createPoint(ev.x, ev.y)
                            camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                            v.performClick()
                        }
                        true
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Contorno del documento detectado
        Canvas(Modifier.fillMaxSize()) {
            val q = detection.quad ?: return@Canvas
            val fw = detection.frameW.toFloat(); val fh = detection.frameH.toFloat()
            val scale = max(size.width / fw, size.height / fh)
            val ox = (size.width - fw * scale) / 2; val oy = (size.height - fh * scale) / 2
            fun map(x: Float, y: Float) = Offset(ox + x * fw * scale, oy + y * fh * scale)
            val pts = q.points.map { map(it.x, it.y) }
            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close()
            }
            val color = if (stability >= 1f) Color(0xFF4CAF50) else Color(0xFFE39B26)
            drawPath(path, color.copy(alpha = 0.18f))
            drawPath(path, color, style = Stroke(width = 3.dp.toPx()))
        }

        // Controles inferiores
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f)).padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(viewModel.hint(), color = Color.White, modifier = Modifier.padding(top = 8.dp))
            if (showExposure) {
                val range = camera?.cameraInfo?.exposureState?.exposureCompensationRange
                if (range != null && range.lower < range.upper) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
                        Text("Exposición", color = Color.White, modifier = Modifier.width(90.dp))
                        Slider(
                            value = exposure,
                            onValueChange = {
                                exposure = it
                                camera?.cameraControl?.setExposureCompensationIndex(it.toInt())
                            },
                            valueRange = range.lower.toFloat()..range.upper.toFloat(),
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 24.dp)) {
                    Text("Zoom", color = Color.White, modifier = Modifier.width(90.dp))
                    Slider(value = zoom, onValueChange = {
                        zoom = it; camera?.cameraControl?.setLinearZoom(it)
                    })
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ScanMode.entries.forEach { m ->
                    FilterChip(
                        selected = m == mode,
                        onClick = { if (pages.isEmpty() || m.batch == mode.batch) viewModel.setMode(m) },
                        label = { Text(m.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = Color.White,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Miniatura y contador
                Box(Modifier.size(64.dp)) {
                    val last = pages.lastOrNull()
                    if (last != null) {
                        BadgedBox(badge = { Badge { Text("${pages.size}") } }) {
                            AsyncImage(
                                model = last.file, contentDescription = "Páginas capturadas",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                    .border(2.dp, Color.White, RoundedCornerShape(8.dp))
                                    .clickable { onReview() },
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        flashMode = when (flashMode) {
                            ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                            else -> ImageCapture.FLASH_MODE_OFF
                        }
                    }) {
                        Icon(
                            when (flashMode) {
                                ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn
                                ImageCapture.FLASH_MODE_AUTO -> Icons.Filled.FlashAuto
                                else -> Icons.Filled.FlashOff
                            },
                            "Flash", tint = Color.White,
                        )
                    }
                    // Disparador con anillo de estabilidad
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                        if (autoOn) {
                            CircularProgressIndicator(
                                progress = { stability }, modifier = Modifier.size(84.dp),
                                color = Color(0xFF4CAF50), strokeWidth = 4.dp,
                            )
                        }
                        Box(
                            Modifier.size(70.dp).clip(CircleShape).background(Color.White)
                                .border(4.dp, Color.Black.copy(alpha = 0.3f), CircleShape)
                                .clickable(enabled = !busy) { takePhoto() },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(32.dp))
                        }
                    }
                    IconButton(onClick = { viewModel.toggleAutoCapture() }) {
                        Icon(Icons.Filled.AutoMode, if (autoOn) "Desactivar captura automática" else "Activar captura automática",
                            tint = if (autoOn) Color(0xFF4CAF50) else Color.White)
                    }
                    IconButton(onClick = { showExposure = !showExposure }) {
                        Icon(Icons.Filled.WbSunny, "Exposición y zoom", tint = if (showExposure) Color(0xFFE39B26) else Color.White)
                    }
                }
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    if (pages.isNotEmpty() && mode.batch) {
                        IconButton(onClick = onReview, modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary)) {
                            Icon(Icons.Filled.Check, "Terminar y revisar", tint = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.Center))
    }
}
