package com.example.feature.creator

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppContainer
import com.example.datastore.ReaderThemeMode
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.AndroidPdfRendererBackend
import com.example.pdfengine.CreatePdfConfig
import com.example.pdfengine.PageOrientation
import com.example.pdfengine.PdfPageSize
import com.example.pdfengine.SignatureStrokesPayload
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

private enum class CreationSource(val label: String) {
    TEXT("Text / Bangla"),
    BLANK("Blank PDF"),
    IMAGES("Images"),
    HTML("HTML to PDF")
}

@Composable
fun CreatePdfScreen(
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val signatures by container.repository.signatures.collectAsStateWithLifecycle(initialValue = emptyList())

    var sourceMode by remember { mutableStateOf(CreationSource.TEXT) }
    var filename by remember { mutableStateOf("LT_Studio_Document.pdf") }
    var heading by remember { mutableStateOf("LT PDF Studio Document") }
    var bodyText by remember {
        mutableStateOf("Write English or বাংলা ইউনিকোড text here.\n\nEverything is rendered offline with crisp margins, headers, footers, and page numbers.")
    }
    var htmlInput by remember {
        mutableStateOf("<h1>Project Summary</h1><p>Generated offline in LT PDF Reader.</p><ul><li>Item 1</li><li>Item 2</li></ul>")
    }
    var headerText by remember { mutableStateOf("LT PDF Reader") }
    var footerText by remember { mutableStateOf("Confidential Offline Draft") }
    var watermarkText by remember { mutableStateOf("") }
    var pageSize by remember { mutableStateOf(PdfPageSize.A4) }
    var orientation by remember { mutableStateOf(PageOrientation.PORTRAIT) }
    var customW by remember { mutableStateOf("600") }
    var customH by remember { mutableStateOf("900") }
    var marginPt by remember { mutableFloatStateOf(42f) }
    var spacingPt by remember { mutableFloatStateOf(12f) }
    var blankCount by remember { mutableIntStateOf(2) }
    var includePageNumbers by remember { mutableStateOf(true) }
    var includeDateStamp by remember { mutableStateOf(true) }
    var includeShape by remember { mutableStateOf(true) }
    var whiteBackground by remember { mutableStateOf(true) }
    var attachSignature by remember { mutableStateOf(false) }
    var selectedImageFiles by remember { mutableStateOf<List<File>>(emptyList()) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var generatedFile by remember { mutableStateOf<File?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val files = uris.mapIndexedNotNull { idx, uri ->
                    runCatching { container.fileManager.copyUriToTempFile(uri, "create_img_${idx}_", ".jpg") }.getOrNull()
                }
                selectedImageFiles = files
                snackbarHostState.showSnackbar("${files.size} image(s) added.")
            }
        }
    }

    val exportSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri: Uri? ->
        val src = generatedFile ?: return@rememberLauncherForActivityResult
        if (destUri != null) {
            scope.launch {
                container.fileManager.copyFileToSafUri(src, destUri)
                container.repository.registerOpenedDocument(destUri, 1, 0)
                snackbarHostState.showSnackbar("Exported to selected destination.")
            }
        }
    }

    suspend fun buildCurrentPdf(): File {
        val sigPayload = if (attachSignature) {
            signatures.firstOrNull()?.let { sig ->
                runCatching { Json.decodeFromString<SignatureStrokesPayload>(sig.strokePathsJson) }.getOrNull()
            }
        } else null

        val outTmp = File.createTempFile("studio_", ".pdf", container.fileManager.tempDir)
        return if (sourceMode == CreationSource.HTML) {
            container.converterEngine.htmlToPdf(htmlInput, heading, outTmp)
        } else {
            val cfg = CreatePdfConfig(
                pageSize = pageSize,
                customWidthPt = customW.toIntOrNull() ?: 595,
                customHeightPt = customH.toIntOrNull() ?: 842,
                orientation = orientation,
                marginPt = marginPt.toInt(),
                paragraphSpacingPt = spacingPt,
                backgroundColorArgb = if (whiteBackground) AndroidColor.WHITE else AndroidColor.rgb(244, 236, 216),
                headingText = if (sourceMode == CreationSource.BLANK) "" else heading,
                bodyText = if (sourceMode == CreationSource.BLANK || sourceMode == CreationSource.IMAGES) "" else bodyText,
                headerText = headerText,
                footerText = footerText,
                watermarkText = watermarkText,
                includePageNumbers = includePageNumbers,
                includeDateStamp = includeDateStamp,
                includeDecorativeShape = includeShape,
                blankPageCount = blankCount,
                imageFiles = if (sourceMode == CreationSource.IMAGES || selectedImageFiles.isNotEmpty()) selectedImageFiles else emptyList(),
                signaturePayload = sigPayload
            )
            container.creationEngine.createPdf(cfg, outTmp)
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "Create PDF Studio",
                    subtitle = "UTF-8, Bangla, Images, HTML & Custom Layouts",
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
                        CreationSource.entries.forEach { mode ->
                            FilterChip(
                                selected = sourceMode == mode,
                                onClick = { sourceMode = mode },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                }

                item {
                    GlassCard(accentColor = CyanGlow) {
                        OutlinedTextField(
                            value = filename,
                            onValueChange = { filename = it },
                            label = { Text("Output Filename") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        when (sourceMode) {
                            CreationSource.TEXT -> {
                                OutlinedTextField(
                                    value = heading,
                                    onValueChange = { heading = it },
                                    label = { Text("Document Heading") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = bodyText,
                                    onValueChange = { bodyText = it },
                                    label = { Text("Body Paragraphs (UTF-8 / বাংলা supported)") },
                                    minLines = 5,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("create_pdf_body_input")
                                )
                            }
                            CreationSource.HTML -> {
                                OutlinedTextField(
                                    value = heading,
                                    onValueChange = { heading = it },
                                    label = { Text("Document Title") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = htmlInput,
                                    onValueChange = { htmlInput = it },
                                    label = { Text("HTML Markup") },
                                    minLines = 5,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            CreationSource.BLANK -> {
                                Text("Blank Pages: $blankCount")
                                Slider(
                                    value = blankCount.toFloat(),
                                    onValueChange = { blankCount = it.toInt().coerceIn(1, 30) },
                                    valueRange = 1f..30f
                                )
                            }
                            CreationSource.IMAGES -> {
                                GlassPrimaryButton(
                                    text = "Pick Images (${selectedImageFiles.size} selected)",
                                    icon = Icons.Default.AddPhotoAlternate,
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }

                item {
                    GlassCard(accentColor = ElectricBlue) {
                        Text("Page Settings", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PdfPageSize.entries.forEach { sz ->
                                FilterChip(
                                    selected = pageSize == sz,
                                    onClick = { pageSize = sz },
                                    label = { Text(sz.name) }
                                )
                            }
                        }
                        if (pageSize == PdfPageSize.CUSTOM) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = customW,
                                    onValueChange = { customW = it },
                                    label = { Text("Width (pt)") },
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = customH,
                                    onValueChange = { customH = it },
                                    label = { Text("Height (pt)") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PageOrientation.entries.forEach { ori ->
                                FilterChip(
                                    selected = orientation == ori,
                                    onClick = { orientation = ori },
                                    label = { Text(ori.label) }
                                )
                            }
                            FilterChip(
                                selected = whiteBackground,
                                onClick = { whiteBackground = !whiteBackground },
                                label = { Text(if (whiteBackground) "Paper: White" else "Paper: Warm") }
                            )
                        }
                        Text("Margins: ${marginPt.toInt()} pt  |  Paragraph Spacing: ${spacingPt.toInt()} pt")
                        Slider(value = marginPt, onValueChange = { marginPt = it }, valueRange = 16f..96f)
                        Slider(value = spacingPt, onValueChange = { spacingPt = it }, valueRange = 4f..32f)
                    }
                }

                item {
                    GlassCard(accentColor = VioletAccent) {
                        Text("Header, Footer, Watermark & Elements", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = headerText,
                            onValueChange = { headerText = it },
                            label = { Text("Header") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = footerText,
                            onValueChange = { footerText = it },
                            label = { Text("Footer") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = watermarkText,
                            onValueChange = { watermarkText = it },
                            label = { Text("Diagonal Watermark (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = includePageNumbers, onCheckedChange = { includePageNumbers = it })
                            Text("Page Numbers")
                            Spacer(modifier = Modifier.width(12.dp))
                            Checkbox(checked = includeDateStamp, onCheckedChange = { includeDateStamp = it })
                            Text("Date Stamp")
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = includeShape, onCheckedChange = { includeShape = it })
                            Text("Accent Bar Shape")
                            if (signatures.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Checkbox(checked = attachSignature, onCheckedChange = { attachSignature = it })
                                Text("Include Saved Signature")
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val tmp = buildCurrentPdf()
                                        generatedFile = tmp
                                        AndroidPdfRendererBackend(tmp, container.pageCache).use { renderer ->
                                            previewBitmap = renderer.renderPage("preview_create", 0, 900, ReaderThemeMode.DAY)
                                        }
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Preview failed: ${it.message}")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Preview, null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Preview")
                        }
                        GlassPrimaryButton(
                            text = "Generate PDF",
                            icon = Icons.Default.Save,
                            testTag = "create_pdf_generate_button",
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        val tmp = buildCurrentPdf()
                                        val vaultFile = container.fileManager.saveFileToVault(tmp, filename)
                                        generatedFile = vaultFile
                                        val uri = container.fileManager.fileToUri(vaultFile)
                                        val pages = container.inspectorEngine.inspectMetadata(vaultFile).pageCount
                                        container.repository.registerOpenedDocument(uri, pages, 0)
                                        container.repository.recordHistory(
                                            "CREATE_PDF",
                                            sourceMode.label,
                                            uri,
                                            vaultFile.name,
                                            "SUCCESS",
                                            "$pages page(s) created"
                                        )
                                        snackbarHostState.showSnackbar("Saved to Vault: ${vaultFile.name}")
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Create failed: ${it.message}")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                previewBitmap?.let { bmp ->
                    item {
                        GlassCard(accentColor = CyanGlow) {
                            Text("Live Page 1 Preview", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(8.dp))
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Generated PDF Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }

                generatedFile?.let { file ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { exportSafLauncher.launch(container.fileManager.sanitizeFilename(filename)) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Export via SAF")
                            }
                            GlassPrimaryButton(
                                text = "Open in Reader",
                                icon = Icons.Default.Description,
                                onClick = {
                                    onNavigate(LtRoute.Reader(container.fileManager.fileToUri(file).toString()))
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
