package com.example.database

import android.net.Uri
import androidx.room.withTransaction
import com.example.filemanagement.SafFileManager
import kotlinx.coroutines.flow.Flow

data class DiscoveredPdfRecord(
    val uriString: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val modifiedAt: Long,
    val parentFolderUri: String?,
    val folderName: String,
    val sourceType: String,
    val pageCount: Int = 0,
    val isCorrupted: Boolean = false
)

class DocumentRepository(
    private val database: LtPdfDatabase,
    private val fileManager: SafFileManager
) {
    val activeDocuments: Flow<List<DocumentEntity>> = database.documentDao().observeActiveDocuments()
    val favoriteDocuments: Flow<List<DocumentEntity>> = database.documentDao().observeFavorites()
    val trashedDocuments: Flow<List<DocumentEntity>> = database.documentDao().observeTrashedDocuments()
    val recentDocuments: Flow<List<RecentDocumentEntity>> = database.recentDocumentDao().observeRecent()
    val folders: Flow<List<FolderEntity>> = database.folderDao().observeFolders()
    val authorizedFolders: Flow<List<AuthorizedFolderEntity>> = database.authorizedFolderDao().observeAll()
    val signatures: Flow<List<SignatureEntity>> = database.signatureDao().observeSignatures()
    val history: Flow<List<ProcessingHistoryEntity>> = database.processingHistoryDao().observeHistory()

    suspend fun getAuthorizedFolders(): List<AuthorizedFolderEntity> =
        database.authorizedFolderDao().getAll()

    suspend fun upsertAuthorizedFolder(folder: AuthorizedFolderEntity): Long {
        val existing = database.authorizedFolderDao().getByTreeUri(folder.treeUriString)
        val merged = if (existing != null) {
            existing.copy(
                displayName = folder.displayName.ifBlank { existing.displayName },
                category = folder.category,
                hasAccess = folder.hasAccess,
                pdfCount = if (folder.pdfCount > 0) folder.pdfCount else existing.pdfCount,
                lastScannedAt = if (folder.lastScannedAt > 0L) folder.lastScannedAt else existing.lastScannedAt
            )
        } else {
            folder
        }
        return database.authorizedFolderDao().upsert(merged)
    }

    suspend fun updateAuthorizedFolderScanStats(
        treeUriString: String,
        hasAccess: Boolean,
        pdfCount: Int,
        scannedAt: Long
    ) {
        database.authorizedFolderDao().updateScanStats(treeUriString, hasAccess, pdfCount, scannedAt)
    }

    suspend fun updateAuthorizedFolderAccess(treeUriString: String, hasAccess: Boolean) {
        database.authorizedFolderDao().updateAccess(treeUriString, hasAccess)
    }

    suspend fun removeAuthorizedFolder(treeUriString: String, removeAssociatedDocs: Boolean = true) {
        database.withTransaction {
            database.authorizedFolderDao().deleteByTreeUri(treeUriString)
            if (removeAssociatedDocs) {
                val docs = database.documentDao().getByParentFolderUri(treeUriString)
                docs.forEach { doc ->
                    database.documentDao().deleteByUri(doc.uriString)
                    database.recentDocumentDao().removeByUri(doc.uriString)
                }
            }
        }
    }

    suspend fun syncScopeDocuments(
        discovered: List<DiscoveredPdfRecord>,
        parentFolderUriScope: String? = null,
        sourceTypeScope: String? = null
    ) {
        val now = System.currentTimeMillis()
        database.withTransaction {
            val docDao = database.documentDao()
            val recentDao = database.recentDocumentDao()
            val discoveredUris = HashSet<String>(discovered.size)

            val toUpsert = ArrayList<DocumentEntity>(discovered.size)
            for (item in discovered) {
                discoveredUris.add(item.uriString)
                val existing = docDao.getByUri(item.uriString)
                if (existing != null) {
                    val fileChanged = existing.fileSizeBytes != item.fileSizeBytes ||
                        (item.modifiedAt > 0L && existing.modifiedAt != item.modifiedAt)
                    toUpsert.add(
                        existing.copy(
                            displayName = item.displayName.ifBlank { existing.displayName },
                            fileSizeBytes = if (item.fileSizeBytes > 0L) item.fileSizeBytes else existing.fileSizeBytes,
                            modifiedAt = if (item.modifiedAt > 0L) item.modifiedAt else existing.modifiedAt,
                            parentFolderUri = item.parentFolderUri ?: existing.parentFolderUri,
                            folderName = item.folderName.ifBlank { existing.folderName },
                            sourceType = item.sourceType,
                            pageCount = if (fileChanged && item.pageCount > 0) item.pageCount
                            else if (existing.pageCount > 0) existing.pageCount else item.pageCount,
                            thumbnailPath = if (fileChanged) null else existing.thumbnailPath,
                            isCorrupted = if (fileChanged) item.isCorrupted else existing.isCorrupted,
                            updatedAt = now
                        )
                    )
                } else {
                    toUpsert.add(
                        DocumentEntity(
                            uriString = item.uriString,
                            displayName = item.displayName,
                            parentFolderUri = item.parentFolderUri,
                            folderName = item.folderName,
                            fileSizeBytes = item.fileSizeBytes,
                            modifiedAt = if (item.modifiedAt > 0L) item.modifiedAt else now,
                            pageCount = item.pageCount,
                            sourceType = item.sourceType,
                            isCorrupted = item.isCorrupted,
                            createdAt = now,
                            updatedAt = now
                        )
                    )
                }
            }

            if (toUpsert.isNotEmpty()) {
                docDao.upsertAll(toUpsert)
            }

            val existingInScope = when {
                parentFolderUriScope != null -> docDao.getByParentFolderUri(parentFolderUriScope)
                sourceTypeScope != null -> docDao.getBySourceType(sourceTypeScope)
                else -> emptyList()
            }
            for (oldDoc in existingInScope) {
                if (oldDoc.uriString !in discoveredUris) {
                    docDao.deleteByUri(oldDoc.uriString)
                    recentDao.removeByUri(oldDoc.uriString)
                }
            }
        }
    }

    suspend fun updateInspectedMetadata(
        uriString: String,
        pageCount: Int,
        thumbnailPath: String?,
        isCorrupted: Boolean
    ) {
        database.documentDao().updateInspectedMetadata(uriString, pageCount, thumbnailPath, isCorrupted)
    }

    suspend fun updateThumbnailPath(uriString: String, thumbnailPath: String?) {
        database.documentDao().updateThumbnailPath(uriString, thumbnailPath)
    }

    suspend fun getAllDocumentsSnapshot(): List<DocumentEntity> =
        database.documentDao().getAllDocuments()

    suspend fun removeDocumentsByUris(uris: List<String>) {
        if (uris.isEmpty()) return
        database.withTransaction {
            uris.forEach { uri ->
                database.documentDao().deleteByUri(uri)
                database.recentDocumentDao().removeByUri(uri)
            }
        }
    }

    suspend fun registerOpenedDocument(uri: Uri, pageCount: Int, currentPage: Int = 0): DocumentEntity {
        val uriString = uri.toString()
        val existing = database.documentDao().getByUri(uriString)
        val name = fileManager.resolveDisplayName(uri)
        val size = fileManager.resolveFileSize(uri)
        val modified = fileManager.resolveLastModified(uri)
        val now = System.currentTimeMillis()
        val entity = if (existing != null) {
            existing.copy(
                displayName = existing.displayName.ifBlank { name },
                fileSizeBytes = if (size > 0) size else existing.fileSizeBytes,
                modifiedAt = if (modified > 0L) modified else existing.modifiedAt,
                pageCount = if (pageCount > 0) pageCount else existing.pageCount,
                lastOpenedPage = currentPage.coerceAtLeast(existing.lastOpenedPage),
                lastOpenedAt = now,
                isTrashed = false,
                updatedAt = now
            )
        } else {
            val isVault = uri.scheme == "file" &&
                uri.path?.startsWith(fileManager.vaultDir.absolutePath) == true
            DocumentEntity(
                uriString = uriString,
                displayName = name,
                folderName = if (isVault) "Local Vault" else "Imported PDFs",
                fileSizeBytes = size,
                modifiedAt = if (modified > 0L) modified else now,
                pageCount = pageCount,
                lastOpenedPage = currentPage,
                lastOpenedAt = now,
                sourceType = if (isVault) "VAULT" else "IMPORTED",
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
