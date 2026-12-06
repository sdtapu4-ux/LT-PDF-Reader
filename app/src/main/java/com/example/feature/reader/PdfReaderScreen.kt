package com.example.feature.reader

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Attachment
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.AppContainer
import com.example.datastore.ReaderThemeMode
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.PdfHyperlinkItem
import com.example.pdfengine.PdfSearchHit
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NightReaderBg
import com.example.ui.theme.SepiaPaper
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    initialUriString: String?,
    container: AppContainer,
    viewModel: PdfReaderViewModel,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showSearchBar by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showTextSheet by remember { mutableStateOf(false) }
    var showPropertiesDialog by remember { mutableStateOf(false) }
    var showThumbnailsStrip by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    var externalUrlConfirm by remember { mutableStateOf<String?>(null) }
    var passwordInput by remember { mutableStateOf("") }
    var newBookmarkTitle by remember { mutableStateOf("") }
    var isSpeaking by remember { mutableStateOf(false) }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
            }
        }
        tts = engine
        onDispose {
            engine.stop()
            engine.shutdown()
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.openUri(it) }
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && state.workingFile == null && !state.needsPassword) {
            viewModel.openUri(Uri.parse(initialUriString))
        }
    }

    LaunchedEffect(state.statusBanner) {
        state.statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    val readerBgColor = when (state.themeMode) {
        ReaderThemeMode.DAY -> Color(0xFFE2E8F0)
        ReaderThemeMode.NIGHT -> NightReaderBg
        ReaderThemeMode.SEPIA -> SepiaPaper
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = if (state.workingFile != null) readerBgColor else Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                if (!state.fullScreen) {
                    Column {
                        GlassTopBar(
                            title = state.displayName,
                            subtitle = if (state.pageCount > 0) "Page ${state.currentPage + 1} / ${state.pageCount}" else "PDF Reader",
                            onBack = onBack,
                            actions = {
                                IconButton(onClick = { openLauncher.launch(arrayOf("application/pdf")) }) {
                                    Icon(Icons.Default.FileOpen, contentDescription = "Open PDF")
                                }
                                if (state.workingFile != null) {
                                    IconButton(
                                        onClick = { showSearchBar = !showSearchBar },
                                        modifier = Modifier.testTag("reader_search_button")
                                    ) {
                                        Icon(Icons.Default.Search, contentDescription = "Search inside PDF")
                                    }
                                    IconButton(
                                        onClick = {
                                            if (isSpeaking) {
                                                tts?.stop()
                                                isSpeaking = false
                                            } else {
                                                scope.launch {
                                                    val file = state.workingFile ?: return@launch
                                                    val text = container.inspectorEngine.extractPageText(file, state.currentPage)
                                                    if (text.isNotBlank()) {
                                                        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lt_tts")
                                                        isSpeaking = true
                                                    } else {
                                                        snackbarHostState.showSnackbar("No readable text on this page.")
                                                    }
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            if (isSpeaking) Icons.Default.Stop else Icons.Default.RecordVoiceOver,
                                            contentDescription = "Read aloud",
                                            tint = if (isSpeaking) CyanGlow else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Box {
                                        IconButton(onClick = { showViewMenu = true }) {
                                            Icon(Icons.Default.Info, contentDescription = "Reader tools")
                                        }
                                        DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                                            DropdownMenuItem(
                                                text = { Text("Table of Contents") },
                                                leadingIcon = { Icon(Icons.Default.FormatListBulleted, null) },
                                                onClick = { showViewMenu = false; showTocSheet = true }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Bookmarks (${state.bookmarks.size})") },
                                                leadingIcon = { Icon(Icons.Default.Bookmark, null) },
                                                onClick = { showViewMenu = false; showBookmarksSheet = true }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Extract / Copy Page Text") },
                                                leadingIcon = { Icon(Icons.Default.TextFields, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    viewModel.loadCurrentPageText()
                                                    showTextSheet = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Document Properties") },
                                                leadingIcon = { Icon(Icons.Default.Info, null) },
                                                onClick = { showViewMenu = false; showPropertiesDialog = true }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Edit / Annotate") },
                                                leadingIcon = { Icon(Icons.Default.Edit, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    onNavigate(LtRoute.Editor(state.documentEntity?.uriString))
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Organize Pages") },
                                                leadingIcon = { Icon(Icons.Default.GridView, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    onNavigate(LtRoute.Organize(state.documentEntity?.uriString))
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Compress PDF") },
                                                leadingIcon = { Icon(Icons.Default.Compress, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    onNavigate(LtRoute.Compressor(state.documentEntity?.uriString))
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Security & Redact") },
                                                leadingIcon = { Icon(Icons.Default.Security, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    onNavigate(LtRoute.Security(state.documentEntity?.uriString))
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Print PDF") },
                                                leadingIcon = { Icon(Icons.Default.Print, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    state.workingFile?.let {
                                                        container.fileManager.printPdf(context, it, state.displayName)
                                                    }
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Share PDF") },
                                                leadingIcon = { Icon(Icons.Default.Share, null) },
                                                onClick = {
                                                    showViewMenu = false
                                                    state.workingFile?.let {
                                                        container.fileManager.sharePdf(Uri.fromFile(it), state.displayName)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        )
                        if (showSearchBar && state.workingFile != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = state.searchQuery,
                                    onValueChange = viewModel::search,
                                    placeholder = { Text("Search text in PDF...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                if (state.searchHits.isNotEmpty()) {
                                    TextButton(onClick = viewModel::nextSearchHit) {
                                        Text("${state.activeSearchHitIndex + 1}/${state.searchHits.size} Next")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                if (state.workingFile != null && !state.fullScreen) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f))
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (showThumbnailsStrip && state.pageCount > 0) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                            ) {
                                items(state.pageCount) { pIdx ->
                                    var thumb by remember(pIdx, state.workingFile) { mutableStateOf<Bitmap?>(null) }
                                    LaunchedEffect(pIdx, state.workingFile) {
                                        thumb = viewModel.renderThumbnail(pIdx)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .width(56.dp)
                                            .height(74.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(
                                                if (pIdx == state.currentPage) 2.dp else 1.dp,
                                                if (pIdx == state.currentPage) CyanGlow else Color.Gray.copy(alpha = 0.4f),
                                                RoundedCornerShape(8.dp)
                                            )
                                            .clickable { viewModel.onPageChanged(pIdx) },
                                        contentAlignment = Alignment.BottomCenter
                                    ) {
                                        thumb?.let {
                                            Image(
                                                bitmap = it.asImageBitmap(),
                                                contentDescription = "Page ${pIdx + 1}",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Text(
                                            text = "${pIdx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            modifier = Modifier
                                                .background(Color(0xAA000000))
                                                .padding(horizontal = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (state.pageCount > 1) {
                            Slider(
                                value = state.currentPage.toFloat(),
                                onValueChange = { viewModel.onPageChanged(it.toInt()) },
                                valueRange = 0f..(state.pageCount - 1).toFloat(),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { showThumbnailsStrip = !showThumbnailsStrip }) {
                                Icon(Icons.Default.GridView, contentDescription = "Thumbnails")
                            }
                            IconButton(onClick = {
                                val nextMode = when (state.themeMode) {
                                    ReaderThemeMode.DAY -> ReaderThemeMode.NIGHT
                                    ReaderThemeMode.NIGHT -> ReaderThemeMode.SEPIA
                                    ReaderThemeMode.SEPIA -> ReaderThemeMode.DAY
                                }
                                viewModel.setThemeMode(nextMode)
                            }) {
                                Icon(Icons.Default.DarkMode, contentDescription = "Cycle Day/Night/Sepia")
                            }
                            IconButton(onClick = viewModel::rotatePages90) {
                                Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90 degrees")
                            }
                            IconButton(onClick = { showBookmarksSheet = true }) {
                                Icon(Icons.Default.BookmarkAdd, contentDescription = "Bookmark page")
                            }
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val modes = ReaderLayoutMode.entries
                                    val next = modes[(modes.indexOf(state.layoutMode) + 1) % modes.size]
                                    viewModel.setLayoutMode(next)
                                },
                                label = { Text(state.layoutMode.label) }
                            )
                            IconButton(onClick = viewModel::toggleFullScreen) {
                                Icon(Icons.Default.Fullscreen, contentDescription = "Fullscreen")
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when {
                    state.isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = CyanGlow)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Rendering PDF pages...")
                            }
                        }
                    }
                    state.workingFile == null && !state.needsPassword -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            GlassCard(accentColor = CyanGlow, elevated = true) {
                                Text("No PDF Open", style = MaterialTheme.typography.titleLarge)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    state.errorMessage ?: "Choose a PDF document using Android Storage Access Framework to read, search, bookmark, and listen with TTS.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                GlassPrimaryButton(
                                    text = "Select PDF Document",
                                    icon = Icons.Default.FileOpen,
                                    testTag = "reader_select_pdf_button",
                                    onClick = { openLauncher.launch(arrayOf("application/pdf")) }
                                )
                            }
                        }
                    }
                    state.pageCount > 0 -> {
                        PdfPagesViewport(
                            state = state,
                            viewModel = viewModel,
                            onLinkTap = { link ->
                                when {
                                    link.targetPage != null -> viewModel.onPageChanged(link.targetPage)
                                    link.externalUri != null -> externalUrlConfirm = link.externalUri
                                }
                            }
                        )
                        if (state.fullScreen) {
                            IconButton(
                                onClick = viewModel::toggleFullScreen,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(16.dp)
                                    .background(Color(0x99000000), RoundedCornerShape(50))
                            ) {
                                Icon(Icons.Default.FullscreenExit, contentDescription = "Exit fullscreen", tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.needsPassword) {
        AlertDialog(
            onDismissRequest = { onBack() },
            title = { Text("Password Required") },
            text = {
                Column {
                    Text("This PDF is encrypted. Enter its authorized password to open it.")
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("PDF Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    state.passwordError?.let {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.submitPassword(passwordInput) }) {
                    Text("Unlock")
                }
            },
            dismissButton = {
                TextButton(onClick = onBack) { Text("Cancel") }
            }
        )
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Bookmarks", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newBookmarkTitle,
                        onValueChange = { newBookmarkTitle = it },
                        placeholder = { Text("Bookmark title for Page ${state.currentPage + 1}") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    GlassPrimaryButton(
                        text = "Add",
                        onClick = {
                            viewModel.addBookmark(newBookmarkTitle)
                            newBookmarkTitle = ""
                        }
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (state.bookmarks.isEmpty()) {
                    Text("No bookmarks saved yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    state.bookmarks.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.onPageChanged(bm.pageIndex)
                                    showBookmarksSheet = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Bookmark, null, tint = CyanGlow)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.title, style = MaterialTheme.typography.titleSmall)
                                Text("Page ${bm.pageIndex + 1}", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { viewModel.removeBookmark(bm.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete bookmark")
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showTocSheet) {
        ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text("Table of Contents", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(10.dp))
                if (state.tocEntries.isEmpty()) {
                    Text("This PDF does not contain embedded outline headings.")
                } else {
                    state.tocEntries.forEach { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.onPageChanged(entry.pageIndex)
                                    showTocSheet = false
                                }
                                .padding(start = (entry.level * 14).dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(entry.title, modifier = Modifier.weight(1f))
                            Text("p.${entry.pageIndex + 1}", color = CyanGlow)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showTextSheet) {
        ModalBottomSheet(onDismissRequest = { showTextSheet = false }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Page ${state.currentPage + 1} Text", style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = {
                        clipboard.setText(AnnotatedString(state.extractedPageText))
                        scope.launch { snackbarHostState.showSnackbar("Copied page text to clipboard.") }
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy text", tint = CyanGlow)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = state.extractedPageText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .verticalScroll(rememberScrollState())
                )
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showPropertiesDialog) {
        val meta = state.metadata
        AlertDialog(
            onDismissRequest = { showPropertiesDialog = false },
            title = { Text("Document Properties") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("File: ${state.displayName}")
                    Text("Pages: ${state.pageCount}")
                    meta?.let { m ->
                        Text("Size: ${Formatter.formatShortFileSize(context, m.fileSizeBytes)}")
                        Text("PDF Version: ${m.pdfVersion}")
                        Text("Encrypted: ${if (m.isEncrypted) "Yes" else "No"}")
                        Text("Permissions: Print=${m.canPrint}, Copy=${m.canCopy}, Modify=${m.canModify}")
                        if (m.title.isNotBlank()) Text("Title: ${m.title}")
                        if (m.author.isNotBlank()) Text("Author: ${m.author}")
                        if (m.creator.isNotBlank()) Text("Creator: ${m.creator}")
                        if (m.attachmentNames.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Embedded Attachments:", style = MaterialTheme.typography.titleSmall)
                            m.attachmentNames.forEach { attName ->
                                TextButton(onClick = {
                                    viewModel.exportAttachment(attName) { msg ->
                                        scope.launch { snackbarHostState.showSnackbar(msg) }
                                    }
                                }) {
                                    Icon(Icons.Default.Attachment, null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Extract $attName")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPropertiesDialog = false }) { Text("Close") }
            }
        )
    }

    externalUrlConfirm?.let { url ->
        AlertDialog(
            onDismissRequest = { externalUrlConfirm = null },
            title = { Text("Open External Link?") },
            text = { Text(url) },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    }
                    externalUrlConfirm = null
                }) { Text("Open") }
            },
            dismissButton = {
                TextButton(onClick = { externalUrlConfirm = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PdfPagesViewport(
    state: PdfReaderUiState,
    viewModel: PdfReaderViewModel,
    onLinkTap: (PdfHyperlinkItem) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 3.5f)
        scale = nextScale
        offset = if (nextScale <= 1.01f) Offset.Zero else offset + panChange
        viewModel.updateZoom(nextScale)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.2f
                        }
                        viewModel.updateZoom(scale)
                    }
                )
            }
            .transformable(state = transformState, lockRotationOnZoomPan = true)
    ) {
        val density = LocalDensity.current
        val targetWidthPx = with(density) { maxWidth.toPx().toInt().coerceIn(480, 1800) }

        val zoomModifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = offset.x
            translationY = offset.y
        }

        when (state.layoutMode) {
            ReaderLayoutMode.CONTINUOUS_VERTICAL -> {
                val listState = rememberLazyListState()
                LaunchedEffect(state.currentPage) {
                    if (listState.firstVisibleItemIndex != state.currentPage) {
                        listState.scrollToItem(state.currentPage)
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier),
                    contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.pageCount) { pageIdx ->
                        PdfPageTile(
                            pageIndex = pageIdx,
                            targetWidthPx = targetWidthPx,
                            themeMode = state.themeMode,
                            rotation = state.rotationDegrees,
                            searchHits = state.searchHits.filter { it.pageIndex == pageIdx },
                            links = state.pageLinks[pageIdx].orEmpty(),
                            viewModel = viewModel,
                            onLinkTap = onLinkTap
                        )
                    }
                }
            }
            ReaderLayoutMode.SINGLE_PAGE -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PdfPageTile(
                        pageIndex = state.currentPage,
                        targetWidthPx = targetWidthPx,
                        themeMode = state.themeMode,
                        rotation = state.rotationDegrees,
                        searchHits = state.searchHits.filter { it.pageIndex == state.currentPage },
                        links = state.pageLinks[state.currentPage].orEmpty(),
                        viewModel = viewModel,
                        onLinkTap = onLinkTap
                    )
                }
            }
            ReaderLayoutMode.DOUBLE_PAGE -> {
                val leftIdx = (state.currentPage / 2) * 2
                val rightIdx = leftIdx + 1
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        PdfPageTile(
                            pageIndex = leftIdx,
                            targetWidthPx = targetWidthPx / 2,
                            themeMode = state.themeMode,
                            rotation = state.rotationDegrees,
                            searchHits = state.searchHits.filter { it.pageIndex == leftIdx },
                            links = state.pageLinks[leftIdx].orEmpty(),
                            viewModel = viewModel,
                            onLinkTap = onLinkTap
                        )
                    }
                    if (rightIdx < state.pageCount) {
                        Box(modifier = Modifier.weight(1f)) {
                            PdfPageTile(
                                pageIndex = rightIdx,
                                targetWidthPx = targetWidthPx / 2,
                                themeMode = state.themeMode,
                                rotation = state.rotationDegrees,
                                searchHits = state.searchHits.filter { it.pageIndex == rightIdx },
                                links = state.pageLinks[rightIdx].orEmpty(),
                                viewModel = viewModel,
                                onLinkTap = onLinkTap
                            )
                        }
                    }
                }
            }
            ReaderLayoutMode.HORIZONTAL_SWIPE -> {
                val pagerState = rememberPagerState(
                    initialPage = state.currentPage,
                    pageCount = { state.pageCount }
                )
                LaunchedEffect(pagerState.currentPage) {
                    viewModel.onPageChanged(pagerState.currentPage)
                }
                LaunchedEffect(state.currentPage) {
                    if (pagerState.currentPage != state.currentPage) {
                        pagerState.scrollToPage(state.currentPage)
                    }
                }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(zoomModifier)
                ) { pageIdx ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PdfPageTile(
                            pageIndex = pageIdx,
                            targetWidthPx = targetWidthPx,
                            themeMode = state.themeMode,
                            rotation = state.rotationDegrees,
                            searchHits = state.searchHits.filter { it.pageIndex == pageIdx },
                            links = state.pageLinks[pageIdx].orEmpty(),
                            viewModel = viewModel,
                            onLinkTap = onLinkTap
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageTile(
    pageIndex: Int,
    targetWidthPx: Int,
    themeMode: ReaderThemeMode,
    rotation: Int,
    searchHits: List<PdfSearchHit>,
    links: List<PdfHyperlinkItem>,
    viewModel: PdfReaderViewModel,
    onLinkTap: (PdfHyperlinkItem) -> Unit
) {
    var bitmap by remember(pageIndex, themeMode, rotation, targetWidthPx) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(pageIndex, themeMode, rotation, targetWidthPx) {
        bitmap = viewModel.renderPage(pageIndex, targetWidthPx)
    }

    val bmp = bitmap
    if (bmp == null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.707f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = CyanGlow, modifier = Modifier.size(28.dp))
        }
    } else {
        val ratio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(6.dp))
                .pointerInput(links) {
                    if (links.isNotEmpty()) {
                        detectTapGestures { tapOffset ->
                            val nx = tapOffset.x / size.width.toFloat()
                            val ny = tapOffset.y / size.height.toFloat()
                            links.firstOrNull {
                                nx in it.leftNorm..it.rightNorm && ny in it.topNorm..it.bottomNorm
                            }?.let(onLinkTap)
                        }
                    }
                }
        ) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "PDF Page ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            if (searchHits.isNotEmpty() || links.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (hit in searchHits) {
                        val l = hit.leftNorm * size.width
                        val t = hit.topNorm * size.height
                        val w = ((hit.rightNorm - hit.leftNorm) * size.width).coerceAtLeast(16f)
                        val h = ((hit.bottomNorm - hit.topNorm) * size.height).coerceAtLeast(12f)
                        drawRect(
                            color = Color(0x66FFEB3B),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                    }
                    for (link in links) {
                        val l = link.leftNorm * size.width
                        val t = link.topNorm * size.height
                        val w = ((link.rightNorm - link.leftNorm) * size.width).coerceAtLeast(10f)
                        val h = ((link.bottomNorm - link.topNorm) * size.height).coerceAtLeast(10f)
                        drawRect(
                            color = CyanGlow.copy(alpha = 0.25f),
                            topLeft = Offset(l, t),
                            size = Size(w, h)
                        )
                    }
                }
            }
        }
    }
}
