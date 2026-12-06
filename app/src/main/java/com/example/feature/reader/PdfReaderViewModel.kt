package com.example.feature.reader

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.database.BookmarkEntity
import com.example.database.DocumentEntity
import com.example.database.DocumentRepository
import com.example.datastore.PreferencesRepository
import com.example.datastore.ReaderThemeMode
import com.example.filemanagement.SafFileManager
import com.example.pdfengine.AndroidPdfRendererBackend
import com.example.pdfengine.PdfHyperlinkItem
import com.example.pdfengine.PdfInspectorEngine
import com.example.pdfengine.PdfMetadataInfo
import com.example.pdfengine.PdfPageCache
import com.example.pdfengine.PdfSearchHit
import com.example.pdfengine.PdfTocEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class ReaderLayoutMode(val label: String) {
    CONTINUOUS_VERTICAL("Vertical"),
    SINGLE_PAGE("Single"),
    DOUBLE_PAGE("Double"),
    HORIZONTAL_SWIPE("Horizontal")
}

enum class ReaderFitMode(val label: String) {
    FIT_WIDTH("Fit Width"),
    FIT_PAGE("Fit Page")
}

data class PdfReaderUiState(
    val isLoading: Boolean = false,
    val needsPassword: Boolean = false,
    val passwordError: String? = null,
    val errorMessage: String? = null,
    val documentEntity: DocumentEntity? = null,
    val workingFile: File? = null,
    val displayName: String = "Select a PDF",
    val pageCount: Int = 0,
    val currentPage: Int = 0,
    val layoutMode: ReaderLayoutMode = ReaderLayoutMode.CONTINUOUS_VERTICAL,
    val fitMode: ReaderFitMode = ReaderFitMode.FIT_WIDTH,
    val themeMode: ReaderThemeMode = ReaderThemeMode.DAY,
    val rotationDegrees: Int = 0,
    val fullScreen: Boolean = false,
    val zoomScale: Float = 1f,
    val metadata: PdfMetadataInfo? = null,
    val tocEntries: List<PdfTocEntry> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val searchQuery: String = "",
    val searchHits: List<PdfSearchHit> = emptyList(),
    val activeSearchHitIndex: Int = -1,
    val pageLinks: Map<Int, List<PdfHyperlinkItem>> = emptyMap(),
    val extractedPageText: String = "",
    val statusBanner: String? = null
)

