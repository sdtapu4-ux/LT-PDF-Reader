package com.example.feature.ocr

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.datastore.ReaderThemeMode
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.ocr.OcrLanguageMode
import com.example.pdfengine.AndroidPdfRendererBackend
import com.example.scanner.OcrWordBox
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

@Composable
fun OcrToolsScreen(
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var languageMode by remember { mutableStateOf(OcrLanguageMode.ENGLISH) }
    var banglaInstalled by remember { mutableStateOf(container.ocrEngine.isTessDataInstalled("ben")) }
    var englishTessInstalled by remember { mutableStateOf(container.ocrEngine.isTessDataInstalled("eng")) }
    var recognizedText by remember { mutableStateOf("") }
    var lastEngineUsed by remember { mutableStateOf("") }
    var sourceImages by remember { mutableStateOf<List<Pair<File, List<OcrWordBox>>>>(emptyList()) }
    var isProcessing by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessing = true
                runCatching {
                    val img = container.fileManager.copyUriToTempFile(uri, "ocr_img_", ".jpg")
                    val res = container.ocrEngine.recognizeImageFile(img, languageMode)
                    recognizedText = res.fullText
                    lastEngineUsed = "${res.engineUsed} (${res.languageLabel})"
                    sourceImages = listOf(img to res.wordBoxes)
                }.onFailure {
                    snackbarHostState.showSnackbar(it.message ?: "OCR failed")
                }
                isProcessing = false
            }
        }
    }

    val pdfOcrPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isProcessing = true
                runCatching {
                    val pdf = container.fileManager.copyUriToTempFile(uri, "ocr_pdf_", ".pdf")
                    val collectedText = StringBuilder()
                    val pageEntries = mutableListOf<Pair<File, List<OcrWordBox>>>()
                    AndroidPdfRendererBackend(pdf, container.pageCache).use { backend ->
                        val maxPages = backend.pageCount.coerceAtMost(15)
                        for (i in 0 until maxPages) {
                            val bmp = backend.renderPage("ocr_${pdf.name}", i, 1240, ReaderThemeMode.DAY)
                            val imgFile = File.createTempFile("ocr_pg_${i}_", ".jpg", container.fileManager.tempDir)
                            FileOutputStream(imgFile).use { fos ->
                                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, fos)
                            }
                            val res = container.ocrEngine.recognizeBitmap(bmp, languageMode)
                            collectedText.append("--- Page ${i + 1} ---\n").append(res.fullText).append("\n\n")
                            pageEntries.add(imgFile to res.wordBoxes)
                            lastEngineUsed = "${res.engineUsed} (${res.languageLabel})"
                        }
                    }
                    recognizedText = collectedText.toString().trim()
                    sourceImages = pageEntries
                }.onFailure {
                    snackbarHostState.showSnackbar(it.message ?: "PDF OCR failed")
                }
                isProcessing = false
            }
        }
    }

    val trainedDataPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = container.ocrEngine.importTrainedDataFromUri(uri, "ben")
                banglaInstalled = container.ocrEngine.isTessDataInstalled("ben")
                snackbarHostState.showSnackbar(if (ok) "Bangla traineddata imported!" else "Invalid traineddata file.")
            }
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "OCR Tools (English & বাংলা)",
                    subtitle = "Extract Text & Build Searchable PDFs",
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
                        Text("OCR Language Engine", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OcrLanguageMode.entries.forEach { m ->
                                FilterChip(
                                    selected = languageMode == m,
                                    onClick = { languageMode = m },
                                    label = { Text(m.label) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        if (languageMode != OcrLanguageMode.ENGLISH && !banglaInstalled) {
                            Text(
                                "Bangla OCR uses Tesseract4Android offline. Its ~12 MB 'ben.traineddata' model is not pre-bundled to keep APK size lean, so download or import it once. Core reading and English OCR work 100% offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassPrimaryButton(
                                    text = "Download Bangla Pack",
                                    icon = Icons.Default.Download,
                                    onClick = {
                                        scope.launch {
                                            isProcessing = true
                                            val r1 = container.ocrEngine.downloadTessDataPack("ben")
                                            if (languageMode == OcrLanguageMode.BANGLA_AND_ENGLISH && !englishTessInstalled) {
                                                container.ocrEngine.downloadTessDataPack("eng")
                                            }
                                            banglaInstalled = container.ocrEngine.isTessDataInstalled("ben")
                                            englishTessInstalled = container.ocrEngine.isTessDataInstalled("eng")
                                            isProcessing = false
                                            snackbarHostState.showSnackbar(
                                                if (r1.isSuccess) "Bangla OCR pack ready offline!"
                                                else "Download failed: ${r1.exceptionOrNull()?.message}"
                                            )
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { trainedDataPicker.launch(arrayOf("*/*")) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Import .traineddata")
                                }
                            }
                        } else {
                            GlassBadge(
                                text = if (languageMode == OcrLanguageMode.ENGLISH) "ML Kit Offline Ready" else "Tesseract Offline Ready",
                                color = EmeraldSuccess
                            )
                        }
                    }
                }

                if (isProcessing) {
                    item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanGlow) }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassPrimaryButton(
                            text = "OCR Image",
                            icon = Icons.Default.AddPhotoAlternate,
                            enabled = !isProcessing,
                            onClick = {
                                imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f)
                        )
                        GlassPrimaryButton(
                            text = "OCR Scanned PDF",
                            icon = Icons.Default.FileOpen,
                            accentColor = VioletAccent,
                            enabled = !isProcessing,
                            onClick = { pdfOcrPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (recognizedText.isNotBlank()) {
                    item {
                        GlassCard(accentColor = EmeraldSuccess) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Recognized Text", style = MaterialTheme.typography.titleMedium)
                                GlassBadge(text = lastEngineUsed, color = CyanGlow)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(recognizedText, style = MaterialTheme.typography.bodyMedium)
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(recognizedText))
                                        scope.launch { snackbarHostState.showSnackbar("Copied OCR text.") }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.ContentCopy, null)
                                    Text(" Copy")
                                }
                                GlassPrimaryButton(
                                    text = "Searchable PDF",
                                    icon = Icons.Default.PictureAsPdf,
                                    enabled = sourceImages.isNotEmpty(),
                                    onClick = {
                                        scope.launch {
                                            val out = container.fileManager.createVaultTempFile("OCR_Searchable.pdf")
                                            container.scannerEngine.exportSearchablePdf(sourceImages, out)
                                            val uri = container.fileManager.fileToUri(out)
                                            container.repository.registerOpenedDocument(uri, sourceImages.size, 0)
                                            snackbarHostState.showSnackbar("Saved ${out.name}")
                                            onNavigate(LtRoute.Reader(uri.toString()))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
