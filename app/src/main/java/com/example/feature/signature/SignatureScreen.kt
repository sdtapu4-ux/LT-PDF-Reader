package com.example.feature.signature

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppContainer
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.EditorToolType
import com.example.pdfengine.NormalizedPoint
import com.example.pdfengine.PdfOverlayAnnotation
import com.example.pdfengine.SignatureStrokesPayload
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun SignatureScreen(
    initialUriString: String?,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val savedSignatures by container.repository.signatures.collectAsStateWithLifecycle(initialValue = emptyList())

    val strokes = remember { mutableStateListOf<List<NormalizedPoint>>() }
    val currentStroke = remember { mutableStateListOf<NormalizedPoint>() }
    var signatureName by remember { mutableStateOf("LT Tapu Signature") }
    var targetPdfFile by remember { mutableStateOf<File?>(null) }
    var targetPdfName by remember { mutableStateOf("") }
    var targetPageCount by remember { mutableIntStateOf(1) }
    var targetPageIndex by remember { mutableIntStateOf(0) }
    var posX by remember { mutableFloatStateOf(0.58f) }
    var posY by remember { mutableFloatStateOf(0.76f) }
    var sigWidth by remember { mutableFloatStateOf(0.28f) }
    var includeDateStamp by remember { mutableStateOf(true) }
    var alsoCryptographicSign by remember { mutableStateOf(true) }
    var signerReason by remember { mutableStateOf("Approved & Signed") }

    fun loadPdf(uri: Uri) {
        scope.launch {
            runCatching {
                val tmp = container.fileManager.copyUriToTempFile(uri, "sigpdf_", ".pdf")
                targetPdfFile = tmp
                targetPdfName = container.fileManager.resolveDisplayName(uri)
                targetPageCount = container.inspectorEngine.inspectMetadata(tmp).pageCount.coerceAtLeast(1)
                targetPageIndex = targetPageCount - 1
            }.onFailure {
                snackbarHostState.showSnackbar("Failed to open PDF: ${it.message}")
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::loadPdf)
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && targetPdfFile == null) {
            loadPdf(Uri.parse(initialUriString))
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "Signature & Digital Sign",
                    subtitle = "Reusable Ink Pad & PKCS#7 Certificate Signing",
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
                        Text("Draw Signature Pad", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .border(1.5.dp, CyanGlow, RoundedCornerShape(16.dp))
                                .pointerInput(Unit) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            currentStroke.clear()
                                            currentStroke.add(
                                                NormalizedPoint(
                                                    (offset.x / size.width).coerceIn(0f, 1f),
                                                    (offset.y / size.height).coerceIn(0f, 1f)
                                                )
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            currentStroke.add(
                                                NormalizedPoint(
                                                    (change.position.x / size.width).coerceIn(0f, 1f),
                                                    (change.position.y / size.height).coerceIn(0f, 1f)
                                                )
                                            )
                                        },
                                        onDragEnd = {
                                            if (currentStroke.size >= 2) {
                                                strokes.add(currentStroke.toList())
                                            }
                                            currentStroke.clear()
                                        }
                                    )
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val allStrokes = strokes + listOf(currentStroke.toList())
                                for (s in allStrokes) {
                                    if (s.size < 2) continue
                                    val path = Path().apply {
                                        moveTo(s.first().x * size.width, s.first().y * size.height)
                                        s.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                                    }
                                    drawPath(path, Color(0xFF0F172A), style = Stroke(width = 6f))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = signatureName,
                            onValueChange = { signatureName = it },
                            label = { Text("Signature Name / Signer") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { strokes.clear(); currentStroke.clear() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Clear, null)
                                Text(" Clear")
                            }
                            GlassPrimaryButton(
                                text = "Save Reusable",
                                icon = Icons.Default.Save,
                                enabled = strokes.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        val payload = Json.encodeToString(SignatureStrokesPayload(strokes.toList()))
                                        container.repository.saveSignature(signatureName.ifBlank { "Signature" }, payload)
                                        snackbarHostState.showSnackbar("Signature saved locally.")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (savedSignatures.isNotEmpty()) {
                    item {
                        Text("Saved Local Signatures (${savedSignatures.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    items(savedSignatures, key = { it.id }) { sig ->
                        GlassCard(accentColor = VioletAccent) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(sig.name, style = MaterialTheme.typography.titleSmall)
                                Row {
                                    OutlinedButton(onClick = {
                                        runCatching {
                                            val parsed = Json.decodeFromString<SignatureStrokesPayload>(sig.strokePathsJson)
                                            strokes.clear()
                                            strokes.addAll(parsed.strokes)
                                            signatureName = sig.name
                                        }
                                    }) { Text("Load") }
                                    IconButton(onClick = {
                                        scope.launch { container.repository.deleteSignature(sig) }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete signature")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    GlassCard(accentColor = EmeraldSuccess) {
                        Text("Apply Signature to PDF", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassPrimaryButton(
                            text = targetPdfName.ifBlank { "Select PDF to Sign" },
                            icon = Icons.Default.FileOpen,
                            onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (targetPdfFile != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Target Page: ${targetPageIndex + 1} / $targetPageCount")
                            if (targetPageCount > 1) {
                                Slider(
                                    value = targetPageIndex.toFloat(),
                                    onValueChange = { targetPageIndex = it.toInt() },
                                    valueRange = 0f..(targetPageCount - 1).toFloat()
                                )
                            }
                            Text("Horizontal Pos: ${(posX * 100).toInt()}%  |  Vertical Pos: ${(posY * 100).toInt()}%  |  Width: ${(sigWidth * 100).toInt()}%")
                            Slider(value = posX, onValueChange = { posX = it }, valueRange = 0.05f..0.75f)
                            Slider(value = posY, onValueChange = { posY = it }, valueRange = 0.05f..0.88f)
                            Slider(value = sigWidth, onValueChange = { sigWidth = it }, valueRange = 0.14f..0.50f)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = includeDateStamp, onCheckedChange = { includeDateStamp = it })
                                Text("Add Date Stamp")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = alsoCryptographicSign, onCheckedChange = { alsoCryptographicSign = it })
                                Text("Embed PKCS#7 Cryptographic Signature")
                            }
                            OutlinedTextField(
                                value = signerReason,
                                onValueChange = { signerReason = it },
                                label = { Text("Signing Reason") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            GlassPrimaryButton(
                                text = "Sign & Export PDF",
                                icon = Icons.Default.VerifiedUser,
                                enabled = strokes.isNotEmpty(),
                                onClick = {
                                    val src = targetPdfFile ?: return@GlassPrimaryButton
                                    scope.launch {
                                        runCatching {
                                            val visualOut = File.createTempFile("sig_vis_", ".pdf", container.fileManager.tempDir)
                                            val anns = mutableListOf<PdfOverlayAnnotation>()
                                            strokes.forEach { stroke ->
                                                val mapped = stroke.map { pt ->
                                                    NormalizedPoint(
                                                        (posX + pt.x * sigWidth).coerceIn(0f, 1f),
                                                        (posY + pt.y * 0.10f).coerceIn(0f, 1f)
                                                    )
                                                }
                                                anns.add(
                                                    PdfOverlayAnnotation(
                                                        localId = UUID.randomUUID().toString(),
                                                        pageIndex = targetPageIndex,
                                                        toolType = EditorToolType.SIGNATURE.name,
                                                        points = mapped,
                                                        colorArgb = 0xFF0F172AL
                                                    )
                                                )
                                            }
                                            if (includeDateStamp) {
                                                val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                                anns.add(
                                                    PdfOverlayAnnotation(
                                                        localId = UUID.randomUUID().toString(),
                                                        pageIndex = targetPageIndex,
                                                        toolType = EditorToolType.TEXT.name,
                                                        leftNorm = posX,
                                                        topNorm = (posY + 0.105f).coerceAtMost(0.95f),
                                                        rightNorm = (posX + sigWidth).coerceAtMost(0.98f),
                                                        bottomNorm = (posY + 0.145f).coerceAtMost(0.98f),
                                                        text = "Signed: $dateStr",
                                                        fontSizeSp = 10f,
                                                        colorArgb = 0xFF1E293BL
                                                    )
                                                )
                                            }
                                            container.annotationExporter.exportAnnotatedCopy(src, visualOut, anns)
                                            val finalOut = container.fileManager.createVaultTempFile("Signed_${targetPdfName}")
                                            if (alsoCryptographicSign) {
                                                container.securityEngine.signPdfWithSelfSignedCertificate(
                                                    inputFile = visualOut,
                                                    outputFile = finalOut,
                                                    signerName = signatureName,
                                                    reason = signerReason,
                                                    location = "Offline Device"
                                                )
                                            } else {
                                                visualOut.copyTo(finalOut, overwrite = true)
                                            }
                                            val uri = container.fileManager.fileToUri(finalOut)
                                            container.repository.registerOpenedDocument(uri, targetPageCount, 0)
                                            snackbarHostState.showSnackbar("Signed PDF saved: ${finalOut.name}")
                                            onNavigate(LtRoute.Reader(uri.toString()))
                                        }.onFailure {
                                            snackbarHostState.showSnackbar("Signing failed: ${it.message}")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}
