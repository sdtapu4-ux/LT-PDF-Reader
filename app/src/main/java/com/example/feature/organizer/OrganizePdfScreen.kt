package com.example.feature.organizer

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.AndroidPdfRendererBackend
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.RoseDanger
import kotlinx.coroutines.launch
import java.io.File

data class OrganizedPageSlot(
    val sourcePageIndex: Int,
    val rotation: Int = 0
)

@Composable
fun OrganizePdfScreen(
    initialUriString: String?,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var workingFile by remember { mutableStateOf<File?>(null) }
    var docName by remember { mutableStateOf("Organize PDF") }
    var backend by remember { mutableStateOf<AndroidPdfRendererBackend?>(null) }
    var slots by remember { mutableStateOf<List<OrganizedPageSlot>>(emptyList()) }
    var selectedSlotIndex by remember { mutableStateOf<Int?>(null) }
    var cropFraction by remember { mutableFloatStateOf(0f) }

    fun loadPdf(uri: Uri) {
        scope.launch {
            runCatching {
                container.fileManager.takePersistableReadPermission(uri)
                val tmp = container.fileManager.copyUriToTempFile(uri, "org_", ".pdf")
                backend?.close()
                val b = AndroidPdfRendererBackend(tmp, container.pageCache)
                backend = b
                workingFile = tmp
                docName = container.fileManager.resolveDisplayName(uri)
                slots = (0 until b.pageCount).map { OrganizedPageSlot(it, 0) }
                selectedSlotIndex = if (b.pageCount > 0) 0 else null
            }.onFailure {
                snackbarHostState.showSnackbar("Unable to load PDF: ${it.message}")
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::loadPdf)
    }

    val insertPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val base = workingFile ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                runCatching {
                    val insTmp = container.fileManager.copyUriToTempFile(uri, "ins_", ".pdf")
                    val mergedOut = File.createTempFile("org_ins_", ".pdf", container.fileManager.tempDir)
                    val insertPos = (selectedSlotIndex ?: slots.size).coerceIn(0, slots.size)
                    container.organizerEngine.insertPagesFromPdf(base, insTmp, insertPos, mergedOut)
                    loadPdf(Uri.fromFile(mergedOut))
                    snackbarHostState.showSnackbar("Inserted pages at position ${insertPos + 1}.")
                }.onFailure {
                    snackbarHostState.showSnackbar("Insert failed: ${it.message}")
                }
            }
        }
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && workingFile == null) {
            loadPdf(Uri.parse(initialUriString))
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
                    subtitle = "${slots.size} pages in layout",
                    onBack = onBack,
                    actions = {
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
                    GlassCard(accentColor = CyanGlow, elevated = true) {
                        Text("Organize PDF Pages", style = MaterialTheme.typography.titleLarge)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Reorder, duplicate, delete, rotate, crop, insert, and reverse pages with live thumbnails.")
                        Spacer(modifier = Modifier.height(14.dp))
                        GlassPrimaryButton(
                            text = "Select PDF",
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { slots = slots.reversed() },
                            leadingIcon = { Icon(Icons.Default.SwapVert, null) },
                            label = { Text("Reverse") }
                        )
                        FilterChip(
                            selected = cropFraction > 0f,
                            onClick = { cropFraction = if (cropFraction == 0f) 0.08f else 0f },
                            leadingIcon = { Icon(Icons.Default.Crop, null) },
                            label = { Text(if (cropFraction > 0f) "Crop 8% On" else "Crop 8%") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = { insertPdfLauncher.launch(arrayOf("application/pdf")) },
                            leadingIcon = { Icon(Icons.Default.PostAdd, null) },
                            label = { Text("Insert PDF") }
                        )
                    }

                    selectedSlotIndex?.let { sel ->
                        if (sel in slots.indices) {
                            GlassCard(accentColor = CyanGlow, contentPadding = PaddingValues(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Slot ${sel + 1}", style = MaterialTheme.typography.labelLarge)
                                    IconButton(
                                        onClick = {
                                            if (sel > 0) {
                                                val list = slots.toMutableList()
                                                val item = list.removeAt(sel)
                                                list.add(sel - 1, item)
                                                slots = list
                                                selectedSlotIndex = sel - 1
                                            }
                                        },
                                        enabled = sel > 0
                                    ) { Icon(Icons.Default.ArrowBack, "Move left") }
                                    IconButton(
                                        onClick = {
                                            if (sel < slots.lastIndex) {
                                                val list = slots.toMutableList()
                                                val item = list.removeAt(sel)
                                                list.add(sel + 1, item)
                                                slots = list
                                                selectedSlotIndex = sel + 1
                                            }
                                        },
                                        enabled = sel < slots.lastIndex
                                    ) { Icon(Icons.Default.ArrowForward, "Move right") }
                                    IconButton(onClick = {
                                        slots = slots.mapIndexed { idx, s ->
                                            if (idx == sel) s.copy(rotation = (s.rotation + 90) % 360) else s
                                        }
                                    }) { Icon(Icons.Default.RotateRight, "Rotate 90") }
                                    IconButton(onClick = {
                                        val list = slots.toMutableList()
                                        list.add(sel + 1, list[sel])
                                        slots = list
                                    }) { Icon(Icons.Default.ContentCopy, "Duplicate") }
                                    IconButton(
                                        onClick = {
                                            if (slots.size > 1) {
                                                slots = slots.filterIndexed { idx, _ -> idx != sel }
                                                selectedSlotIndex = sel.coerceAtMost(slots.lastIndex)
                                            }
                                        },
                                        enabled = slots.size > 1
                                    ) { Icon(Icons.Default.Delete, "Delete page", tint = RoseDanger) }
                                }
                            }
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(110.dp),
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(slots) { idx, slot ->
                            var thumb by remember(slot.sourcePageIndex, workingFile) { mutableStateOf<Bitmap?>(null) }
                            LaunchedEffect(slot.sourcePageIndex, workingFile) {
                                thumb = backend?.renderThumbnail("org_${workingFile?.name}", slot.sourcePageIndex, 220)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (idx == selectedSlotIndex) 2.5.dp else 1.dp,
                                        color = if (idx == selectedSlotIndex) CyanGlow else Color.White.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { selectedSlotIndex = idx }
                                    .padding(6.dp)
                            ) {
                                thumb?.let {
                                    Image(
                                        bitmap = it.asImageBitmap(),
                                        contentDescription = "Page ${slot.sourcePageIndex + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.72f)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "#${idx + 1} (Src ${slot.sourcePageIndex + 1}) ${if (slot.rotation != 0) "${slot.rotation}°" else ""}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    GlassPrimaryButton(
                        text = "Export Organized PDF",
                        icon = Icons.Default.Save,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val src = workingFile ?: return@GlassPrimaryButton
                            scope.launch {
                                runCatching {
                                    val out = container.fileManager.createVaultTempFile("Organized_${docName}")
                                    val rotations = slots.mapIndexedNotNull { idx, slot ->
                                        if (slot.rotation != 0) idx to slot.rotation else null
                                    }.toMap()
                                    container.organizerEngine.reorderAndTransformPages(
                                        inputFile = src,
                                        orderedZeroBasedIndices = slots.map { it.sourcePageIndex },
                                        rotationsPerOutputIndex = rotations,
                                        cropMarginFraction = cropFraction,
                                        outputFile = out
                                    )
                                    val uri = container.fileManager.fileToUri(out)
                                    container.repository.registerOpenedDocument(uri, slots.size, 0)
                                    snackbarHostState.showSnackbar("Saved ${out.name}")
                                    onNavigate(LtRoute.Reader(uri.toString()))
                                }.onFailure {
                                    snackbarHostState.showSnackbar("Organize failed: ${it.message}")
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}
