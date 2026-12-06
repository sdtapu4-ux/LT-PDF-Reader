package com.example.feature.compare

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.pdfengine.PdfCompareResult
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ComparePdfScreen(
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var leftFile by remember { mutableStateOf<Pair<String, File>?>(null) }
    var rightFile by remember { mutableStateOf<Pair<String, File>?>(null) }
    var result by remember { mutableStateOf<PdfCompareResult?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    val pickLeft = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val tmp = container.fileManager.copyUriToTempFile(uri, "cmp_l_", ".pdf")
                leftFile = container.fileManager.resolveDisplayName(uri) to tmp
            }
        }
    }

    val pickRight = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val tmp = container.fileManager.copyUriToTempFile(uri, "cmp_r_", ".pdf")
                rightFile = container.fileManager.resolveDisplayName(uri) to tmp
            }
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                GlassTopBar(
                    title = "Compare Two PDFs",
                    subtitle = "Page-by-Page Text & Structure Diff",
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
                    GlassCard(accentColor = VioletAccent) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassPrimaryButton(
                                text = leftFile?.first ?: "Select PDF A",
                                icon = Icons.Default.FileOpen,
                                onClick = { pickLeft.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.weight(1f)
                            )
                            GlassPrimaryButton(
                                text = rightFile?.first ?: "Select PDF B",
                                icon = Icons.Default.FileOpen,
                                accentColor = VioletAccent,
                                onClick = { pickRight.launch(arrayOf("application/pdf")) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        GlassPrimaryButton(
                            text = "Run Comparison",
                            icon = Icons.AutoMirrored.Filled.CompareArrows,
                            enabled = leftFile != null && rightFile != null && !isBusy,
                            onClick = {
                                val l = leftFile ?: return@GlassPrimaryButton
                                val r = rightFile ?: return@GlassPrimaryButton
                                scope.launch {
                                    isBusy = true
                                    result = container.inspectorEngine.comparePdfs(l.second, l.first, r.second, r.first)
                                    isBusy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (isBusy) {
                    item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = CyanGlow) }
                }

                result?.let { res ->
                    item {
                        GlassCard(accentColor = CyanGlow) {
                            Text(
                                "${res.leftFileName} (${res.leftPageCount}p) vs ${res.rightFileName} (${res.rightPageCount}p)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "Identical text pages: ${res.identicalTextPages} / ${maxOf(res.leftPageCount, res.rightPageCount)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    items(res.pageDiffs) { diff ->
                        val badgeColor = when (diff.status) {
                            "SAME" -> EmeraldSuccess
                            "ADDED" -> CyanGlow
                            else -> RoseDanger
                        }
                        GlassCard(accentColor = badgeColor) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Page ${diff.pageNumber}", style = MaterialTheme.typography.titleSmall)
                                GlassBadge(text = diff.status, color = badgeColor)
                            }
                            diff.addedLines.forEach { line ->
                                Text("+ $line", color = EmeraldSuccess, style = MaterialTheme.typography.bodySmall)
                            }
                            diff.removedLines.forEach { line ->
                                Text("- $line", color = RoseDanger, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
