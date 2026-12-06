package com.example.feature.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppContainer
import com.example.database.AnnotationEntity
import com.example.datastore.ReaderThemeMode
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.AndroidPdfRendererBackend
import com.example.pdfengine.EditorToolType
import com.example.pdfengine.NormalizedPoint
import com.example.pdfengine.PdfOverlayAnnotation
import com.example.pdfengine.SignatureStrokesPayload
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.RoseDanger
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
fun PdfEditorScreen(
    initialUriString: String?,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val signatures by container.repository.signatures.collectAsStateWithLifecycle(initialValue = emptyList())

    var docUriString by remember { mutableStateOf(initialUriString) }
    var workingFile by remember { mutableStateOf<File?>(null) }
    var docName by remember { mutableStateOf("PDF Editor") }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var backend by remember { mutableStateOf<AndroidPdfRendererBackend?>(null) }

    var activeTool by remember { mutableStateOf(EditorToolType.FREEHAND) }
    var activeColorArgb by remember { mutableLongStateOf(0xFF00E5FF) }
    var annotations by remember { mutableStateOf<List<PdfOverlayAnnotation>>(emptyList()) }
    var undoStack by remember { mutableStateOf<List<List<PdfOverlayAnnotation>>>(emptyList()) }
    var redoStack by remember { mutableStateOf<List<List<PdfOverlayAnnotation>>>(emptyList()) }
    var selectedAnnotationId by remember { mutableStateOf<String?>(null) }
    val liveStroke = remember { mutableStateListOf<NormalizedPoint>() }
    var dragStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var dragCurrent by remember { mutableStateOf<NormalizedPoint?>(null) }

    var showTextPrompt by remember { mutableStateOf<NormalizedPoint?>(null) }
    var textOverlayInput by remember { mutableStateOf("") }
    var headerText by remember { mutableStateOf("") }
    var footerText by remember { mutableStateOf("") }
    var watermarkText by remember { mutableStateOf("") }
    var addPageNumbers by remember { mutableStateOf(false) }

    fun pushChange(updated: List<PdfOverlayAnnotation>) {
        undoStack = (undoStack + listOf(annotations)).takeLast(25)
        redoStack = emptyList()
        annotations = updated
        // Autosave latest annotations to Room
        val uri = docUriString ?: return
        scope.launch {
            val latest = updated.lastOrNull() ?: return@launch
            container.repository.saveAnnotation(
                AnnotationEntity(
                    documentUri = uri,
                    pageIndex = latest.pageIndex,
                    type = latest.toolType,
                    payloadJson = Json.encodeToString(latest),
                    colorArgb = latest.colorArgb
                )
            )
        }
    }

    fun loadPdf(uri: Uri) {
        docUriString = uri.toString()
        scope.launch {
            runCatching {
                container.fileManager.takePersistableReadPermission(uri)
                val tmp = container.fileManager.copyUriToTempFile(uri, "edit_", ".pdf")
                backend?.close()
                val b = AndroidPdfRendererBackend(tmp, container.pageCache)
                backend = b
                workingFile = tmp
                docName = container.fileManager.resolveDisplayName(uri)
                pageCount = b.pageCount
                currentPage = 0
                val savedAnns = container.repository.getAnnotations(uri.toString()).mapNotNull {
                    runCatching { Json.decodeFromString<PdfOverlayAnnotation>(it.payloadJson) }.getOrNull()
                }
                annotations = savedAnns
                pageBitmap = if (b.pageCount > 0) b.renderPage("edit_${tmp.name}", 0, 1080, ReaderThemeMode.DAY) else null
            }.onFailure {
                snackbarHostState.showSnackbar("Failed to open PDF: ${it.message}")
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::loadPdf)
    }

    val imageOverlayPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imgFile = container.fileManager.copyUriToTempFile(uri, "overlay_img_", ".jpg")
                val newAnn = PdfOverlayAnnotation(
                    localId = UUID.randomUUID().toString(),
                    pageIndex = currentPage,
                    toolType = EditorToolType.IMAGE.name,
                    leftNorm = 0.25f,
                    topNorm = 0.25f,
                    rightNorm = 0.65f,
                    bottomNorm = 0.50f,
                    imagePath = imgFile.absolutePath
                )
                pushChange(annotations + newAnn)
                selectedAnnotationId = newAnn.localId
            }
        }
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && workingFile == null) {
            loadPdf(Uri.parse(initialUriString))
        }
    }

    LaunchedEffect(currentPage, workingFile) {
        val b = backend ?: return@LaunchedEffect
        val file = workingFile ?: return@LaunchedEffect
        if (currentPage in 0 until b.pageCount) {
            pageBitmap = b.renderPage("edit_${file.name}", currentPage, 1080, ReaderThemeMode.DAY)
        }
    }

    DisposableEffect(Unit) {
        onDispose { backend?.close() }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = docName,
                    subtitle = if (pageCount > 0) "Editor • Page ${currentPage + 1}/$pageCount (Overlays)" else "PDF Editor",
                    onBack = onBack,
                    actions = {
                        IconButton(
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    redoStack = redoStack + listOf(annotations)
                                    annotations = undoStack.last()
                                    undoStack = undoStack.dropLast(1)
                                }
                            },
                            enabled = undoStack.isNotEmpty()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                        }
                        IconButton(
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    undoStack = undoStack + listOf(annotations)
                                    annotations = redoStack.last()
                                    redoStack = redoStack.dropLast(1)
                                }
                            },
                            enabled = redoStack.isNotEmpty()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                        }
                        IconButton(onClick = { openLauncher.launch(arrayOf("application/pdf")) }) {
                            Icon(Icons.Default.FileOpen, contentDescription = "Open PDF")
                        }
                    }
                )
            }
        ) { innerPadding ->
            if (workingFile == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlassCard(accentColor = VioletAccent, elevated = true) {
                        Text("Professional PDF Editor", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Add text overlays, highlights, underlines, strikethroughs, freehand ink, shapes, arrows, sticky notes, stamps, signatures, and watermarks. Exports as a new copy preserving your original PDF.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        GlassPrimaryButton(
                            text = "Open PDF to Edit",
                            icon = Icons.Default.FileOpen,
                            onClick = { openLauncher.launch(arrayOf("application/pdf")) }
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tool Ribbon
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EditorToolType.entries.forEach { tool ->
                            FilterChip(
                                selected = activeTool == tool,
                                onClick = {
                                    activeTool = tool
                                    if (tool == EditorToolType.IMAGE) {
                                        imageOverlayPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                },
                                label = { Text(tool.label) }
                            )
                        }
                    }

                    // Color Palette + Quick Stamp / Date / Page Controls
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val palette = listOf(
                            0xFF00E5FFL to "Cyan",
                            0xFFFFEB3BL to "Yellow",
                            0xFFF43F5EL to "Rose",
                            0xFF10B981L to "Green",
                            0xFF0F172AL to "Ink"
                        )
                        palette.forEach { (argb, label) ->
                            FilterChip(
                                selected = activeColorArgb == argb,
                                onClick = { activeColorArgb = argb },
                                label = { Text(label) }
                            )
                        }
                        selectedAnnotationId?.let { selId ->
                            OutlinedButton(onClick = {
                                pushChange(annotations.filterNot { it.localId == selId })
                                selectedAnnotationId = null
                            }) {
                                Icon(Icons.Default.Delete, null, tint = RoseDanger)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Delete Selected")
                            }
                            OutlinedButton(onClick = {
                                pushChange(annotations.map {
                                    if (it.localId == selId) {
                                        it.copy(
                                            rightNorm = (it.rightNorm + 0.06f).coerceAtMost(0.98f),
                                            bottomNorm = (it.bottomNorm + 0.04f).coerceAtMost(0.98f)
                                        )
                                    } else it
                                })
                            }) { Text("+Size") }
                        }
                    }

                    // Interactive Page Canvas
                    val bmp = pageBitmap
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (bmp != null) {
                            val ratio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
                            val pageAnns = annotations.filter { it.pageIndex == currentPage }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, CyanGlow.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .pointerInput(activeTool, currentPage, activeColorArgb, signatures) {
                                        detectTapGestures { offset ->
                                            val nx = (offset.x / size.width).coerceIn(0.02f, 0.95f)
                                            val ny = (offset.y / size.height).coerceIn(0.02f, 0.95f)
                                            when (activeTool) {
                                                EditorToolType.SELECT -> {
                                                    selectedAnnotationId = pageAnns.lastOrNull {
                                                        nx in it.leftNorm..it.rightNorm && ny in it.topNorm..it.bottomNorm
                                                    }?.localId
                                                }
                                                EditorToolType.TEXT, EditorToolType.COMMENT, EditorToolType.WATERMARK -> {
                                                    showTextPrompt = NormalizedPoint(nx, ny)
                                                }
                                                EditorToolType.STAMP -> {
                                                    val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                                                    val ann = PdfOverlayAnnotation(
                                                        localId = UUID.randomUUID().toString(),
                                                        pageIndex = currentPage,
                                                        toolType = EditorToolType.STAMP.name,
                                                        leftNorm = nx,
                                                        topNorm = ny,
                                                        rightNorm = (nx + 0.28f).coerceAtMost(0.98f),
                                                        bottomNorm = (ny + 0.06f).coerceAtMost(0.98f),
                                                        text = "APPROVED $dateStr",
                                                        colorArgb = activeColorArgb
                                                    )
                                                    pushChange(annotations + ann)
                                                }
                                                EditorToolType.SIGNATURE -> {
                                                    val sig = signatures.firstOrNull()
                                                    val payload = sig?.let {
                                                        runCatching { Json.decodeFromString<SignatureStrokesPayload>(it.strokePathsJson) }.getOrNull()
                                                    }
                                                    val pts = payload?.strokes?.flatten().orEmpty().map { pt ->
                                                        NormalizedPoint(
                                                            (nx + pt.x * 0.25f).coerceIn(0f, 1f),
                                                            (ny + pt.y * 0.10f).coerceIn(0f, 1f)
                                                        )
                                                    }
                                                    if (pts.size >= 2) {
                                                        pushChange(
                                                            annotations + PdfOverlayAnnotation(
                                                                localId = UUID.randomUUID().toString(),
                                                                pageIndex = currentPage,
                                                                toolType = EditorToolType.SIGNATURE.name,
                                                                leftNorm = nx,
                                                                topNorm = ny,
                                                                rightNorm = (nx + 0.25f).coerceAtMost(1f),
                                                                bottomNorm = (ny + 0.10f).coerceAtMost(1f),
                                                                points = pts,
                                                                colorArgb = activeColorArgb
                                                            )
                                                        )
                                                    } else {
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar("Draw & save a signature in Sign PDF first.")
                                                        }
                                                    }
                                                }
                                                else -> Unit
                                            }
                                        }
                                    }
                                    .pointerInput(activeTool, currentPage, activeColorArgb) {
                                        detectDragGestures(
                                            onDragStart = { startOffset ->
                                                val p = NormalizedPoint(
                                                    (startOffset.x / size.width).coerceIn(0f, 1f),
                                                    (startOffset.y / size.height).coerceIn(0f, 1f)
                                                )
                                                dragStart = p
                                                dragCurrent = p
                                                if (activeTool == EditorToolType.FREEHAND) {
                                                    liveStroke.clear()
                                                    liveStroke.add(p)
                                                }
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                val p = NormalizedPoint(
                                                    (change.position.x / size.width).coerceIn(0f, 1f),
                                                    (change.position.y / size.height).coerceIn(0f, 1f)
                                                )
                                                dragCurrent = p
                                                if (activeTool == EditorToolType.FREEHAND) {
                                                    liveStroke.add(p)
                                                } else if (activeTool == EditorToolType.SELECT && selectedAnnotationId != null) {
                                                    val dx = dragAmount.x / size.width
                                                    val dy = dragAmount.y / size.height
                                                    annotations = annotations.map { ann ->
                                                        if (ann.localId == selectedAnnotationId) {
                                                            ann.copy(
                                                                leftNorm = (ann.leftNorm + dx).coerceIn(0f, 0.95f),
                                                                rightNorm = (ann.rightNorm + dx).coerceIn(0.05f, 1f),
                                                                topNorm = (ann.topNorm + dy).coerceIn(0f, 0.95f),
                                                                bottomNorm = (ann.bottomNorm + dy).coerceIn(0.05f, 1f)
                                                            )
                                                        } else ann
                                                    }
                                                }
                                            },
                                            onDragEnd = {
                                                val s = dragStart
                                                val e = dragCurrent
                                                if (activeTool == EditorToolType.FREEHAND && liveStroke.size >= 2) {
                                                    pushChange(
                                                        annotations + PdfOverlayAnnotation(
                                                            localId = UUID.randomUUID().toString(),
                                                            pageIndex = currentPage,
                                                            toolType = EditorToolType.FREEHAND.name,
                                                            points = liveStroke.toList(),
                                                            colorArgb = activeColorArgb
                                                        )
                                                    )
                                                    liveStroke.clear()
                                                } else if (s != null && e != null && activeTool in listOf(
                                                        EditorToolType.HIGHLIGHT,
                                                        EditorToolType.UNDERLINE,
                                                        EditorToolType.STRIKETHROUGH,
                                                        EditorToolType.RECTANGLE,
                                                        EditorToolType.ARROW
                                                    )
                                                ) {
                                                    val l = minOf(s.x, e.x)
                                                    val r = maxOf(s.x, e.x)
                                                    val t = minOf(s.y, e.y)
                                                    val b = maxOf(s.y, e.y)
                                                    pushChange(
                                                        annotations + PdfOverlayAnnotation(
                                                            localId = UUID.randomUUID().toString(),
                                                            pageIndex = currentPage,
                                                            toolType = activeTool.name,
                                                            leftNorm = l,
                                                            topNorm = t,
                                                            rightNorm = r,
                                                            bottomNorm = b,
                                                            points = listOf(s, e),
                                                            colorArgb = activeColorArgb
                                                        )
                                                    )
                                                }
                                                dragStart = null
                                                dragCurrent = null
                                            }
                                        )
                                    }
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Editable PDF Page",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    for (ann in pageAnns) {
                                        val c = Color(ann.colorArgb.toInt())
                                        val l = ann.leftNorm * size.width
                                        val r = ann.rightNorm * size.width
                                        val t = ann.topNorm * size.height
                                        val b = ann.bottomNorm * size.height
                                        when (ann.toolType) {
                                            EditorToolType.HIGHLIGHT.name -> drawRect(
                                                color = c.copy(alpha = 0.35f),
                                                topLeft = Offset(l, t),
                                                size = Size((r - l).coerceAtLeast(10f), (b - t).coerceAtLeast(10f))
                                            )
                                            EditorToolType.UNDERLINE.name -> drawLine(c, Offset(l, b), Offset(r, b), strokeWidth = 5f)
                                            EditorToolType.STRIKETHROUGH.name -> drawLine(c, Offset(l, (t + b) / 2f), Offset(r, (t + b) / 2f), strokeWidth = 5f)
                                            EditorToolType.RECTANGLE.name -> drawRect(
                                                color = c,
                                                topLeft = Offset(l, t),
                                                size = Size((r - l).coerceAtLeast(10f), (b - t).coerceAtLeast(10f)),
                                                style = Stroke(width = 5f)
                                            )
                                            EditorToolType.ARROW.name -> {
                                                val p1 = ann.points.firstOrNull() ?: NormalizedPoint(ann.leftNorm, ann.topNorm)
                                                val p2 = ann.points.lastOrNull() ?: NormalizedPoint(ann.rightNorm, ann.bottomNorm)
                                                drawLine(
                                                    c,
                                                    Offset(p1.x * size.width, p1.y * size.height),
                                                    Offset(p2.x * size.width, p2.y * size.height),
                                                    strokeWidth = 6f
                                                )
                                            }
                                            EditorToolType.FREEHAND.name, EditorToolType.SIGNATURE.name -> {
                                                if (ann.points.size >= 2) {
                                                    val path = Path().apply {
                                                        moveTo(ann.points.first().x * size.width, ann.points.first().y * size.height)
                                                        ann.points.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                                                    }
                                                    drawPath(path, c, style = Stroke(width = 5f))
                                                }
                                            }
                                            else -> {
                                                drawRect(
                                                    color = c.copy(alpha = 0.25f),
                                                    topLeft = Offset(l, t),
                                                    size = Size((r - l).coerceAtLeast(50f), (b - t).coerceAtLeast(24f))
                                                )
                                            }
                                        }
                                        if (ann.localId == selectedAnnotationId) {
                                            drawRect(
                                                color = CyanGlow,
                                                topLeft = Offset(l - 4f, t - 4f),
                                                size = Size((r - l) + 8f, (b - t) + 8f),
                                                style = Stroke(width = 3f)
                                            )
                                        }
                                    }

                                    if (liveStroke.size >= 2) {
                                        val path = Path().apply {
                                            moveTo(liveStroke.first().x * size.width, liveStroke.first().y * size.height)
                                            liveStroke.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                                        }
                                        drawPath(path, Color(activeColorArgb.toInt()), style = Stroke(width = 5f))
                                    }
                                }
                            }
                        }
                    }

                    // Page Header/Footer/Page Numbers quick strip + Navigation & Export
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { if (currentPage > 0) currentPage-- },
                                enabled = currentPage > 0
                            ) {
                                Icon(Icons.Default.NavigateBefore, contentDescription = "Previous page")
                            }
                            Text("Page ${currentPage + 1}/$pageCount")
                            IconButton(
                                onClick = { if (currentPage < pageCount - 1) currentPage++ },
                                enabled = currentPage < pageCount - 1
                            ) {
                                Icon(Icons.Default.NavigateNext, contentDescription = "Next page")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = addPageNumbers, onCheckedChange = { addPageNumbers = it })
                            Text("Pg#", style = MaterialTheme.typography.labelSmall)
                        }
                        GlassPrimaryButton(
                            text = "Export Copy",
                            icon = Icons.Default.Save,
                            testTag = "editor_export_button",
                            onClick = {
                                val src = workingFile ?: return@GlassPrimaryButton
                                scope.launch {
                                    runCatching {
                                        val outName = "Edited_${docName}"
                                        val dest = container.fileManager.createVaultTempFile(outName)
                                        container.annotationExporter.exportAnnotatedCopy(
                                            sourcePdf = src,
                                            outputPdf = dest,
                                            annotations = annotations,
                                            headerText = headerText,
                                            footerText = footerText,
                                            addPageNumbers = addPageNumbers,
                                            watermarkText = watermarkText
                                        )
                                        val uri = container.fileManager.fileToUri(dest)
                                        container.repository.registerOpenedDocument(uri, pageCount, 0)
                                        container.repository.recordHistory(
                                            "EDIT_PDF",
                                            docName,
                                            uri,
                                            dest.name,
                                            "SUCCESS",
                                            "${annotations.size} overlay(s) exported"
                                        )
                                        snackbarHostState.showSnackbar("Saved new edited PDF: ${dest.name}")
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Export error: ${it.message}")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    showTextPrompt?.let { pt ->
        AlertDialog(
            onDismissRequest = { showTextPrompt = null },
            title = { Text(activeTool.label) },
            text = {
                OutlinedTextField(
                    value = textOverlayInput,
                    onValueChange = { textOverlayInput = it },
                    label = { Text("Enter text") },
                    singleLine = false
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val ann = PdfOverlayAnnotation(
                        localId = UUID.randomUUID().toString(),
                        pageIndex = currentPage,
                        toolType = activeTool.name,
                        leftNorm = pt.x,
                        topNorm = pt.y,
                        rightNorm = (pt.x + 0.36f).coerceAtMost(0.98f),
                        bottomNorm = (pt.y + 0.06f).coerceAtMost(0.98f),
                        text = textOverlayInput.ifBlank { "Note" },
                        colorArgb = activeColorArgb
                    )
                    pushChange(annotations + ann)
                    textOverlayInput = ""
                    showTextPrompt = null
                }) { Text("Place") }
            },
            dismissButton = {
                TextButton(onClick = { showTextPrompt = null }) { Text("Cancel") }
            }
        )
    }
}
