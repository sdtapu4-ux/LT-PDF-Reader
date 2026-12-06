package com.example.feature.library

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AppContainer
import com.example.database.DocumentEntity
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.discovery.LibraryFilter
import com.example.discovery.LibrarySortOrder
import com.example.discovery.LibraryViewMode
import com.example.feature.home.HomeUiState
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.VioletAccent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun LazyListScope.librarySectionItems(
    state: HomeUiState,
    container: AppContainer,
    onOpenDocument: (String) -> Unit,
    onRefreshScan: () -> Unit,
    onAddSafFolder: () -> Unit,
    onManageFolders: () -> Unit,
    onCreateVirtualFolder: () -> Unit,
    onSelectFilter: (LibraryFilter) -> Unit,
    onSelectSort: (LibrarySortOrder) -> Unit,
    onToggleViewMode: () -> Unit,
    onSelectAuthorizedFolder: (String?) -> Unit,
    onSelectVirtualFolder: (Long?) -> Unit,
    onToggleFavorite: (DocumentEntity) -> Unit,
    onRename: (DocumentEntity) -> Unit,
    onMoveToTrash: (Long) -> Unit,
    onRestore: (Long) -> Unit,
    onDeleteForever: (DocumentEntity) -> Unit,
    onOpenSinglePdf: () -> Unit
) {
    item(key = "library_header") {
        var sortMenuOpen by remember { mutableStateOf(false) }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Document Library",
                        style = MaterialTheme.typography.titleMedium
                    )
                    GlassBadge(
                        text = "${state.totalPdfCount} PDFs",
                        color = CyanGlow
                    )
                }
                val folderCount = state.authorizedFolders.count { it.hasAccess }
                Text(
                    text = if (folderCount > 0) {
                        "$folderCount authorized folder${if (folderCount == 1) "" else "s"} synced"
                    } else {
                        "Tap Add Folder to auto-discover all device PDFs"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefreshScan,
                    modifier = Modifier.testTag("library_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh PDF library",
                        tint = CyanGlow
                    )
                }
                Box {
                    IconButton(
                        onClick = { sortMenuOpen = true },
                        modifier = Modifier.testTag("library_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort PDFs",
                            tint = ElectricBlue
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false }
                    ) {
                        LibrarySortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (state.sortOrder == order) "✓ ${order.label}" else order.label
                                    )
                                },
                                onClick = {
                                    sortMenuOpen = false
                                    onSelectSort(order)
                                }
                            )
                        }
                    }
                }
                IconButton(
                    onClick = onToggleViewMode,
                    modifier = Modifier.testTag("library_view_mode_button")
                ) {
                    Icon(
                        imageVector = if (state.viewMode == LibraryViewMode.LIST) {
                            Icons.Default.GridView
                        } else {
                            Icons.AutoMirrored.Filled.ViewList
                        },
                        contentDescription = "Toggle Grid or List View",
                        tint = VioletAccent
                    )
                }
                IconButton(
                    onClick = onAddSafFolder,
                    modifier = Modifier.testTag("library_add_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.CreateNewFolder,
                        contentDescription = "Add SAF Folder",
                        tint = EmeraldSuccess
                    )
                }
            }
        }
    }

    if (state.scanProgress.isScanning) {
        item(key = "library_scan_progress") {
            GlassCard(accentColor = CyanGlow, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Scanning: ${state.scanProgress.currentFolderName}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    GlassBadge(
                        text = "${state.scanProgress.pdfsDiscovered} found",
                        color = EmeraldSuccess
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { state.scanProgress.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = CyanGlow
                )
            }
        }
    }

    val revoked = state.authorizedFolders.filter { !it.hasAccess }
    if (revoked.isNotEmpty()) {
        item(key = "library_revoked_banner") {
            GlassCard(accentColor = RoseDanger, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = RoseDanger
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${revoked.size} Folder Permission Revoked",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = revoked.joinToString { it.displayName },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = onManageFolders) {
                        Text("Fix")
                    }
                }
            }
        }
    }

    item(key = "library_filters") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.selectedFilter == filter,
                        onClick = { onSelectFilter(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }

            if (state.authorizedFolders.isNotEmpty() || state.folders.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.authorizedFolders.forEach { auth ->
                        FilterChip(
                            selected = state.selectedAuthorizedFolderUri == auth.treeUriString,
                            onClick = { onSelectAuthorizedFolder(auth.treeUriString) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("${auth.displayName} (${auth.pdfCount})") }
                        )
                    }
                    state.folders.forEach { folder ->
                        FilterChip(
                            selected = state.selectedFolderId == folder.id,
                            onClick = {
                                onSelectVirtualFolder(
                                    if (state.selectedFolderId == folder.id) null else folder.id
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(folder.name) }
                        )
                    }
                    TextButton(onClick = onManageFolders) {
                        Text("Manage Folders")
                    }
                    TextButton(onClick = onCreateVirtualFolder) {
                        Text("+ Tag")
                    }
                }
            }
        }
    }

    if (state.documents.isEmpty()) {
        item(key = "library_empty_state") {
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
                        text = if (state.searchQuery.isNotBlank()) {
                            "No PDFs match \"${state.searchQuery}\""
                        } else {
                            "No PDFs in ${state.selectedFilter.label}"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Add your Downloads, Documents, or any custom folder once to automatically index all PDFs and subfolders.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassPrimaryButton(
                            text = "Add Folder",
                            icon = Icons.Default.CreateNewFolder,
                            testTag = "empty_state_add_folder_button",
                            onClick = onAddSafFolder
                        )
                        OutlinedButton(onClick = onOpenSinglePdf) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open PDF")
                        }
                    }
                }
            }
        }
    } else if (state.viewMode == LibraryViewMode.GRID) {
        items(state.documents.chunked(2), key = { row -> row.joinToString("_") { it.id.toString() } }) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { doc ->
                    LibraryDocumentGridCard(
                        doc = doc,
                        container = container,
                        isTrash = state.selectedFilter == LibraryFilter.TRASH,
                        modifier = Modifier.weight(1f),
                        onOpen = { onOpenDocument(doc.uriString) },
                        onToggleFav = { onToggleFavorite(doc) },
                        onShare = { container.fileManager.sharePdf(Uri.parse(doc.uriString), doc.displayName) },
                        onRename = { onRename(doc) },
                        onMoveToTrash = { onMoveToTrash(doc.id) },
                        onRestore = { onRestore(doc.id) },
                        onDeleteForever = { onDeleteForever(doc) }
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    } else {
        items(state.documents, key = { it.id }) { doc ->
            LibraryDocumentListCard(
                doc = doc,
                container = container,
                isTrash = state.selectedFilter == LibraryFilter.TRASH,
                onOpen = { onOpenDocument(doc.uriString) },
                onToggleFav = { onToggleFavorite(doc) },
                onShare = { container.fileManager.sharePdf(Uri.parse(doc.uriString), doc.displayName) },
                onRename = { onRename(doc) },
                onMoveToTrash = { onMoveToTrash(doc.id) },
                onRestore = { onRestore(doc.id) },
                onDeleteForever = { onDeleteForever(doc) }
            )
        }
    }
}

@Composable
private fun PdfThumbnailBox(
    doc: DocumentEntity,
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    var thumbBitmap by remember(doc.uriString, doc.thumbnailPath) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(doc.uriString, doc.modifiedAt, doc.thumbnailPath) {
        if (!doc.isCorrupted) {
            thumbBitmap = container.thumbnailManager.getOrCreateThumbnail(
                uriString = doc.uriString,
                cachedPath = doc.thumbnailPath,
                knownPageCount = doc.pageCount
            )
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (doc.isCorrupted) RoseDanger.copy(alpha = 0.14f)
                else CyanGlow.copy(alpha = 0.12f)
            )
            .border(
                1.dp,
                if (doc.isCorrupted) RoseDanger.copy(alpha = 0.35f)
                else CyanGlow.copy(alpha = 0.25f),
                RoundedCornerShape(10.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        val bmp = thumbBitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "${doc.displayName} thumbnail",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = if (doc.isCorrupted) Icons.Default.BrokenImage else Icons.Default.Description,
                contentDescription = null,
                tint = if (doc.isCorrupted) RoseDanger else CyanGlow
            )
        }
    }
}

@Composable
private fun LibraryDocumentListCard(
    doc: DocumentEntity,
    container: AppContainer,
    isTrash: Boolean,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val context = LocalContext.current
    val formattedSize = remember(doc.fileSizeBytes) {
        Formatter.formatShortFileSize(context, doc.fileSizeBytes)
    }
    val formattedDate = remember(doc.modifiedAt) {
        formatShortDate(doc.modifiedAt)
    }
    var menuOpen by remember { mutableStateOf(false) }

    GlassCard(
        accentColor = if (doc.isFavorite) VioletAccent else CyanGlow,
        onClick = if (isTrash) null else onOpen,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("doc_item_${doc.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PdfThumbnailBox(
                doc = doc,
                container = container,
                modifier = Modifier.size(width = 48.dp, height = 62.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val pageText = when {
                    doc.isCorrupted -> "Corrupted PDF"
                    doc.pageCount > 0 -> "${doc.pageCount} pages"
                    else -> "PDF"
                }
                Text(
                    text = "$pageText • $formattedSize • $formattedDate",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (doc.isCorrupted) RoseDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                GlassBadge(
                    text = doc.folderName.ifBlank { "Device" },
                    color = ElectricBlue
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

@Composable
private fun LibraryDocumentGridCard(
    doc: DocumentEntity,
    container: AppContainer,
    isTrash: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onToggleFav: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMoveToTrash: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val context = LocalContext.current
    val formattedSize = remember(doc.fileSizeBytes) {
        Formatter.formatShortFileSize(context, doc.fileSizeBytes)
    }
    var menuOpen by remember { mutableStateOf(false) }

    GlassCard(
        accentColor = if (doc.isFavorite) VioletAccent else CyanGlow,
        onClick = if (isTrash) null else onOpen,
        contentPadding = PaddingValues(10.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                PdfThumbnailBox(
                    doc = doc,
                    container = container,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(118.dp)
                )
                if (!isTrash) {
                    IconButton(
                        onClick = onToggleFav,
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Icon(
                            imageVector = if (doc.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (doc.isFavorite) RoseDanger else Color.White
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = doc.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${if (doc.pageCount > 0) "${doc.pageCount}p • " else ""}$formattedSize",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = doc.folderName.ifBlank { "Device" },
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanGlow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isTrash) {
                    IconButton(onClick = onRestore, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.RestoreFromTrash, contentDescription = "Restore", tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDeleteForever, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete permanently", tint = RoseDanger, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options", modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Share") }, onClick = { menuOpen = false; onShare() })
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                            DropdownMenuItem(text = { Text("Move to Trash") }, onClick = { menuOpen = false; onMoveToTrash() })
                        }
                    }
                }
            }
        }
    }
}

private fun formatShortDate(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Unknown date"
    return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestampMs))
}
