package com.example.feature.compressor

import android.net.Uri
import android.text.format.Formatter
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.pdfengine.CompressionLevel
import com.example.pdfengine.CompressionReport
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.EmeraldSuccess
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun CompressorScreen(
    initialUriString: String?,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedFiles by remember { mutableStateOf<List<Pair<String, File>>>(emptyList()) }
    var level by remember { mutableStateOf(CompressionLevel.MEDIUM) }
    var maxDimPx by remember { mutableFloatStateOf(level.maxImageDimensionPx.toFloat()) }
    var stripMetadata by remember { mutableStateOf(false) }
    var isBusy by remember { mutableStateOf(false) }
    var reports by remember { mutableStateOf<List<CompressionReport>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                selectedFiles = uris.mapNotNull { uri ->
                    runCatching {
                        container.fileManager.resolveDisplayName(uri) to
                            container.fileManager.copyUriToTempFile(uri, "cmp_", ".pdf")
                    }.getOrNull()
                }
                reports = emptyList()
            }
        }
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && selectedFiles.isEmpty()) {
            val uri = Uri.parse(initialUriString)
            val tmp = container.fileManager.copyUriToTempFile(uri, "cmp_", ".pdf")
            selectedFiles = listOf(container.fileManager.resolveDisplayName(uri) to tmp)
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "PDF Compression",
                    subtitle = "Smart Image Optimization & Batch Shrink",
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
                    GlassCard(accentColor = EmeraldSuccess) {
                        GlassPrimaryButton(
                            text = if (selectedFiles.isEmpty()) "Select PDF(s) for Compression" else "${selectedFiles.size} PDF(s) Ready",
                            icon = Icons.Default.FileOpen,
                            onClick = { picker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Compression Profile", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompressionLevel.entries.forEach { lvl ->
                                FilterChip(
                                    selected = level == lvl,
                                    onClick = {
                                        level = lvl
                                        maxDimPx = lvl.maxImageDimensionPx.toFloat()
                                        stripMetadata = lvl.stripMetadata
                                    },
                                    label = { Text(lvl.name) }
                                )
                            }
                        }
                        Text("Max Image Resolution: ${maxDimPx.toInt()} px")
                        Slider(value = maxDimPx, onValueChange = { maxDimPx = it }, valueRange = 600f..2400f)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = stripMetadata, onCheckedChange = { stripMetadata = it })
                            Text("Strip document metadata for extra savings")
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassPrimaryButton(
                            text = "Compress PDF(s)",
                            icon = Icons.Default.Compress,
                            accentColor = EmeraldSuccess,
                            enabled = selectedFiles.isNotEmpty() && !isBusy,
                            onClick = {
                                scope.launch {
                                    isBusy = true
                                    val newReports = mutableListOf<CompressionReport>()
                                    for ((name, file) in selectedFiles) {
                                        runCatching {
                                            val out = container.fileManager.createVaultTempFile("Compressed_$name")
                                            val rep = container.compressorEngine.compressPdf(
                                                file,
                                                out,
                                                level,
                                                maxDimPx.toInt(),
                                                stripMetadata
                                            )
                                            container.repository.registerOpenedDocument(
                                                container.fileManager.fileToUri(out),
                                                1,
                                                0
                                            )
                                            newReports.add(rep)
                                        }
                                    }
                                    reports = newReports
                                    isBusy = false
                                    snackbarHostState.showSnackbar("Compressed ${newReports.size} file(s).")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (isBusy) {
                    item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanGlow) }
                }

                items(reports) { rep ->
                    GlassCard(accentColor = CyanGlow) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rep.outputFile.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Before: ${Formatter.formatShortFileSize(context, rep.originalBytes)}  →  After: ${Formatter.formatShortFileSize(context, rep.compressedBytes)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text("${rep.optimizedImageCount} embedded image(s) optimized", style = MaterialTheme.typography.labelSmall)
                            }
                            GlassBadge(text = "-${rep.reductionPercent}%", color = EmeraldSuccess)
                        }
                    }
                }
            }
        }
    }
}