class PdfReaderViewModel(
    private val repository: DocumentRepository,
    private val fileManager: SafFileManager,
    private val pageCache: PdfPageCache,
    private val inspectorEngine: PdfInspectorEngine,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfReaderUiState())
    val uiState: StateFlow<PdfReaderUiState> = _uiState

    val prefs = preferencesRepository.preferences.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        com.example.datastore.AppPreferences()
    )

    private var backend: AndroidPdfRendererBackend? = null
    private var currentUri: Uri? = null
    private var unlockedPassword: String? = null

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collectLatest { p ->
                _uiState.update {
                    it.copy(
                        themeMode = p.readerThemeMode,
                        layoutMode = when {
                            !p.verticalScroll -> ReaderLayoutMode.HORIZONTAL_SWIPE
                            p.continuousReading -> ReaderLayoutMode.CONTINUOUS_VERTICAL
                            else -> ReaderLayoutMode.SINGLE_PAGE
                        }
                    )
                }
            }
        }
    }

    fun openUri(uri: Uri, password: String? = null) {
        currentUri = uri
        unlockedPassword = password
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, passwordError = null) }
            try {
                fileManager.takePersistableReadPermission(uri)
                val name = fileManager.resolveDisplayName(uri)
                val tempWork = fileManager.copyUriToTempFile(uri, "reader_", ".pdf")

                val encryptedWithoutPass = password == null && inspectorEngine.isPasswordProtected(tempWork)
                if (encryptedWithoutPass) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            needsPassword = true,
                            displayName = name,
                            workingFile = tempWork
                        )
                    }
                    return@launch
                }

                // If password supplied, inspect & unlock into temp render file for Android PdfRenderer
                val renderFile = if (!password.isNullOrEmpty()) {
                    val unlockedTmp = File.createTempFile("unlocked_", ".pdf", fileManager.tempDir)
                    inspectorEngine.openDocument(tempWork, password).use { doc ->
                        doc.isAllSecurityToBeRemoved = true
                        doc.save(unlockedTmp)
                    }
                    unlockedTmp
                } else {
                    tempWork
                }

                backend?.close()
                val newBackend = AndroidPdfRendererBackend(renderFile, pageCache)
                backend = newBackend

                val meta = runCatching { inspectorEngine.inspectMetadata(tempWork, password) }.getOrNull()
                val toc = runCatching { inspectorEngine.extractTableOfContents(tempWork, password) }.getOrDefault(emptyList())
                val docEntity = repository.registerOpenedDocument(uri, newBackend.pageCount, 0)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        needsPassword = false,
                        workingFile = renderFile,
                        documentEntity = docEntity,
                        displayName = name,
                        pageCount = newBackend.pageCount,
                        currentPage = docEntity.lastOpenedPage.coerceIn(0, (newBackend.pageCount - 1).coerceAtLeast(0)),
                        metadata = meta,
                        tocEntries = toc
                    )
                }

                launch {
                    repository.observeBookmarks(docEntity.id).collectLatest { bms ->
                        _uiState.update { it.copy(bookmarks = bms) }
                    }
                }
                loadLinksForPage(_uiState.value.currentPage)
            } catch (e: Exception) {
                val isPwdErr = e.message?.contains("password", true) == true
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        needsPassword = isPwdErr,
                        passwordError = if (isPwdErr) "Incorrect password. Please try again." else null,
                        errorMessage = if (isPwdErr) null else (e.message ?: "Unable to open PDF.")
                    )
                }
            }
        }
    }

    fun submitPassword(password: String) {
        val uri = currentUri ?: return
        openUri(uri, password)
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        val b = backend ?: return null
        val st = _uiState.value
        val docKey = st.documentEntity?.uriString ?: "local"
        return runCatching {
            b.renderPage(
                docKey = docKey,
                pageIndex = pageIndex,
                targetWidthPx = targetWidthPx,
                themeMode = st.themeMode,
                rotationDegrees = st.rotationDegrees
            )
        }.getOrNull()
    }

    suspend fun renderThumbnail(pageIndex: Int): Bitmap? {
        val b = backend ?: return null
        val docKey = _uiState.value.documentEntity?.uriString ?: "local"
        return runCatching { b.renderThumbnail(docKey, pageIndex, 180) }.getOrNull()
    }

    fun onPageChanged(pageIndex: Int) {
        val total = _uiState.value.pageCount
        if (pageIndex !in 0 until total) return
        _uiState.update { it.copy(currentPage = pageIndex) }
        val uriStr = currentUri?.toString() ?: return
        viewModelScope.launch {
            repository.updateReadingProgress(uriStr, pageIndex, total)
        }
        loadLinksForPage(pageIndex)
    }

    private fun loadLinksForPage(pageIndex: Int) {
        val file = _uiState.value.workingFile ?: return
        if (_uiState.value.pageLinks.containsKey(pageIndex)) return
        viewModelScope.launch {
            val links = runCatching { inspectorEngine.extractHyperlinks(file, pageIndex) }.getOrDefault(emptyList())
            _uiState.update { it.copy(pageLinks = it.pageLinks + (pageIndex to links)) }
        }
    }

    fun setLayoutMode(mode: ReaderLayoutMode) {
        _uiState.update { it.copy(layoutMode = mode) }
        viewModelScope.launch {
            preferencesRepository.setVerticalScroll(mode != ReaderLayoutMode.HORIZONTAL_SWIPE)
            preferencesRepository.setContinuousReading(mode == ReaderLayoutMode.CONTINUOUS_VERTICAL)
        }
    }

    fun setFitMode(mode: ReaderFitMode) {
        _uiState.update { it.copy(fitMode = mode, zoomScale = 1f) }
    }

    fun setThemeMode(mode: ReaderThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch { preferencesRepository.setReaderThemeMode(mode) }
    }

    fun rotatePages90() {
        _uiState.update { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }
    }

    fun toggleFullScreen() {
        _uiState.update { it.copy(fullScreen = !it.fullScreen) }
    }

    fun updateZoom(scale: Float) {
        _uiState.update { it.copy(zoomScale = scale.coerceIn(1f, 4f)) }
    }

    fun search(query: String) {
        val file = _uiState.value.workingFile ?: return
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchHits = emptyList(), activeSearchHitIndex = -1) }
            return
        }
        viewModelScope.launch {
            val hits = runCatching { inspectorEngine.searchInsidePdf(file, query) }.getOrDefault(emptyList())
            _uiState.update {
                it.copy(
                    searchHits = hits,
                    activeSearchHitIndex = if (hits.isNotEmpty()) 0 else -1,
                    currentPage = hits.firstOrNull()?.pageIndex ?: it.currentPage,
                    statusBanner = if (hits.isEmpty()) "No matches found for \"$query\"" else "${hits.size} match(es) found"
                )
            }
        }
    }

    fun nextSearchHit() {
        val hits = _uiState.value.searchHits
        if (hits.isEmpty()) return
        val next = (_uiState.value.activeSearchHitIndex + 1) % hits.size
        _uiState.update { it.copy(activeSearchHitIndex = next, currentPage = hits[next].pageIndex) }
    }

    fun loadCurrentPageText() {
        val file = _uiState.value.workingFile ?: return
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            val txt = runCatching { inspectorEngine.extractPageText(file, page) }.getOrDefault("")
            _uiState.update {
                it.copy(extractedPageText = txt.ifBlank { "(No selectable text detected on this page. Try OCR Tools for scanned pages.)" })
            }
        }
    }

    fun addBookmark(title: String, note: String = "") {
        val docId = _uiState.value.documentEntity?.id ?: return
        val page = _uiState.value.currentPage
        viewModelScope.launch {
            repository.addBookmark(docId, page, title.ifBlank { "Page ${page + 1}" }, note)
            _uiState.update { it.copy(statusBanner = "Bookmark saved for Page ${page + 1}") }
        }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { repository.removeBookmark(id) }
    }

    fun exportAttachment(name: String, onDone: (String) -> Unit) {
        val file = _uiState.value.workingFile ?: return
        viewModelScope.launch {
            val dest = fileManager.createVaultTempFile(name)
            val ok = inspectorEngine.extractAttachment(file, name, dest)
            onDone(if (ok) "Attachment saved to Vault: ${dest.name}" else "Failed to extract attachment.")
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    override fun onCleared() {
        super.onCleared()
        backend?.close()
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PdfReaderViewModel(
                        container.repository,
                        container.fileManager,
                        container.pageCache,
                        container.inspectorEngine,
                        container.preferences
                    ) as T
                }
            }
    }
}
