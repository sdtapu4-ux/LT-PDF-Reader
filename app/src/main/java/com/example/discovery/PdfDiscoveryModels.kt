package com.example.discovery

import com.example.database.AuthorizedFolderEntity

enum class LibraryFilter(val label: String) {
    ALL("All PDFs"),
    DOWNLOADS("Downloads"),
    DOCUMENTS("Documents"),
    RECENT("Recent"),
    FAVORITES("Favorites"),
    CUSTOM("Custom Folders"),
    TRASH("Trash")
}

enum class LibrarySortOrder(val label: String) {
    DATE_DESC("Newest First"),
    NAME_ASC("Name (A-Z)"),
    SIZE_DESC("Size (Largest)")
}

enum class LibraryViewMode {
    LIST,
    GRID
}

data class ScanProgressState(
    val isScanning: Boolean = false,
    val foldersScanned: Int = 0,
    val totalFolders: Int = 0,
    val pdfsDiscovered: Int = 0,
    val currentFolderName: String = "",
    val revokedFolders: List<AuthorizedFolderEntity> = emptyList(),
    val errors: List<String> = emptyList(),
    val lastScanCompletedAt: Long = 0L
) {
    val progressFraction: Float
        get() = if (totalFolders <= 0) 0f else (foldersScanned.toFloat() / totalFolders.toFloat()).coerceIn(0f, 1f)
}
