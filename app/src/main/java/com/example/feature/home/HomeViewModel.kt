package com.example.feature.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.database.AuthorizedFolderEntity
import com.example.database.DocumentEntity
import com.example.database.DocumentRepository
import com.example.database.FolderEntity
import com.example.database.ProcessingHistoryEntity
import com.example.database.RecentDocumentEntity
import com.example.datastore.PreferencesRepository
import com.example.discovery.LibraryFilter
import com.example.discovery.LibrarySortOrder
import com.example.discovery.LibraryViewMode
import com.example.discovery.PdfDiscoveryEngine
import com.example.discovery.ScanProgressState
import com.example.filemanagement.SafFileManager
import com.example.filemanagement.VaultStorageInfo
import com.example.pdfengine.PdfInspectorEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val searchQuery: String = "",
    val selectedFilter: LibraryFilter = LibraryFilter.ALL,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.DATE_DESC,
    val viewMode: LibraryViewMode = LibraryViewMode.LIST,
    val selectedFolderId: Long? = null,
    val selectedAuthorizedFolderUri: String? = null,
    val totalPdfCount: Int = 0,
    val documents: List<DocumentEntity> = emptyList(),
    val recentDocuments: List<RecentDocumentEntity> = emptyList(),
    val favorites: List<DocumentEntity> = emptyList(),
    val trashedDocuments: List<DocumentEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val authorizedFolders: List<AuthorizedFolderEntity> = emptyList(),
    val scanProgress: ScanProgressState = ScanProgressState(),
    val history: List<ProcessingHistoryEntity> = emptyList(),
    val storageInfo: VaultStorageInfo = VaultStorageInfo(0L, 0, 0L, 0L),
    val statusMessage: String? = null
)

