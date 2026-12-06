package com.example.feature.home

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.AppContainer
import com.example.database.DocumentEntity
import com.example.design.FloatingGlassBottomBar
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.LiquidGlassBackground
import com.example.feature.library.librarySectionItems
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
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

    val addSafFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            viewModel.authorizeFolder(treeUri)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
                item(key = "hero_header") {
                    HeroHeaderCard(
                        totalPdfs = state.totalPdfCount,
                        onOpenPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                        onScan = { onNavigate(LtRoute.Scanner) },
                        onFolders = { onNavigate(LtRoute.FolderSetup) }
                    )
                }

                item(key = "search_bar") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::onSearchQueryChange,
                        placeholder = { Text("Search PDFs, folders, or tools...") },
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
                    item(key = "quick_actions") {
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

                    item(key = "tools_header_home") {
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
                            if (rowTools.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                    }

                    item(key = "storage_info") {
                        StorageInfoCard(
                            usedText = Formatter.formatShortFileSize(context, state.storageInfo.usedBytes),
                            freeText = Formatter.formatShortFileSize(context, state.storageInfo.freeDeviceBytes),
                            docCount = state.storageInfo.documentCount
                        )
                    }
                }

                if (selectedTab == 1) {
                    item(key = "tools_header_full") {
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

                if (selectedTab == 0 || selectedTab == 2) {
                    if (state.recentDocuments.isNotEmpty() && selectedTab == 0) {
                        item(key = "recent_docs_row") {
                            Text(
                                text = "Continue Reading",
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

                    librarySectionItems(
                        state = state,
                        container = container,
                        onOpenDocument = { uri -> onNavigate(LtRoute.Reader(uri)) },
                        onRefreshScan = { viewModel.refreshLibrary(forceRestart = true) },
                        onAddSafFolder = { addSafFolderLauncher.launch(null) },
                        onManageFolders = { onNavigate(LtRoute.FolderSetup) },
                        onCreateVirtualFolder = { showNewFolderDialog = true },
                        onSelectFilter = viewModel::selectFilter,
                        onSelectSort = viewModel::setSortOrder,
                        onToggleViewMode = viewModel::toggleViewMode,
                        onSelectAuthorizedFolder = viewModel::selectAuthorizedFolder,
                        onSelectVirtualFolder = viewModel::selectFolder,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onRename = { doc ->
                            renameTarget = doc
                            renameText = doc.displayName
                        },
                        onMoveToTrash = viewModel::moveToTrash,
                        onRestore = viewModel::restoreFromTrash,
                        onDeleteForever = viewModel::deletePermanently,
                        onOpenSinglePdf = { openPdfLauncher.launch(arrayOf("application/pdf")) }
                    )

                    if (state.history.isNotEmpty()) {
                        item(key = "recent_activity_header") {
                            Text(
                                text = "Recent Activity",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        items(state.history.take(5), key = { "hist_${it.id}" }) { h ->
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
            title = { Text("New Library Tag") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Tag / collection name") },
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
private fun HeroHeaderCard(
    totalPdfs: Int,
    onOpenPdf: () -> Unit,
    onScan: () -> Unit,
    onFolders: () -> Unit
) {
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
                    .height(184.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(184.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x66050B16), Color(0xD9050B16))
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
                    GlassBadge(text = "AUTO-DISCOVERY • $totalPdfs PDFs", color = CyanGlow)
                    Text(
                        text = "v1.0",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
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
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassPrimaryButton(
                        text = "Open PDF",
                        icon = Icons.Default.FileOpen,
                        testTag = "hero_open_pdf_button",
                        onClick = onOpenPdf
                    )
                    GlassPrimaryButton(
                        text = "Scan",
                        icon = Icons.Default.DocumentScanner,
                        accentColor = VioletAccent,
                        testTag = "hero_scan_button",
                        onClick = onScan
                    )
                    OutlinedButton(
                        onClick = onFolders,
                        modifier = Modifier.testTag("hero_folders_button")
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Folders", tint = CyanGlow)
                    }
                }
            }
        }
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
