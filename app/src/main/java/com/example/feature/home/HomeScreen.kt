package com.example.feature.home

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.AppContainer
import com.example.database.DocumentEntity
import com.example.design.FloatingGlassBottomBar
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.VioletAccent

data class SuiteToolItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val route: LtRoute
)

@Composable
fun HomeScreen(
    container: AppContainer,
    viewModel: HomeViewModel,
    darkTheme: Boolean,
    onNavigate: (LtRoute) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Home, 1 = 16 Tools, 2 = Library
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameText by remember { mutableStateOf("") }

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importDocumentUri(uri) { strUri ->
                onNavigate(LtRoute.Reader(strUri))
            }
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    val all16Tools = remember {
        listOf(
            SuiteToolItem("home", "Home", "Suite Overview", Icons.Default.Home, CyanGlow, LtRoute.Home),
            SuiteToolItem("read", "Read PDF", "Viewer, TTS, Search", Icons.AutoMirrored.Filled.MenuBook, CyanGlow, LtRoute.Reader()),
            SuiteToolItem("create", "Create PDF", "Studio & Bangla UTF-8", Icons.Default.AddCircle, ElectricBlue, LtRoute.CreatePdf),
            SuiteToolItem("edit", "Edit PDF", "Markup & Overlays", Icons.Default.Edit, VioletAccent, LtRoute.Editor()),
            SuiteToolItem("scan", "Scan PDF", "Camera & Auto-Crop", Icons.Default.DocumentScanner, CyanGlow, LtRoute.Scanner),
            SuiteToolItem("merge", "Merge PDF", "Combine Multi-PDF", Icons.Default.MergeType, ElectricBlue, LtRoute.MergeSplit("MERGE")),
            SuiteToolItem("split", "Split PDF", "Ranges & Intervals", Icons.Default.CallSplit, VioletAccent, LtRoute.MergeSplit("SPLIT")),
            SuiteToolItem("convert", "Convert PDF", "IMG / DOCX / TXT / HTML", Icons.Default.Transform, EmeraldSuccess, LtRoute.Converter),
            SuiteToolItem("organize", "Organize PDF", "Reorder, Rotate, Crop", Icons.Default.GridView, CyanGlow, LtRoute.Organize()),
            SuiteToolItem("protect", "Protect PDF", "AES, Redact, Verify", Icons.Default.Security, RoseDanger, LtRoute.Security()),
            SuiteToolItem("sign", "Sign PDF", "Draw & PKCS#7 Cert", Icons.Default.Draw, VioletAccent, LtRoute.Signature()),
            SuiteToolItem("compress", "Compress PDF", "Smart Image Optimize", Icons.Default.Compress, EmeraldSuccess, LtRoute.Compressor()),
            SuiteToolItem("ocr", "OCR Tools", "English & Bangla OCR", Icons.Default.TextSnippet, CyanGlow, LtRoute.OcrTools),
            SuiteToolItem("forms", "PDF Forms", "AcroForm Fill & Export", Icons.Default.DynamicForm, ElectricBlue, LtRoute.Forms()),
            SuiteToolItem("compare", "Compare PDF", "Page-by-Page Diff", Icons.AutoMirrored.Filled.CompareArrows, VioletAccent, LtRoute.Compare),
            SuiteToolItem("settings", "Settings", "Glass, Motion, History", Icons.Default.Settings, CyanGlow, LtRoute.Settings)
        )
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                FloatingGlassBottomBar {
                    BottomNavButton(
                        icon = Icons.Default.Home,
                        label = "Home",
                        selected = selectedTab == 0,
                        testTag = "nav_home_tab",
                        onClick = { selectedTab = 0 }
                    )
                    BottomNavButton(
                        icon = Icons.Default.GridView,
                        label = "16 Tools",
                        selected = selectedTab == 1,
                        testTag = "nav_tools_tab",
                        onClick = { selectedTab = 1 }
                    )
                    BottomNavButton(
                        icon = Icons.Default.Folder,
                        label = "Library",
                        selected = selectedTab == 2,
                        testTag = "nav_library_tab",
                        onClick = { selectedTab = 2 }
                    )
                    BottomNavButton(
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        selected = false,
                        testTag = "nav_settings_tab",
                        onClick = { onNavigate(LtRoute.Settings) }
                    )
                }
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Hero Glass Header
                item {
                    GlassCard(
                        elevated = true,
                        accentColor = CyanGlow,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Image(
                                painter = painterResource(id = R.drawable.img_hero_liquid_glass),
                                contentDescription = "Liquid Glass Studio Header",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0x66050B16),
                                                Color(0xD9050B16)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    GlassBadge(text = "OFFLINE • NO LOGIN • 16 TOOLS", color = CyanGlow)
                                    Text(
                                        text = "v1.0",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.75f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "LT PDF Reader",
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = Color.White
                                )
                                Text(
                                    text = "Ultimate All-in-One Liquid Glass PDF Studio",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFCBD5E1)
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    GlassPrimaryButton(
                                        text = "Open PDF",
                                        icon = Icons.Default.FileOpen,
                                        testTag = "hero_open_pdf_button",
                                        onClick = { openPdfLauncher.launch(arrayOf("application/pdf")) }
                                    )
                                    GlassPrimaryButton(
                                        text = "Scan",
                                        icon = Icons.Default.DocumentScanner,
                                        accentColor = VioletAccent,
                                        testTag = "hero_scan_button",
                                        onClick = { onNavigate(LtRoute.Scanner) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Search Bar
                item {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::onSearchQueryChange,
                        placeholder = { Text("Search documents, tools, or recent files...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_search_input")
                    )
                }

                if (selectedTab == 0) {
                    // Quick Actions Row
                    item {
                        Text(
                            text = "Quick Actions",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(all16Tools.drop(1).take(6), key = { it.id }) { tool ->
                                GlassCard(
                                    accentColor = tool.accent,
                                    onClick = {
                                        if (tool.id == "read") {
                                            openPdfLauncher.launch(arrayOf("application/pdf"))
                                        } else {
                                            onNavigate(tool.route)
                                        }
                                    },
                                    testTag = "quick_action_${tool.id}",
                                    modifier = Modifier.width(138.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(tool.accent.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(tool.icon, contentDescription = tool.title, tint = tool.accent)
                                    }
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = tool.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tool.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // All 16 Suite Sections Grid (2 columns inside LazyColumn)
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "All 16 PDF Suite Tools",
                                style = MaterialTheme.typography.titleMedium
                            )
                            TextButton(onClick = { selectedTab = 1 }) {
                                Text("Expand")
                            }
                        }
                    }
                    val filteredTools = all16Tools.filter {
                        state.searchQuery.isBlank() ||
                            it.title.contains(state.searchQuery, ignoreCase = true) ||
                            it.subtitle.contains(state.searchQuery, ignoreCase = true)
                    }
                    items(filteredTools.chunked(2)) { rowTools ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTools.forEach { tool ->
                                ToolGridTile(
                                    tool = tool,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (tool.id == "home") selectedTab = 0
                                        else onNavigate(tool.route)
                                    }
                                )
                            }
                            if (rowTools.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    // Storage Info & Recent Activity
                    item {
                        StorageInfoCard(
                            usedText = Formatter.formatShortFileSize(context, state.storageInfo.usedBytes),
                            freeText = Formatter.formatShortFileSize(context, state.storageInfo.freeDeviceBytes),
                            docCount = state.storageInfo.documentCount
                        )
                    }
                }

                if (selectedTab == 1) {
                    item {
                        Text(
                            text = "16 Complete Workspaces",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    val filteredTools = all16Tools.filter {
                        state.searchQuery.isBlank() ||
                            it.title.contains(state.searchQuery, ignoreCase = true) ||
                            it.subtitle.contains(state.searchQuery, ignoreCase = true)
                    }
                    items(filteredTools.chunked(2)) { rowTools ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTools.forEach { tool ->
                                ToolGridTile(
                                    tool = tool,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (tool.id == "home") selectedTab = 0
                                        else onNavigate(tool.route)
                                    }
                                )
                            }
                            if (rowTools.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }

                // Recent Documents & Library Section (shown on Home + Library tabs)
                if (selectedTab == 0 || selectedTab == 2) {
                    if (state.recentDocuments.isNotEmpty() && selectedTab == 0) {
                        item {
                            Text(
                                text = "Recent Documents",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(state.recentDocuments, key = { it.uriString }) { recent ->
                                    GlassCard(
                                        accentColor = ElectricBlue,
                                        onClick = { onNavigate(LtRoute.Reader(recent.uriString)) },
                                        modifier = Modifier.width(210.dp)
                                    ) {
                                        Text(
                                            text = recent.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Page ${recent.lastPage + 1} of ${recent.totalPages}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CyanGlow
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { recent.progressPercent },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                            color = CyanGlow
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Document Library",
                                style = MaterialTheme.typography.titleMedium
                            )
                            IconButton(
                                onClick = { showNewFolderDialog = true },
                                modifier = Modifier.testTag("create_folder_button")
                            ) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Create folder", tint = CyanGlow)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LibraryFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = state.selectedFilter == filter,
                                    onClick = { viewModel.selectFilter(filter) },
                                    label = { Text(filter.label) }
                                )
                            }
                            if (state.folders.isNotEmpty()) {
                                FilterChip(
                                    selected = state.selectedFolderId == null,
                                    onClick = { viewModel.selectFolder(null) },
                                    label = { Text("All Folders") }
                                )
                                state.folders.forEach { folder ->
                                    FilterChip(
                                        selected = state.selectedFolderId == folder.id,
                                        onClick = { viewModel.selectFolder(folder.id) },
                                        label = { Text(folder.name) }
                                    )
                                }
                            }
                        }
                    }

                    val displayedDocs = when (state.selectedFilter) {
                        LibraryFilter.ALL -> state.documents
                        LibraryFilter.FAVORITES -> state.favorites
                        LibraryFilter.RECENT -> state.documents.take(10)
                        LibraryFilter.TRASH -> state.trashedDocuments
                    }

                    if (displayedDocs.isEmpty()) {
                        item {
                            GlassCard(
                                accentColor = VioletAccent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.img_empty_documents),
                                        contentDescription = "No documents",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(140.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "No documents in ${state.selectedFilter.label}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Open a PDF, scan paper pages, or create a document from the studio.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    GlassPrimaryButton(
                                        text = "Import PDF",
                                        icon = Icons.Default.FileOpen,
                                        onClick = { openPdfLauncher.launch(arrayOf("application/pdf")) }
                                    )
                                }
                            }
                        }
                    } else {
                        items(displayedDocs, key = { it.id }) { doc ->
                            DocumentRowCard(
                                doc = doc,
                                isTrash = state.selectedFilter == LibraryFilter.TRASH,
                                formattedSize = Formatter.formatShortFileSize(context, doc.fileSizeBytes),
                                onOpen = { onNavigate(LtRoute.Reader(doc.uriString)) },
                                onToggleFav = { viewModel.toggleFavorite(doc) },
                                onShare = {
                                    container.fileManager.sharePdf(Uri.parse(doc.uriString), doc.displayName)
                                },
                                onRename = {
                                    renameTarget = doc
                                    renameText = doc.displayName
                                },
                                onMoveToTrash = { viewModel.moveToTrash(doc.id) },
                                onRestore = { viewModel.restoreFromTrash(doc.id) },
                                onDeleteForever = { viewModel.deletePermanently(doc) }
                            )
                        }
                    }

                    // Recent Activity Log
                    if (state.history.isNotEmpty()) {
                        item {
                            Text(
                                text = "Recent Activity",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        items(state.history.take(5), key = { it.id }) { h ->
                            GlassCard(accentColor = EmeraldSuccess, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${h.operationType} • ${h.outputName}",
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = h.details.ifBlank { h.inputSummary },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    GlassBadge(
                                        text = h.status,
                                        color = if (h.status == "SUCCESS") EmeraldSuccess else RoseDanger
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("New name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameDocument(doc.id, renameText)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BottomNavButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val tint = if (selected) CyanGlow else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(16.dp))
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun ToolGridTile(
    tool: SuiteToolItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassCard(
        accentColor = tool.accent,
        onClick = onClick,
        testTag = "tool_tile_${tool.id}",
        contentPadding = PaddingValues(14.dp),
        modifier = modifier
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tool.accent.copy(alpha = 0.16f))
                    .border(1.dp, tool.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(tool.icon, contentDescription = tool.title, tint = tool.accent, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tool.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun StorageInfoCard(
    usedText: String,
    freeText: String,
    docCount: Int
) {
    GlassCard(accentColor = ElectricBlue, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Offline Vault Storage", style = MaterialTheme.typography.titleSmall)
                Text(
                    "$docCount local vault files • $usedText used • $freeText free on device",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            GlassBadge(text = "100% LOCAL", color = EmeraldSuccess)
        }
    }
}

@Composable
private fun DocumentRowCard(
    doc: DocumentEntity,
    isTrash: Boolean,
    formattedSize: String,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    GlassCard(
        accentColor = if (doc.isFavorite) VioletAccent else CyanGlow,
        onClick = if (isTrash) null else onOpen,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(CyanGlow.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Description, contentDescription = null, tint = CyanGlow)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${doc.pageCount} pages • $formattedSize",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isTrash) {
                IconButton(onClick = onRestore) {
                    Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore", tint = EmeraldSuccess)
                }
                IconButton(onClick = onDeleteForever) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete permanently", tint = RoseDanger)
                }
            } else {
                IconButton(onClick = onToggleFav) {
                    Icon(
                        imageVector = if (doc.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (doc.isFavorite) RoseDanger else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Default.Share, null) },
                            onClick = { menuOpen = false; onShare() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menuOpen = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Trash") },
                            leadingIcon = { Icon(Icons.Default.DeleteOutline, null) },
                            onClick = { menuOpen = false; onMoveToTrash() }
                        )
                    }
                }
            }
        }
    }
}