class HomeViewModel(
    private val repository: DocumentRepository,
    private val fileManager: SafFileManager,
    private val inspectorEngine: PdfInspectorEngine,
    private val discoveryEngine: PdfDiscoveryEngine,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    private val sortOrder = MutableStateFlow(LibrarySortOrder.DATE_DESC)
    private val viewMode = MutableStateFlow(LibraryViewMode.LIST)
    private val selectedFolderId = MutableStateFlow<Long?>(null)
    private val selectedAuthorizedFolderUri = MutableStateFlow<String?>(null)
    private val storageInfo = MutableStateFlow(VaultStorageInfo(0L, 0, 0L, 0L))
    private val statusMessage = MutableStateFlow<String?>(null)

    private val baseDataFlow = combine(
        repository.activeDocuments,
        repository.recentDocuments,
        repository.favoriteDocuments,
        repository.trashedDocuments,
        repository.folders
    ) { docs, recent, favs, trash, folders ->
        BaseData(docs, recent, favs, trash, folders)
    }

    private val uiControlsFlow = combine(
        searchQuery,
        selectedFilter,
        sortOrder,
        viewMode,
        combine(selectedFolderId, selectedAuthorizedFolderUri, storageInfo, statusMessage) { fId, authUri, storage, msg ->
            Quad(fId, authUri, storage, msg)
        }
    ) { query, filter, sort, vMode, quad ->
        UiControls(query, filter, sort, vMode, quad.first, quad.second, quad.third, quad.fourth)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        baseDataFlow,
        repository.authorizedFolders,
        discoveryEngine.scanProgress,
        repository.history,
        uiControlsFlow
    ) { base, authFolders, scan, hist, controls ->
        val folderCategoryByUri = authFolders.associate { it.treeUriString to it.category }

        fun matchesQuery(doc: DocumentEntity): Boolean {
            if (controls.searchQuery.isBlank()) return true
            val q = controls.searchQuery
            return doc.displayName.contains(q, ignoreCase = true) ||
                doc.folderName.contains(q, ignoreCase = true)
        }

        fun matchesSubFilter(doc: DocumentEntity): Boolean {
            val matchesVirtualFolder = controls.selectedFolderId == null || doc.folderId == controls.selectedFolderId
            val matchesSafFolder = controls.selectedAuthorizedFolderUri == null ||
                doc.parentFolderUri == controls.selectedAuthorizedFolderUri
            return matchesVirtualFolder && matchesSafFolder
        }

        fun sortDocs(list: List<DocumentEntity>): List<DocumentEntity> = when (controls.sortOrder) {
            LibrarySortOrder.NAME_ASC -> list.sortedBy { it.displayName.lowercase() }
            LibrarySortOrder.SIZE_DESC -> list.sortedByDescending { it.fileSizeBytes }
            LibrarySortOrder.DATE_DESC -> list.sortedByDescending { maxOf(it.modifiedAt, it.updatedAt) }
        }

        val categoryDocs = when (controls.selectedFilter) {
            LibraryFilter.ALL -> base.docs
            LibraryFilter.DOWNLOADS -> base.docs.filter { doc ->
                val cat = doc.parentFolderUri?.let { folderCategoryByUri[it] }
                cat == "DOWNLOADS" || doc.folderName.contains("download", ignoreCase = true)
            }
            LibraryFilter.DOCUMENTS -> base.docs.filter { doc ->
                val cat = doc.parentFolderUri?.let { folderCategoryByUri[it] }
                cat == "DOCUMENTS" || doc.folderName.contains("document", ignoreCase = true)
            }
            LibraryFilter.RECENT -> base.docs.sortedByDescending { maxOf(it.lastOpenedAt, it.modifiedAt) }.take(25)
            LibraryFilter.FAVORITES -> base.favs
            LibraryFilter.CUSTOM -> base.docs.filter { doc ->
                val cat = doc.parentFolderUri?.let { folderCategoryByUri[it] }
                cat == "CUSTOM" || doc.folderId != null || doc.sourceType == "VAULT"
            }
            LibraryFilter.TRASH -> base.trash
        }

        val filtered = categoryDocs.filter { matchesQuery(it) && matchesSubFilter(it) }
        val finalDocs = if (controls.selectedFilter == LibraryFilter.RECENT && controls.sortOrder == LibrarySortOrder.DATE_DESC) {
            filtered.sortedByDescending { maxOf(it.lastOpenedAt, it.modifiedAt) }
        } else {
            sortDocs(filtered)
        }

        HomeUiState(
            searchQuery = controls.searchQuery,
            selectedFilter = controls.selectedFilter,
            sortOrder = controls.sortOrder,
            viewMode = controls.viewMode,
            selectedFolderId = controls.selectedFolderId,
            selectedAuthorizedFolderUri = controls.selectedAuthorizedFolderUri,
            totalPdfCount = base.docs.size,
            documents = finalDocs,
            recentDocuments = base.recent,
            favorites = base.favs.filter(::matchesQuery),
            trashedDocuments = base.trash.filter(::matchesQuery),
            folders = base.folders,
            authorizedFolders = authFolders,
            scanProgress = scan,
            history = hist,
            storageInfo = controls.storageInfo,
            statusMessage = controls.statusMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    init {
        refreshStorageInfo()
    }

    fun refreshStorageInfo() {
        viewModelScope.launch {
            storageInfo.value = fileManager.getStorageInfo()
        }
    }

    fun refreshLibrary(forceRestart: Boolean = true) {
        viewModelScope.launch {
            val result = discoveryEngine.scanAllNow(inspectMetadataLimit = 80)
            refreshStorageInfo()
            if (forceRestart) {
                statusMessage.value = if (result.revokedFolders.isNotEmpty()) {
                    "Library refreshed (${result.pdfsDiscovered} PDFs). ${result.revokedFolders.size} folder needs re-authorization."
                } else {
                    "Library synced: ${result.pdfsDiscovered} PDFs indexed."
                }
            }
        }
    }

    fun refreshOnResume() {
        discoveryEngine.triggerScan(forceRestart = false, inspectMetadataLimit = 40)
    }

    fun authorizeFolder(treeUri: Uri, preferredCategory: String? = null) {
        viewModelScope.launch {
            val folder = discoveryEngine.authorizeAndScanFolder(treeUri, preferredCategory)
            statusMessage.value = "Authorized '${folder.displayName}' — scanning PDFs..."
        }
    }

    fun removeAuthorizedFolder(treeUriString: String) {
        viewModelScope.launch {
            discoveryEngine.removeAuthorizedFolder(treeUriString)
            if (selectedAuthorizedFolderUri.value == treeUriString) {
                selectedAuthorizedFolderUri.value = null
            }
            statusMessage.value = "Removed folder from automatic discovery."
        }
    }

    fun completeFirstRunSetup() {
        viewModelScope.launch {
            preferencesRepository.setHasCompletedFirstRunSetup(true)
            discoveryEngine.triggerScan(forceRestart = false, inspectMetadataLimit = 60)
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun selectFilter(filter: LibraryFilter) {
        selectedFilter.value = filter
        if (filter != LibraryFilter.CUSTOM) {
            selectedAuthorizedFolderUri.value = null
        }
    }

    fun setSortOrder(order: LibrarySortOrder) {
        sortOrder.value = order
    }

    fun toggleViewMode() {
        viewMode.value = if (viewMode.value == LibraryViewMode.LIST) {
            LibraryViewMode.GRID
        } else {
            LibraryViewMode.LIST
        }
    }

    fun selectFolder(folderId: Long?) {
        selectedFolderId.value = folderId
    }

    fun selectAuthorizedFolder(treeUri: String?) {
        selectedAuthorizedFolderUri.value = if (selectedAuthorizedFolderUri.value == treeUri) null else treeUri
    }

    fun importDocumentUri(uri: Uri, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            fileManager.takePersistableReadPermission(uri)
            val pageCount = runCatching {
                val tmp = fileManager.copyUriToTempFile(uri)
                try {
                    inspectorEngine.inspectMetadata(tmp).pageCount
                } finally {
                    tmp.delete()
                }
            }.getOrDefault(1)
            repository.registerOpenedDocument(uri, pageCount, 0)
            refreshStorageInfo()
            onOpened(uri.toString())
        }
    }

    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch { repository.toggleFavorite(doc) }
    }

    fun renameDocument(docId: Long, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(docId, newName)
            statusMessage.value = "Document renamed."
        }
    }

    fun assignFolder(docId: Long, folderId: Long?) {
        viewModelScope.launch {
            repository.assignFolder(docId, folderId)
            statusMessage.value = "Folder updated."
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            repository.createFolder(name)
            statusMessage.value = "Folder '$name' created."
        }
    }

    fun moveToTrash(docId: Long) {
        viewModelScope.launch {
            repository.moveToTrash(docId)
            statusMessage.value = "Moved to Trash."
        }
    }

    fun restoreFromTrash(docId: Long) {
        viewModelScope.launch {
            repository.restoreFromTrash(docId)
            statusMessage.value = "Restored document."
        }
    }

    fun deletePermanently(doc: DocumentEntity) {
        viewModelScope.launch {
            repository.deletePermanently(doc)
            refreshStorageInfo()
            statusMessage.value = "Deleted permanently."
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    private data class BaseData(
        val docs: List<DocumentEntity>,
        val recent: List<RecentDocumentEntity>,
        val favs: List<DocumentEntity>,
        val trash: List<DocumentEntity>,
        val folders: List<FolderEntity>
    )

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private data class UiControls(
        val searchQuery: String,
        val selectedFilter: LibraryFilter,
        val sortOrder: LibrarySortOrder,
        val viewMode: LibraryViewMode,
        val selectedFolderId: Long?,
        val selectedAuthorizedFolderUri: String?,
        val storageInfo: VaultStorageInfo,
        val statusMessage: String?
    )

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        container.repository,
                        container.fileManager,
                        container.inspectorEngine,
                        container.discoveryEngine,
                        container.preferences
                    ) as T
                }
            }
    }
}
