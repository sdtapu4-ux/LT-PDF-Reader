package com.example.feature.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppContainer
import com.example.database.AuthorizedFolderEntity
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.feature.home.HomeViewModel
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.VioletAccent

@Composable
fun FolderDiscoverySetupScreen(
    container: AppContainer,
    homeViewModel: HomeViewModel,
    darkTheme: Boolean,
    isFirstRun: Boolean,
    onContinueToLibrary: () -> Unit,
    onBack: () -> Unit
) {
    val state by homeViewModel.uiState.collectAsStateWithLifecycle()
    var pendingCategoryHint by remember { mutableStateOf<String?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            homeViewModel.authorizeFolder(treeUri, pendingCategoryHint)
        }
        pendingCategoryHint = null
    }

    BackHandler(enabled = !isFirstRun) {
        onBack()
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                if (!isFirstRun) {
                    GlassTopBar(
                        title = "Authorized PDF Folders",
                        subtitle = "Automatic Recursive Scoped Storage Discovery",
                        onBack = onBack
                    )
                }
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassPrimaryButton(
                        text = if (state.authorizedFolders.isEmpty()) {
                            "Continue to Library (${state.totalPdfCount} PDFs)"
                        } else {
                            "Scan & Open Library (${state.totalPdfCount} PDFs)"
                        },
                        icon = Icons.Default.CheckCircle,
                        testTag = "finish_folder_setup_button",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            homeViewModel.completeFirstRunSetup()
                            onContinueToLibrary()
                        }
                    )
                    if (isFirstRun && state.authorizedFolders.isEmpty()) {
                        TextButton(
                            onClick = {
                                homeViewModel.completeFirstRunSetup()
                                onContinueToLibrary()
                            },
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .testTag("skip_folder_setup_button")
                        ) {
                            Text("Skip for Now (You can add folders anytime)")
                        }
                    }
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isFirstRun) Modifier.statusBarsPadding() else Modifier)
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    GlassCard(
                        elevated = true,
                        accentColor = CyanGlow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        GlassBadge(text = "AUTOMATIC PDF DISCOVERY", color = CyanGlow)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "LT PDF Reader",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Authorize your PDF folders once. LT PDF Reader scans folders and nested subfolders automatically using Android Storage Access Framework — no manual one-by-one file importing needed.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "100% offline • Scoped Storage compliant • Persistent read access",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSuccess
                            )
                        }
                    }
                }

                if (state.scanProgress.isScanning) {
                    item {
                        GlassCard(accentColor = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Scanning ${state.scanProgress.currentFolderName}...",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { state.scanProgress.progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = CyanGlow
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${state.scanProgress.pdfsDiscovered} PDFs discovered across ${state.scanProgress.foldersScanned}/${state.scanProgress.totalFolders} sources",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    Text(
                        text = "1. Select Folders to Auto-Scan",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                item {
                    FolderPermissionActionCard(
                        title = "Authorize Downloads Folder",
                        subtitle = "Automatically find downloaded PDFs, bills, tickets, and nested folders.",
                        icon = Icons.Default.Download,
                        accent = CyanGlow,
                        testTag = "authorize_downloads_button",
                        onClick = {
                            pendingCategoryHint = "DOWNLOADS"
                            folderPickerLauncher.launch(container.fileManager.buildInitialFolderHintUri("Download"))
                        }
                    )
                }

                item {
                    FolderPermissionActionCard(
                        title = "Authorize Documents Folder",
                        subtitle = "Automatically index e-books, study PDFs, forms, and office folders.",
                        icon = Icons.Default.Description,
                        accent = ElectricBlue,
                        testTag = "authorize_documents_button",
                        onClick = {
                            pendingCategoryHint = "DOCUMENTS"
                            folderPickerLauncher.launch(container.fileManager.buildInitialFolderHintUri("Documents"))
                        }
                    )
                }

                item {
                    FolderPermissionActionCard(
                        title = "Add Any Custom Folder / SD Card",
                        subtitle = "Pick Telegram, WhatsApp Documents, Work, or external storage directories.",
                        icon = Icons.Default.CreateNewFolder,
                        accent = VioletAccent,
                        testTag = "authorize_custom_folder_button",
                        onClick = {
                            pendingCategoryHint = "CUSTOM"
                            folderPickerLauncher.launch(null)
                        }
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Authorized Folders (${state.authorizedFolders.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedButton(onClick = { homeViewModel.refreshLibrary(forceRestart = true) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rescan", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Rescan Now")
                        }
                    }
                }

                if (state.authorizedFolders.isEmpty()) {
                    item {
                        GlassCard(accentColor = VioletAccent, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "No SAF folders authorized yet",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap Downloads, Documents, or Custom Folder above so LT PDF Reader can automatically discover all your PDFs.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(state.authorizedFolders, key = { it.treeUriString }) { folder ->
                        AuthorizedFolderRow(
                            folder = folder,
                            onReauthorize = {
                                pendingCategoryHint = folder.category
                                folderPickerLauncher.launch(Uri.parse(folder.treeUriString))
                            },
                            onRemove = {
                                homeViewModel.removeAuthorizedFolder(folder.treeUriString)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderPermissionActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    GlassCard(
        accentColor = accent,
        onClick = onClick,
        testTag = testTag,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(Icons.Default.FolderOpen, contentDescription = null, tint = accent)
        }
    }
}

@Composable
private fun AuthorizedFolderRow(
    folder: AuthorizedFolderEntity,
    onReauthorize: () -> Unit,
    onRemove: () -> Unit
) {
    val accent = if (folder.hasAccess) EmeraldSuccess else RoseDanger
    GlassCard(accentColor = accent, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (folder.hasAccess) Icons.Default.FolderOpen else Icons.Default.WarningAmber,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(folder.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (folder.hasAccess) {
                        "${folder.category} • ${folder.pdfCount} PDFs indexed"
                    } else {
                        "Permission revoked — tap key icon to re-authorize"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (folder.hasAccess) MaterialTheme.colorScheme.onSurfaceVariant else RoseDanger
                )
            }
            if (!folder.hasAccess) {
                IconButton(onClick = onReauthorize) {
                    Icon(Icons.Default.LockOpen, contentDescription = "Re-authorize folder", tint = CyanGlow)
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove folder", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
