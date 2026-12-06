package com.example.database

import android.net.Uri
import com.example.filemanagement.SafFileManager
import kotlinx.coroutines.flow.Flow

class DocumentRepository(
    private val database: LtPdfDatabase,
    private val fileManager: SafFileManager
) {
    val activeDocuments: Flow<List<DocumentEntity>> = database.documentDao().observeActiveDocuments()
    val favoriteDocuments: Flow<List<DocumentEntity>> = database.documentDao().observeFavorites()
    val trashedDocuments: Flow<List<DocumentEntity>> = database.documentDao().observeTrashedDocuments()
    val recentDocuments: Flow<List<RecentDocumentEntity>> = database.recentDocumentDao().observeRecent()
    val folders: Flow<List<FolderEntity>> = database.folderDao().observeFolders()
    val signatures: Flow<List<SignatureEntity>> = database.signatureDao().observeSignatures()
    val history: Flow<List<ProcessingHistoryEntity>> = database.processingHistoryDao().observeHistory()

    suspend fun registerOpenedDocument(uri: Uri, pageCount: Int, currentPage: Int = 0): DocumentEntity {
        val uriString = uri.toString()
        val existing = database.documentDao().getByUri(uriString)
        val name = fileManager.resolveDisplayName(uri)
        val size = fileManager.resolveFileSize(uri)
        val now = System.currentTimeMillis()
        val entity = if (existing != null) {
            existing.copy(
                displayName = existing.displayName.ifBlank { name },
                fileSizeBytes = if (size > 0) size else existing.fileSizeBytes,
                pageCount = if (pageCount > 0) pageCount else existing.pageCount,
                lastOpenedPage = currentPage.coerceAtLeast(existing.lastOpenedPage),
                isTrashed = false,
                updatedAt = now
            )
        } else {
            DocumentEntity(
                uriString = uriString,
                displayName = name,
                fileSizeBytes = size,
                pageCount = pageCount,
                lastOpenedPage = currentPage,
                updatedAt = now
            )
        }
        val id = database.documentDao().upsert(entity)
        val saved = entity.copy(id = if (entity.id != 0L) entity.id else id)
        val safeTotal = pageCount.coerceAtLeast(1)
        val progress = ((saved.lastOpenedPage + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        database.recentDocumentDao().upsert(
            RecentDocumentEntity(
                documentId = saved.id,
                uriString = uriString,
                displayName = saved.displayName,
                lastPage = saved.lastOpenedPage,
                totalPages = safeTotal,
                progressPercent = progress,
                lastOpenedAt = now
            )
        )
        return saved
    }

    suspend fun updateReadingProgress(uri: String, page: Int, totalPages: Int) {
        val now = System.currentTimeMillis()
        database.documentDao().updateProgress(uri, page, now)
        val doc = database.documentDao().getByUri(uri)
        val safeTotal = totalPages.coerceAtLeast(1)
        database.recentDocumentDao().upsert(
            RecentDocumentEntity(
                documentId = doc?.id,
                uriString = uri,
                displayName = doc?.displayName ?: uri.substringAfterLast('/'),
                lastPage = page,
                totalPages = safeTotal,
                progressPercent = ((page + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f),
                lastOpenedAt = now
            )
        )
    }

    suspend fun toggleFavorite(doc: DocumentEntity) {
        database.documentDao().setFavorite(doc.id, !doc.isFavorite)
    }

    suspend fun renameDocument(docId: Long, newName: String) {
        database.documentDao().rename(docId, fileManager.sanitizeFilename(newName))
    }

    suspend fun assignFolder(docId: Long, folderId: Long?) {
        database.documentDao().assignFolder(docId, folderId)
    }

    suspend fun createFolder(name: String, colorHex: String = "#00E5FF") {
        if (name.isNotBlank()) {
            database.folderDao().insert(FolderEntity(name = name.trim(), colorHex = colorHex))
        }
    }

    suspend fun deleteFolder(id: Long) = database.folderDao().deleteById(id)

    suspend fun moveToTrash(docId: Long) = database.documentDao().moveToTrash(docId)

    suspend fun restoreFromTrash(docId: Long) = database.documentDao().restoreFromTrash(docId)

    suspend fun deletePermanently(doc: DocumentEntity) {
        database.documentDao().deletePermanently(doc.id)
        database.recentDocumentDao().removeByUri(doc.uriString)
    }

    fun observeBookmarks(documentId: Long): Flow<List<BookmarkEntity>> =
        database.bookmarkDao().observeForDocument(documentId)

    suspend fun addBookmark(documentId: Long, pageIndex: Int, title: String, note: String = "") {
        database.bookmarkDao().insert(
            BookmarkEntity(documentId = documentId, pageIndex = pageIndex, title = title, note = note)
        )
    }

    suspend fun removeBookmark(id: Long) = database.bookmarkDao().deleteById(id)

    fun observeAnnotations(uri: String): Flow<List<AnnotationEntity>> =
        database.annotationDao().observeForUri(uri)

    suspend fun getAnnotations(uri: String): List<AnnotationEntity> =
        database.annotationDao().getForUri(uri)

    suspend fun saveAnnotation(annotation: AnnotationEntity): Long =
        database.annotationDao().insert(annotation)

    suspend fun deleteAnnotation(id: Long) = database.annotationDao().deleteById(id)

    suspend fun saveSignature(name: String, strokePathsJson: String) {
        database.signatureDao().insert(SignatureEntity(name = name, strokePathsJson = strokePathsJson))
    }

    suspend fun deleteSignature(signature: SignatureEntity) = database.signatureDao().delete(signature)

    suspend fun recordHistory(
        operationType: String,
        inputSummary: String,
        outputUri: Uri?,
        outputName: String,
        status: String = "SUCCESS",
        details: String = ""
    ) {
        database.processingHistoryDao().insert(
            ProcessingHistoryEntity(
                operationType = operationType,
                inputSummary = inputSummary,
                outputUriString = outputUri?.toString(),
                outputName = outputName,
                status = status,
                details = details
            )
        )
    }
}
