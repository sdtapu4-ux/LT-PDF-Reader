package com.example.feature.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.database.DocumentEntity
import com.example.database.DocumentRepository
import com.example.database.FolderEntity
import com.example.database.ProcessingHistoryEntity
import com.example.database.RecentDocumentEntity
import com.example.filemanagement.SafFileManager
import com.example.filemanagement.VaultStorageInfo
import com.example.pdfengine.PdfInspectorEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
    RECENT("Recent"),
    TRASH("Trash")
}

data class HomeUiState(
    val searchQuery: String = "",
    val selectedFilter: LibraryFilter = LibraryFilter.ALL,
    val selectedFolderId: Long? = null,
    val documents: List<DocumentEntity> = emptyList(),
    val recentDocuments: List<RecentDocumentEntity> = emptyList(),
    val favorites: List<DocumentEntity> = emptyList(),
    val trashedDocuments: List<DocumentEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val history: List<ProcessingHistoryEntity> = emptyList(),
    val storageInfo: VaultStorageInfo = VaultStorageInfo(0L, 0, 0L, 0L),
    val statusMessage: String? = null
)

class HomeViewModel(
    private val repository: DocumentRepository,
    private val fileManager: SafFileManager,
    private val inspectorEngine: PdfInspectorEngine
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    private val selectedFolderId = MutableStateFlow<Long?>(null)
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

    val uiState: StateFlow<HomeUiState> = combine(
        baseDataFlow,
        repository.history,
        searchQuery,
        selectedFilter,
        combine(selectedFolderId, storageInfo, statusMessage) { f, s, m -> Triple(f, s, m) }
    ) { base, hist, query, filter, (folderId, storage, msg) ->
        val filteredDocs = base.docs.filter { doc ->
            val matchesQuery = query.isBlank() || doc.displayName.contains(query, ignoreCase = true)
            val matchesFolder = folderId == null || doc.folderId == folderId
            matchesQuery && matchesFolder
        }
        val filteredFavs = base.favs.filter {
            query.isBlank() || it.displayName.contains(query, ignoreCase = true)
        }
        val filteredTrash = base.trash.filter {
            query.isBlank() || it.displayName.contains(query, ignoreCase = true)
        }
        HomeUiState(
            searchQuery = query,
            selectedFilter = filter,
            selectedFolderId = folderId,
            documents = filteredDocs,
            recentDocuments = base.recent,
            favorites = filteredFavs,
            trashedDocuments = filteredTrash,
            folders = base.folders,
            history = hist,
            storageInfo = storage,
            statusMessage = msg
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

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun selectFilter(filter: LibraryFilter) {
        selectedFilter.value = filter
    }

    fun selectFolder(folderId: Long?) {
        selectedFolderId.value = folderId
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

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(
                        container.repository,
                        container.fileManager,
                        container.inspectorEngine
                    ) as T
                }
            }
    }
}
