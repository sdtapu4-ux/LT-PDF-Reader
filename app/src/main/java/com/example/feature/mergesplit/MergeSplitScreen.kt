package com.example.feature.mergesplit

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.io.File

data class QueuedPdfFile(
    val uri: Uri,
    val name: String,
    val tempFile: File,
    val pageCount: Int
)

@Composable
fun MergeSplitScreen(
    initialMode: String,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var isMergeMode by remember { mutableStateOf(initialMode.uppercase() != "SPLIT") }
    var mergeQueue by remember { mutableStateOf<List<QueuedPdfFile>>(emptyList()) }
    var outputFilename by remember { mutableStateOf("Merged_LT_Document.pdf") }
    var splitSource by remember { mutableStateOf<QueuedPdfFile?>(null) }
    var splitRangeExpr by remember { mutableStateOf("1-2") }
    var splitEveryN by remember { mutableStateOf("1") }
    var splitByRange by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var lastOutputUri by remember { mutableStateOf<Uri?>(null) }
    var lastOutputFile by remember { mutableStateOf<File?>(null) }

    val multiPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val added = uris.mapNotNull { uri ->
                    runCatching {
                        container.fileManager.takePersistableReadPermission(uri)
                        val tmp = container.fileManager.copyUriToTempFile(uri, "m_", ".pdf")
                        val count = container.inspectorEngine.inspectMetadata(tmp).pageCount
                        QueuedPdfFile(uri, container.fileManager.resolveDisplayName(uri), tmp, count)
                    }.getOrNull()
                }
                mergeQueue = mergeQueue + added
            }
        }
    }

    val singlePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    container.fileManager.takePersistableReadPermission(uri)
                    val tmp = container.fileManager.copyUriToTempFile(uri, "s_", ".pdf")
                    val count = container.inspectorEngine.inspectMetadata(tmp).pageCount
                    splitSource = QueuedPdfFile(uri, container.fileManager.resolveDisplayName(uri), tmp, count)
                    splitRangeExpr = if (count > 1) "1-${(count / 2).coerceAtLeast(1)}" else "1"
                }.onFailure {
                    snackbarHostState.showSnackbar("Failed to load PDF: ${it.message}")
                }
            }
        }
    }

    val safExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val src = lastOutputFile ?: return@rememberLauncherForActivityResult
        if (destUri != null) {
            scope.launch {
                container.fileManager.copyFileToSafUri(src, destUri)
                snackbarHostState.showSnackbar("Exported to chosen SAF destination.")
            }
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = if (isMergeMode) "Merge PDFs" else "Split PDF",
                    subtitle = "Reorder, Ranges & Multi-File Export",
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
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = isMergeMode,
                            onClick = { isMergeMode = true },
                            label = { Text("Merge PDFs") }
                        )
                        FilterChip(
                            selected = !isMergeMode,
                            onClick = { isMergeMode = false },
                            label = { Text("Split / Extract") }
                        )
                    }
                }

                if (isProcessing) {
                    item {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanGlow)
                    }
                }

                if (isMergeMode) {
                    item {
                        GlassCard(accentColor = ElectricBlue) {
                            OutlinedTextField(
                                value = outputFilename,
                                onValueChange = { outputFilename = it },
                                label = { Text("Merged Output Filename") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { multiPdfPicker.launch(arrayOf("application/pdf")) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Add, null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add PDFs")
                                }
                                GlassPrimaryButton(
                                    text = "Merge (${mergeQueue.size})",
                                    icon = Icons.Default.MergeType,
                                    enabled = mergeQueue.size >= 2 && !isProcessing,
                                    testTag = "merge_execute_button",
                                    onClick = {
                                        scope.launch {
                                            isProcessing = true
                                            runCatching {
                                                val out = container.fileManager.createVaultTempFile(outputFilename)
                                                container.organizerEngine.mergePdfs(mergeQueue.map { it.tempFile }, out)
                                                val uri = container.fileManager.fileToUri(out)
                                                val total = container.inspectorEngine.inspectMetadata(out).pageCount
                                                container.repository.registerOpenedDocument(uri, total, 0)
                                                container.repository.recordHistory(
                                                    "MERGE_PDF",
                                                    "${mergeQueue.size} files",
                                                    uri,
                                                    out.name,
                                                    "SUCCESS",
                                                    "$total total pages"
                                                )
                                                lastOutputFile = out
                                                lastOutputUri = uri
                                                snackbarHostState.showSnackbar("Merged ${out.name} ($total pages)")
                                            }.onFailure {
                                                snackbarHostState.showSnackbar("Merge failed: ${it.message}")
                                            }
                                            isProcessing = false
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    itemsIndexed(mergeQueue) { index, item ->
                        GlassCard(accentColor = CyanGlow) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${index + 1}. ${item.name}", style = MaterialTheme.typography.titleSmall)
                                    Text("${item.pageCount} pages", style = MaterialTheme.typography.labelSmall)
                                }
                                IconButton(
                                    onClick = {
                                        if (index > 0) {
                                            val list = mergeQueue.toMutableList()
                                            val moved = list.removeAt(index)
                                            list.add(index - 1, moved)
                                            mergeQueue = list
                                        }
                                    },
                                    enabled = index > 0
                                ) {
                                    Icon(Icons.Default.ArrowUpward, contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = {
                                        if (index < mergeQueue.lastIndex) {
                                            val list = mergeQueue.toMutableList()
                                            val moved = list.removeAt(index)
                                            list.add(index + 1, moved)
                                            mergeQueue = list
                                        }
                                    },
                                    enabled = index < mergeQueue.lastIndex
                                ) {
                                    Icon(Icons.Default.ArrowDownward, contentDescription = "Move down")
                                }
                                IconButton(onClick = {
                                    mergeQueue = mergeQueue.filterIndexed { i, _ -> i != index }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                } else {
                    item {
                        GlassCard(accentColor = VioletAccent) {
                            GlassPrimaryButton(
                                text = splitSource?.let { "${it.name} (${it.pageCount} pages)" } ?: "Select PDF to Split",
                                icon = Icons.Default.FileOpen,
                                onClick = { singlePdfPicker.launch(arrayOf("application/pdf")) }
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = splitByRange,
                                    onClick = { splitByRange = true },
                                    label = { Text("By Page Range") }
                                )
                                FilterChip(
                                    selected = !splitByRange,
                                    onClick = { splitByRange = false },
                                    label = { Text("Every N Pages") }
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            if (splitByRange) {
                                OutlinedTextField(
                                    value = splitRangeExpr,
                                    onValueChange = { splitRangeExpr = it },
                                    label = { Text("Page range (e.g. 1-3, 5)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            } else {
                                OutlinedTextField(
                                    value = splitEveryN,
                                    onValueChange = { splitEveryN = it },
                                    label = { Text("Pages per output PDF") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            GlassPrimaryButton(
                                text = "Split PDF",
                                icon = Icons.Default.CallSplit,
                                enabled = splitSource != null && !isProcessing,
                                testTag = "split_execute_button",
                                onClick = {
                                    val src = splitSource ?: return@GlassPrimaryButton
                                    scope.launch {
                                        isProcessing = true
                                        runCatching {
                                            if (splitByRange) {
                                                val pages = container.organizerEngine.parsePageRangeExpression(splitRangeExpr, src.pageCount)
                                                val out = container.fileManager.createVaultTempFile("Split_${src.name}")
                                                container.organizerEngine.extractPageRange(src.tempFile, pages, out)
                                                val uri = container.fileManager.fileToUri(out)
                                                container.repository.registerOpenedDocument(uri, pages.size, 0)
                                                lastOutputFile = out
                                                lastOutputUri = uri
                                                snackbarHostState.showSnackbar("Extracted ${pages.size} page(s) to ${out.name}")
                                            } else {
                                                val n = splitEveryN.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                                val parts = container.organizerEngine.splitByEveryNPages(
                                                    src.tempFile,
                                                    n,
                                                    container.fileManager.vaultDir,
                                                    src.name.substringBeforeLast('.')
                                                )
                                                parts.firstOrNull()?.let { first ->
                                                    lastOutputFile = first
                                                    lastOutputUri = container.fileManager.fileToUri(first)
                                                }
                                                parts.forEach { p ->
                                                    container.repository.registerOpenedDocument(container.fileManager.fileToUri(p), n, 0)
                                                }
                                                snackbarHostState.showSnackbar("Created ${parts.size} split PDF file(s) in Vault.")
                                            }
                                        }.onFailure {
                                            snackbarHostState.showSnackbar("Split failed: ${it.message}")
                                        }
                                        isProcessing = false
                                    }
                                }
                            )
                        }
                    }
                }

                lastOutputUri?.let { uri ->
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { safExportLauncher.launch(lastOutputFile?.name ?: "output.pdf") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Save Copy via SAF") }
                            GlassPrimaryButton(
                                text = "Open Output",
                                onClick = { onNavigate(LtRoute.Reader(uri.toString())) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
