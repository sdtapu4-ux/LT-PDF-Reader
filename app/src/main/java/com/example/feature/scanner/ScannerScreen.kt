package com.example.feature.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.AppContainer
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.ocr.OcrLanguageMode
import com.example.scanner.OcrWordBox
import com.example.scanner.ScanEnhancementFilter
import com.example.scanner.ScanQuadCorners
import com.example.scanner.ScannedPageItem
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

@Composable
fun ScannerScreen(
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraEnabled by remember { mutableStateOf(false) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    var scannedPages by remember { mutableStateOf<List<ScannedPageItem>>(emptyList()) }
    var activePageIndex by remember { mutableIntStateOf(0) }
    var activePreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropInset by remember { mutableFloatStateOf(0.05f) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        cameraEnabled = granted
    }

    fun ingestRawImageFile(rawFile: File) {
        scope.launch {
            runCatching {
                val bmp = BitmapFactory.decodeFile(rawFile.absolutePath)
                    ?: throw IllegalStateException("Unable to decode image.")
                val corners = container.scannerEngine.detectDocumentCorners(bmp)
                val processedFile = File.createTempFile("scan_proc_", ".jpg", container.fileManager.tempDir)
                container.scannerEngine.processScannedBitmap(
                    source = bmp,
                    corners = corners,
                    rotationDegrees = 0,
                    filter = ScanEnhancementFilter.ENHANCED,
                    brightness = 0f,
                    contrast = 1.15f,
                    outputFile = processedFile
                )
                bmp.recycle()
                val item = ScannedPageItem(
                    id = UUID.randomUUID().toString(),
                    rawImageFile = rawFile,
                    processedImageFile = processedFile,
                    corners = corners
                )
                scannedPages = scannedPages + item
                activePageIndex = scannedPages.lastIndex
                activePreviewBitmap = BitmapFactory.decodeFile(processedFile.absolutePath)
                cameraEnabled = false
            }.onFailure {
                snackbarHostState.showSnackbar("Scan processing failed: ${it.message}")
            }
        }
    }

    fun reprocessActive(
        transform: (ScannedPageItem) -> ScannedPageItem
    ) {
        val current = scannedPages.getOrNull(activePageIndex) ?: return
        val updated = transform(current)
        scope.launch {
            val rawBmp = BitmapFactory.decodeFile(updated.rawImageFile.absolutePath) ?: return@launch
            val outFile = File.createTempFile("scan_re_", ".jpg", container.fileManager.tempDir)
            container.scannerEngine.processScannedBitmap(
                source = rawBmp,
                corners = updated.corners,
                rotationDegrees = updated.rotationDegrees,
                filter = updated.filter,
                brightness = updated.brightness,
                contrast = updated.contrast,
                outputFile = outFile
            )
            rawBmp.recycle()
            val finalItem = updated.copy(processedImageFile = outFile)
            scannedPages = scannedPages.mapIndexed { i, it -> if (i == activePageIndex) finalItem else it }
            activePreviewBitmap = BitmapFactory.decodeFile(outFile.absolutePath)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val tmp = container.fileManager.copyUriToTempFile(uri, "scan_in_", ".jpg")
                ingestRawImageFile(tmp)
            }
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "Document Scanner",
                    subtitle = "${scannedPages.size} page(s) scanned • Edge Detect & OCR",
                    onBack = onBack
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassCard(accentColor = CyanGlow) {
                        Text("Capture or Import Page", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        if (!hasCameraPermission) {
                            Text(
                                "Camera access is used solely to capture paper documents offline. You can also import photos without camera permission.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassPrimaryButton(
                                text = if (cameraEnabled) "Hide Camera" else "Camera Scan",
                                icon = Icons.Default.CameraAlt,
                                onClick = {
                                    if (hasCameraPermission) {
                                        cameraEnabled = !cameraEnabled
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import Photo")
                            }
                        }
                    }
                }

                if (cameraEnabled && hasCameraPermission) {
                    item {
                        GlassCard(accentColor = ElectricBlue, contentPadding = PaddingValues(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        val previewView = PreviewView(ctx)
                                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                                        cameraProviderFuture.addListener({
                                            val provider = cameraProviderFuture.get()
                                            val preview = Preview.Builder().build().also {
                                                it.surfaceProvider = previewView.surfaceProvider
                                            }
                                            val cap = ImageCapture.Builder().build()
                                            imageCapture = cap
                                            runCatching {
                                                provider.unbindAll()
                                                provider.bindToLifecycle(
                                                    lifecycleOwner,
                                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                                    preview,
                                                    cap
                                                )
                                            }
                                        }, ContextCompat.getMainExecutor(ctx))
                                        previewView
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                // Guide quad frame
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val inset = 28f
                                    val p = Path().apply {
                                        moveTo(inset, inset)
                                        lineTo(size.width - inset, inset)
                                        lineTo(size.width - inset, size.height - inset)
                                        lineTo(inset, size.height - inset)
                                        close()
                                    }
                                    drawPath(p, CyanGlow.copy(alpha = 0.7f), style = Stroke(width = 4f))
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            GlassPrimaryButton(
                                text = "Capture Page",
                                icon = Icons.Default.DocumentScanner,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    val cap = imageCapture ?: return@GlassPrimaryButton
                                    val rawOut = File.createTempFile("cam_raw_", ".jpg", container.fileManager.tempDir)
                                    val opts = ImageCapture.OutputFileOptions.Builder(rawOut).build()
                                    cap.takePicture(
                                        opts,
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageSavedCallback {
                                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                ingestRawImageFile(rawOut)
                                            }
                                            override fun onError(exception: ImageCaptureException) {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("Capture failed: ${exception.message}")
                                                }
                                            }
                                        }
                                    )
                                }
                            )
                        }
                    }
                }

                val activePage = scannedPages.getOrNull(activePageIndex)
                if (activePage != null) {
                    item {
                        GlassCard(accentColor = VioletAccent) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Page ${activePageIndex + 1} Adjustments", style = MaterialTheme.typography.titleMedium)
                                OutlinedButton(onClick = {
                                    reprocessActive { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
                                }) {
                                    Icon(Icons.Default.RotateRight, null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Rotate")
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            activePreviewBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Scanned page preview",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                        .clip(RoundedCornerShape(12.dp))
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ScanEnhancementFilter.entries.forEach { f ->
                                    FilterChip(
                                        selected = activePage.filter == f,
                                        onClick = { reprocessActive { it.copy(filter = f) } },
                                        label = { Text(f.label) }
                                    )
                                }
                            }
                            Text("Crop Margin Inset: ${(cropInset * 100).toInt()}%")
                            Slider(
                                value = cropInset,
                                onValueChange = { inset ->
                                    cropInset = inset
                                    val c = ScanQuadCorners(
                                        topLeftX = inset, topLeftY = inset,
                                        topRightX = 1f - inset, topRightY = inset,
                                        bottomRightX = 1f - inset, bottomRightY = 1f - inset,
                                        bottomLeftX = inset, bottomLeftY = 1f - inset
                                    )
                                    reprocessActive { it.copy(corners = c) }
                                },
                                valueRange = 0f..0.22f
                            )
                            Text("Brightness: ${activePage.brightness.toInt()}  |  Contrast: ${"%.2f".format(activePage.contrast)}")
                            Slider(
                                value = activePage.brightness,
                                onValueChange = { b -> reprocessActive { it.copy(brightness = b) } },
                                valueRange = -50f..50f
                            )
                            Slider(
                                value = activePage.contrast,
                                onValueChange = { c -> reprocessActive { it.copy(contrast = c) } },
                                valueRange = 0.7f..1.8f
                            )
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassPrimaryButton(
                                text = "Save Scan PDF",
                                icon = Icons.Default.PictureAsPdf,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val out = container.fileManager.createVaultTempFile("Scanned_Document.pdf")
                                            container.scannerEngine.exportScannedPdf(scannedPages, out)
                                            val uri = container.fileManager.fileToUri(out)
                                            container.repository.registerOpenedDocument(uri, scannedPages.size, 0)
                                            snackbarHostState.showSnackbar("Saved ${out.name}")
                                            onNavigate(LtRoute.Reader(uri.toString()))
                                        }.onFailure {
                                            snackbarHostState.showSnackbar("Export failed: ${it.message}")
                                        }
                                    }
                                }
                            )
                            GlassPrimaryButton(
                                text = "Searchable OCR PDF",
                                accentColor = VioletAccent,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val ocrPages = scannedPages.map { item ->
                                                val res = container.ocrEngine.recognizeImageFile(
                                                    item.processedImageFile,
                                                    OcrLanguageMode.ENGLISH
                                                )
                                                item.processedImageFile to res.wordBoxes
                                            }
                                            val out = container.fileManager.createVaultTempFile("Searchable_Scan_OCR.pdf")
                                            container.scannerEngine.exportSearchablePdf(ocrPages, out)
                                            val uri = container.fileManager.fileToUri(out)
                                            container.repository.registerOpenedDocument(uri, scannedPages.size, 0)
                                            snackbarHostState.showSnackbar("Saved Searchable OCR PDF: ${out.name}")
                                            onNavigate(LtRoute.Reader(uri.toString()))
                                        }.onFailure {
                                            snackbarHostState.showSnackbar("Searchable PDF error: ${it.message}")
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
