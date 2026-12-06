package com.example.feature.converter

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.ExportImageFormat
import com.example.pdfengine.PageOrientation
import com.example.pdfengine.PdfPageSize
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.io.File

private enum class ConverterMode(val label: String) {
    IMAGES_TO_PDF("Images -> PDF"),
    PDF_TO_IMAGES("PDF -> Images"),
    DOC_TO_PDF("TXT / DOCX / XLSX / PPTX / HTML -> PDF"),
    PDF_EXTRACT("PDF -> TXT / Images / Tables")
}

@Composable
fun ConverterScreen(
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var mode by remember { mutableStateOf(ConverterMode.IMAGES_TO_PDF) }
    var imageFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var selectedPdfFile by remember { mutableStateOf<File?>(null) }
    var selectedPdfName by remember { mutableStateOf("") }
    var selectedPageSize by remember { mutableStateOf(PdfPageSize.A4) }
    var imageFormat by remember { mutableStateOf(ExportImageFormat.PNG) }
    var quality by remember { mutableFloatStateOf(88f) }
    var pageRangeInput by remember { mutableStateOf("") }
    var outputTextResult by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(25)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                imageFiles = uris.mapIndexedNotNull { idx, uri ->
                    runCatching { container.fileManager.copyUriToTempFile(uri, "cimg_${idx}_", ".jpg") }.getOrNull()
                }
            }
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    container.fileManager.takePersistableReadPermission(uri)
                    val tmp = container.fileManager.copyUriToTempFile(uri, "cpdf_", ".pdf")
                    selectedPdfFile = tmp
                    selectedPdfName = container.fileManager.resolveDisplayName(uri)
                }.onFailure {
                    snackbarHostState.showSnackbar("Failed to open PDF: ${it.message}")
                }
            }
        }
    }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                isBusy = true
                runCatching {
                    val name = container.fileManager.resolveDisplayName(uri)
                    val ext = name.substringAfterLast('.', "txt")
                    val tmp = container.fileManager.copyUriToTempFile(uri, "cdoc_", ".$ext")
                    val out = container.fileManager.createVaultTempFile("${name.substringBeforeLast('.')}.pdf")
                    container.converterEngine.officeXmlToPdf(tmp, ext, out)
                    val outUri = container.fileManager.fileToUri(out)
                    val pages = container.inspectorEngine.inspectMetadata(out).pageCount
                    container.repository.registerOpenedDocument(outUri, pages, 0)
                    container.repository.recordHistory("CONVERT_TO_PDF", name, outUri, out.name)
                    snackbarHostState.showSnackbar("Converted to ${out.name} ($pages pages)")
                    onNavigate(LtRoute.Reader(outUri.toString()))
                }.onFailure {
                    outputTextResult = it.message ?: "Conversion failed."
                    snackbarHostState.showSnackbar(outputTextResult)
                }
                isBusy = false
            }
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "PDF Converter Suite",
                    subtitle = "Images, Office Open XML, HTML, TXT & Extraction",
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ConverterMode.entries.forEach { m ->
                            FilterChip(
                                selected = mode == m,
                                onClick = { mode = m },
                                label = { Text(m.label) }
                            )
                        }
                    }
                }

                if (isBusy) {
                    item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanGlow) }
                }

                when (mode) {
                    ConverterMode.IMAGES_TO_PDF -> {
                        item {
                            GlassCard(accentColor = EmeraldSuccess) {
                                Text("JPG, JPEG, PNG & WebP -> PDF", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                GlassPrimaryButton(
                                    text = "Select Images (${imageFiles.size})",
                                    icon = Icons.Default.AddPhotoAlternate,
                                    onClick = {
                                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(PdfPageSize.A4, PdfPageSize.LETTER, PdfPageSize.LEGAL).forEach { sz ->
                                        FilterChip(
                                            selected = selectedPageSize == sz,
                                            onClick = { selectedPageSize = sz },
                                            label = { Text(sz.name) }
                                        )
                                    }
                                }
                                Text("Image Quality: ${quality.toInt()}%")
                                Slider(value = quality, onValueChange = { quality = it }, valueRange = 40f..100f)
                                GlassPrimaryButton(
                                    text = "Convert to PDF",
                                    icon = Icons.Default.Transform,
                                    enabled = imageFiles.isNotEmpty() && !isBusy,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            runCatching {
                                                val out = container.fileManager.createVaultTempFile("Images_Converted.pdf")
                                                container.converterEngine.imagesToPdf(
                                                    imageFiles = imageFiles,
                                                    outputFile = out,
                                                    pageSize = selectedPageSize,
                                                    orientation = PageOrientation.PORTRAIT,
                                                    quality = quality.toInt()
                                                )
                                                val uri = container.fileManager.fileToUri(out)
                                                container.repository.registerOpenedDocument(uri, imageFiles.size, 0)
                                                snackbarHostState.showSnackbar("Created ${out.name}")
                                                onNavigate(LtRoute.Reader(uri.toString()))
                                            }.onFailure {
                                                snackbarHostState.showSnackbar("Failed: ${it.message}")
                                            }
                                            isBusy = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                    ConverterMode.PDF_TO_IMAGES -> {
                        item {
                            GlassCard(accentColor = CyanGlow) {
                                GlassPrimaryButton(
                                    text = selectedPdfName.ifBlank { "Select PDF" },
                                    icon = Icons.Default.FileOpen,
                                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ExportImageFormat.entries.forEach { fmt ->
                                        FilterChip(
                                            selected = imageFormat == fmt,
                                            onClick = { imageFormat = fmt },
                                            label = { Text(fmt.name) }
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = pageRangeInput,
                                    onValueChange = { pageRangeInput = it },
                                    label = { Text("Pages (blank = all, or e.g. 1-3,5)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Export Quality: ${quality.toInt()}%")
                                Slider(value = quality, onValueChange = { quality = it }, valueRange = 40f..100f)
                                GlassPrimaryButton(
                                    text = "Export PDF Pages as ${imageFormat.name}",
                                    icon = Icons.Default.Transform,
                                    enabled = selectedPdfFile != null && !isBusy,
                                    onClick = {
                                        val pdf = selectedPdfFile ?: return@GlassPrimaryButton
                                        scope.launch {
                                            isBusy = true
                                            runCatching {
                                                val total = container.inspectorEngine.inspectMetadata(pdf).pageCount
                                                val pages = if (pageRangeInput.isBlank()) null
                                                else container.organizerEngine.parsePageRangeExpression(pageRangeInput, total)
                                                val outDir = File(container.fileManager.vaultDir, "exported_images")
                                                val imgs = container.converterEngine.pdfToImages(
                                                    pdfFile = pdf,
                                                    outputDir = outDir,
                                                    baseName = selectedPdfName.substringBeforeLast('.'),
                                                    format = imageFormat,
                                                    quality = quality.toInt(),
                                                    selectedZeroBasedPages = pages
                                                )
                                                outputTextResult = "Exported ${imgs.size} ${imageFormat.name} file(s) into Vault:\n" +
                                                    imgs.joinToString("\n") { it.name }
                                                snackbarHostState.showSnackbar("Exported ${imgs.size} image(s).")
                                            }.onFailure {
                                                snackbarHostState.showSnackbar("Failed: ${it.message}")
                                            }
                                            isBusy = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                    ConverterMode.DOC_TO_PDF -> {
                        item {
                            GlassCard(accentColor = VioletAccent) {
                                Text("Convert TXT (UTF-8 / Bangla), DOCX, XLSX, PPTX, HTML to PDF", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Uses genuine offline OpenXML (DOCX/XLSX/PPTX) & UTF-8 text extraction. Legacy binary .doc/.xls/.ppt files are rejected cleanly with guidance.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                GlassPrimaryButton(
                                    text = "Choose Document File",
                                    icon = Icons.Default.FileOpen,
                                    onClick = {
                                        docPicker.launch(
                                            arrayOf(
                                                "text/plain",
                                                "text/html",
                                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                                "*/*"
                                            )
                                        )
                                    }
                                )
                            }
                        }
                    }
                    ConverterMode.PDF_EXTRACT -> {
                        item {
                            GlassCard(accentColor = CyanGlow) {
                                GlassPrimaryButton(
                                    text = selectedPdfName.ifBlank { "Select PDF to Extract From" },
                                    icon = Icons.Default.FileOpen,
                                    onClick = { pdfPicker.launch(arrayOf("application/pdf")) }
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassPrimaryButton(
                                        text = "PDF -> TXT",
                                        enabled = selectedPdfFile != null && !isBusy,
                                        onClick = {
                                            val pdf = selectedPdfFile ?: return@GlassPrimaryButton
                                            scope.launch {
                                                isBusy = true
                                                runCatching {
                                                    val outTxt = container.fileManager.createVaultTempFile(
                                                        selectedPdfName.substringBeforeLast('.') + ".txt"
                                                    )
                                                    container.converterEngine.pdfToTextFile(pdf, outTxt)
                                                    outputTextResult = outTxt.readText().take(4000)
                                                    snackbarHostState.showSnackbar("Saved ${outTxt.name}")
                                                }.onFailure {
                                                    snackbarHostState.showSnackbar("Extract failed: ${it.message}")
                                                }
                                                isBusy = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    GlassPrimaryButton(
                                        text = "Extract Images",
                                        enabled = selectedPdfFile != null && !isBusy,
                                        onClick = {
                                            val pdf = selectedPdfFile ?: return@GlassPrimaryButton
                                            scope.launch {
                                                isBusy = true
                                                runCatching {
                                                    val dir = File(container.fileManager.vaultDir, "extracted_media")
                                                    val imgs = container.inspectorEngine.extractImages(pdf, dir)
                                                    outputTextResult = if (imgs.isEmpty()) "No embedded raster images found."
                                                    else "Extracted ${imgs.size} embedded image(s):\n" + imgs.joinToString("\n") { it.name }
                                                }
                                                isBusy = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                GlassPrimaryButton(
                                    text = "Extract Tables (CSV)",
                                    enabled = selectedPdfFile != null && !isBusy,
                                    onClick = {
                                        val pdf = selectedPdfFile ?: return@GlassPrimaryButton
                                        scope.launch {
                                            isBusy = true
                                            runCatching {
                                                val tables = container.inspectorEngine.extractTablesCsv(pdf)
                                                outputTextResult = if (tables.isEmpty()) "No multi-column tabular layout detected."
                                                else tables.joinToString("\n\n")
                                            }
                                            isBusy = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                if (outputTextResult.isNotBlank()) {
                    item {
                        GlassCard(accentColor = EmeraldSuccess) {
                            Text("Output", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(outputTextResult, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
