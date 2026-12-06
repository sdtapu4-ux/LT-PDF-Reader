package com.example.discovery

import android.content.ContentUris
import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.database.AuthorizedFolderEntity
import com.example.database.DiscoveredPdfRecord
import com.example.database.DocumentRepository
import com.example.datastore.PreferencesRepository
import com.example.filemanagement.SafFileManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

interface TreeDocumentSource {
    fun isTreeAccessible(treeUri: Uri): Boolean
    fun resolveTreeDisplayName(treeUri: Uri): String
    suspend fun scanTreePdfs(
        treeUri: Uri,
        rootDisplayName: String,
        onPdfFound: (Int) -> Unit = {}
    ): List<DiscoveredPdfRecord>
}

interface MediaStorePdfSource {
    suspend fun scanMediaStorePdfs(): List<DiscoveredPdfRecord>
}

interface PdfMetadataInspector {
    suspend fun inspectPageCount(uri: Uri): Int?
}

class AndroidTreeDocumentSource(
    private val context: Context,
    private val fileManager: SafFileManager
) : TreeDocumentSource {

    override fun isTreeAccessible(treeUri: Uri): Boolean {
        if (treeUri.scheme == "file") {
            val path = treeUri.path ?: return false
            val f = File(path)
            return f.exists() && f.isDirectory && f.canRead()
        }
        if (!fileManager.hasPersistedTreeReadPermission(treeUri)) {
            return false
        }
        return runCatching {
            val doc = DocumentFile.fromTreeUri(context, treeUri)
            doc != null && doc.exists() && doc.canRead()
        }.getOrDefault(false)
    }

    override fun resolveTreeDisplayName(treeUri: Uri): String {
        if (treeUri.scheme == "file") {
            return File(treeUri.path ?: "Folder").name.ifBlank { "Folder" }
        }
        val docName = runCatching {
            DocumentFile.fromTreeUri(context, treeUri)?.name
        }.getOrNull()
        if (!docName.isNullOrBlank()) return docName

        val decoded = Uri.decode(treeUri.toString())
        val afterColon = decoded.substringAfterLast(':', missingDelimiterValue = "")
        if (afterColon.isNotBlank()) {
            return afterColon.substringAfterLast('/').ifBlank { afterColon }
        }
        return "Authorized Folder"
    }

    override suspend fun scanTreePdfs(
        treeUri: Uri,
        rootDisplayName: String,
        onPdfFound: (Int) -> Unit
    ): List<DiscoveredPdfRecord> = withContext(Dispatchers.IO) {
        if (treeUri.scheme == "file") {
            val dir = File(treeUri.path ?: return@withContext emptyList())
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) {
                throw SecurityException("Directory is not accessible: $treeUri")
            }
            return@withContext scanLocalDirectory(
                rootDir = dir,
                parentFolderUri = treeUri.toString(),
                rootDisplayName = rootDisplayName,
                sourceType = "SAF",
                onPdfFound = onPdfFound
            )
        }

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId != null) {
            val cursorResult = runCatching {
                scanViaDocumentsContract(treeUri, rootDocId, rootDisplayName, onPdfFound)
            }
            if (cursorResult.isSuccess) {
                return@withContext cursorResult.getOrThrow()
            } else {
                val err = cursorResult.exceptionOrNull()
                if (err is SecurityException || err is CancellationException) throw err
            }
        }

        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Unsupported document provider for $treeUri")
        if (!rootDoc.exists() || !rootDoc.canRead()) {
            throw SecurityException("Permission revoked for $treeUri")
        }
        scanViaDocumentFile(treeUri, rootDoc, rootDisplayName, onPdfFound)
    }

    private suspend fun scanViaDocumentsContract(
        treeUri: Uri,
        rootDocId: String,
        rootDisplayName: String,
        onPdfFound: (Int) -> Unit
    ): List<DiscoveredPdfRecord> {
        val results = ArrayList<DiscoveredPdfRecord>()
        val seenUris = HashSet<String>()
        val visitedDocIds = HashSet<String>()
        val queue = ArrayDeque<Triple<String, String, Int>>()
        queue.addLast(Triple(rootDocId, rootDisplayName, 0))

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (docId, folderName, depth) = queue.removeFirst()
            if (depth > MAX_RECURSION_DEPTH || !visitedDocIds.add(docId)) continue

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
                ?: if (depth == 0) throw UnsupportedOperationException("Null children cursor") else continue

            cursor.use { c ->
                val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (c.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val childId = if (idIdx >= 0) c.getString(idIdx) else null
                    if (childId.isNullOrBlank()) continue
                    val name = (if (nameIdx >= 0) c.getString(nameIdx) else null) ?: "document.pdf"
                    val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        queue.addLast(Triple(childId, name, depth + 1))
                    } else if (isPdfFile(name, mime)) {
                        val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else 0L
                        val modified = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) else System.currentTimeMillis()
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId).toString()
                        if (seenUris.add(docUri)) {
                            results.add(
                                DiscoveredPdfRecord(
                                    uriString = docUri,
                                    displayName = name,
                                    fileSizeBytes = size,
                                    modifiedAt = modified,
                                    parentFolderUri = treeUri.toString(),
                                    folderName = folderName,
                                    sourceType = "SAF"
                                )
                            )
                            onPdfFound(results.size)
                        }
                    }
                }
            }
        }
        return results
    }

    private suspend fun scanViaDocumentFile(
        treeUri: Uri,
        rootDoc: DocumentFile,
        rootDisplayName: String,
        onPdfFound: (Int) -> Unit
    ): List<DiscoveredPdfRecord> {
        val results = ArrayList<DiscoveredPdfRecord>()
        val seenUris = HashSet<String>()
        val visitedUris = HashSet<String>()
        val queue = ArrayDeque<Triple<DocumentFile, String, Int>>()
        queue.addLast(Triple(rootDoc, rootDisplayName, 0))

        while (queue.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (dir, folderName, depth) = queue.removeFirst()
            val dirUri = dir.uri.toString()
            if (depth > MAX_RECURSION_DEPTH || !visitedUris.add(dirUri)) continue

            val children = runCatching { dir.listFiles() }.getOrElse { emptyArray() }
            for (child in children) {
                currentCoroutineContext().ensureActive()
                val name = child.name ?: continue
                if (child.isDirectory) {
                    queue.addLast(Triple(child, name, depth + 1))
                } else if (isPdfFile(name, child.type)) {
                    val uriStr = child.uri.toString()
                    if (seenUris.add(uriStr)) {
                        results.add(
                            DiscoveredPdfRecord(
                                uriString = uriStr,
                                displayName = name,
                                fileSizeBytes = child.length(),
                                modifiedAt = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                                parentFolderUri = treeUri.toString(),
                                folderName = folderName,
                                sourceType = "SAF"
                            )
                        )
                        onPdfFound(results.size)
                    }
                }
            }
        }
        return results
    }

    companion object {
        private const val MAX_RECURSION_DEPTH = 20

        fun isPdfFile(name: String?, mimeType: String?): Boolean {
            if (mimeType.equals("application/pdf", ignoreCase = true)) return true
            return name?.endsWith(".pdf", ignoreCase = true) == true
        }

        suspend fun scanLocalDirectory(
            rootDir: File,
            parentFolderUri: String?,
            rootDisplayName: String,
            sourceType: String,
            onPdfFound: (Int) -> Unit = {}
        ): List<DiscoveredPdfRecord> {
            val results = ArrayList<DiscoveredPdfRecord>()
            val seenPaths = HashSet<String>()
            val queue = ArrayDeque<Triple<File, String, Int>>()
            queue.addLast(Triple(rootDir, rootDisplayName, 0))

            while (queue.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val (dir, folderName, depth) = queue.removeFirst()
                if (depth > MAX_RECURSION_DEPTH) continue
                val canonical = runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath }
                if (!seenPaths.add("DIR:$canonical")) continue

                val files = dir.listFiles() ?: continue
                for (child in files) {
                    currentCoroutineContext().ensureActive()
                    if (child.isDirectory) {
                        queue.addLast(Triple(child, child.name.ifBlank { folderName }, depth + 1))
                    } else if (child.isFile && child.name.endsWith(".pdf", ignoreCase = true)) {
                        val fileCanonical = runCatching { child.canonicalPath }.getOrElse { child.absolutePath }
                        if (seenPaths.add(fileCanonical)) {
                            results.add(
                                DiscoveredPdfRecord(
                                    uriString = Uri.fromFile(child).toString(),
                                    displayName = child.name,
                                    fileSizeBytes = child.length(),
                                    modifiedAt = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                                    parentFolderUri = parentFolderUri,
                                    folderName = folderName,
                                    sourceType = sourceType
                                )
                            )
                            onPdfFound(results.size)
                        }
                    }
                }
            }
            return results
        }
    }
}

class AndroidMediaStorePdfSource(
    private val context: Context
) : MediaStorePdfSource {

    override suspend fun scanMediaStorePdfs(): List<DiscoveredPdfRecord> = withContext(Dispatchers.IO) {
        val records = LinkedHashMap<String, DiscoveredPdfRecord>()
        queryMediaStoreCollection(MediaStore.Files.getContentUri("external"), records)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            queryMediaStoreCollection(MediaStore.Downloads.EXTERNAL_CONTENT_URI, records)
        }
        records.values.toList()
    }

    private fun queryMediaStoreCollection(
        collectionUri: Uri,
        records: MutableMap<String, DiscoveredPdfRecord>
    ) {
        runCatching {
            val projection = buildList {
                add(MediaStore.Files.FileColumns._ID)
                add(MediaStore.Files.FileColumns.DISPLAY_NAME)
                add(MediaStore.Files.FileColumns.SIZE)
                add(MediaStore.Files.FileColumns.DATE_MODIFIED)
                add(MediaStore.Files.FileColumns.MIME_TYPE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.MediaColumns.RELATIVE_PATH)
                    add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                }
            }.toTypedArray()

            val selection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ?"
            val selectionArgs = arrayOf("application/pdf")
            val sortOrder = "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"

            context.contentResolver.query(
                collectionUri,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                val bucketIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                } else -1

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val itemUri = ContentUris.withAppendedId(collectionUri, id)
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: continue
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val modSec = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val modifiedMs = if (modSec > 0L) modSec * 1000L else System.currentTimeMillis()
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx) else null
                    val bucket = if (bucketIdx >= 0) cursor.getString(bucketIdx) else null
                    val folderName = resolveMediaFolderName(relPath, bucket)

                    records.putIfAbsent(
                        itemUri.toString(),
                        DiscoveredPdfRecord(
                            uriString = itemUri.toString(),
                            displayName = name,
                            fileSizeBytes = size,
                            modifiedAt = modifiedMs,
                            parentFolderUri = null,
                            folderName = folderName,
                            sourceType = "MEDIASTORE"
                        )
                    )
                }
            }
        }
    }

    private fun resolveMediaFolderName(relativePath: String?, bucketName: String?): String {
        val rel = relativePath?.trim('/')?.substringAfterLast('/')
        return when {
            !rel.isNullOrBlank() -> rel
            !bucketName.isNullOrBlank() -> bucketName
            else -> "Device Storage"
        }
    }
}

class AndroidPdfMetadataInspector(
    private val context: Context
) : PdfMetadataInspector {

    override suspend fun inspectPageCount(uri: Uri): Int? = withContext(Dispatchers.IO) {
        val pfd: ParcelFileDescriptor? = try {
            if (uri.scheme == "file" && uri.path != null) {
                ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        } catch (_: Exception) {
            null
        }
        pfd?.use { descriptor ->
            try {
                PdfRenderer(descriptor).use { renderer ->
                    renderer.pageCount
                }
            } catch (_: SecurityException) {
                0
            } catch (_: Throwable) {
                null
            }
        }
    }
}

class PdfDiscoveryEngine(
    private val repository: DocumentRepository,
    private val fileManager: SafFileManager,
    private val preferencesRepository: PreferencesRepository,
    private val treeSource: TreeDocumentSource,
    private val mediaStoreSource: MediaStorePdfSource,
    private val metadataInspector: PdfMetadataInspector,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val scanMutex = Mutex()
    private var activeScanJob: Job? = null

    private val _scanProgress = MutableStateFlow(ScanProgressState())
    val scanProgress: StateFlow<ScanProgressState> = _scanProgress.asStateFlow()

    fun classifyFolderCategory(treeUri: Uri, displayName: String): String {
        val combined = "${Uri.decode(treeUri.toString())} $displayName".lowercase()
        return when {
            combined.contains("download") -> "DOWNLOADS"
            combined.contains("document") -> "DOCUMENTS"
            else -> "CUSTOM"
        }
    }

    suspend fun authorizeAndScanFolder(treeUri: Uri, preferredCategory: String? = null): AuthorizedFolderEntity {
        fileManager.takePersistableReadPermission(treeUri)
        val displayName = treeSource.resolveTreeDisplayName(treeUri)
        val category = preferredCategory ?: classifyFolderCategory(treeUri, displayName)
        val folder = AuthorizedFolderEntity(
            treeUriString = treeUri.toString(),
            displayName = displayName,
            category = category,
            hasAccess = true,
            addedAt = System.currentTimeMillis()
        )
        repository.upsertAuthorizedFolder(folder)
        preferencesRepository.setHasCompletedFirstRunSetup(true)
        triggerScan(forceRestart = true)
        return folder
    }

    suspend fun removeAuthorizedFolder(treeUriString: String) {
        runCatching { fileManager.releasePersistedTreePermission(Uri.parse(treeUriString)) }
        repository.removeAuthorizedFolder(treeUriString, removeAssociatedDocs = true)
    }

    fun triggerScan(forceRestart: Boolean = false, inspectMetadataLimit: Int = 60): Job {
        val current = activeScanJob
        if (current != null && current.isActive && !forceRestart) {
            return current
        }
        val newJob = scope.launch {
            if (forceRestart && current != null && current.isActive) {
                current.cancelAndJoin()
            }
            scanAllNow(inspectMetadataLimit = inspectMetadataLimit)
        }
        activeScanJob = newJob
        return newJob
    }

    suspend fun scanAllNow(inspectMetadataLimit: Int = 60): ScanProgressState {
        return scanMutex.withLock {
            withContext(ioDispatcher) {
                val authorizedFolders = repository.getAuthorizedFolders()
                val totalSteps = authorizedFolders.size + 2
                var completedSteps = 0
                var discoveredTotal = 0
                val revokedList = ArrayList<AuthorizedFolderEntity>()
                val errorList = ArrayList<String>()

                _scanProgress.value = ScanProgressState(
                    isScanning = true,
                    foldersScanned = 0,
                    totalFolders = totalSteps,
                    pdfsDiscovered = 0,
                    currentFolderName = "Checking authorized folders..."
                )

                for (folder in authorizedFolders) {
                    currentCoroutineContext().ensureActive()
                    _scanProgress.value = _scanProgress.value.copy(
                        currentFolderName = folder.displayName,
                        foldersScanned = completedSteps
                    )
                    val treeUri = Uri.parse(folder.treeUriString)
                    if (!treeSource.isTreeAccessible(treeUri)) {
                        repository.updateAuthorizedFolderAccess(folder.treeUriString, hasAccess = false)
                        revokedList.add(folder.copy(hasAccess = false))
                        errorList.add("Access revoked for ${folder.displayName}")
                        completedSteps++
                        continue
                    }

                    try {
                        val records = treeSource.scanTreePdfs(treeUri, folder.displayName) { countSoFar ->
                            _scanProgress.value = _scanProgress.value.copy(
                                pdfsDiscovered = discoveredTotal + countSoFar
                            )
                        }
                        repository.syncScopeDocuments(
                            discovered = records,
                            parentFolderUriScope = folder.treeUriString
                        )
                        val now = System.currentTimeMillis()
                        repository.updateAuthorizedFolderScanStats(
                            treeUriString = folder.treeUriString,
                            hasAccess = true,
                            pdfCount = records.size,
                            scannedAt = now
                        )
                        discoveredTotal += records.size
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (se: SecurityException) {
                        repository.updateAuthorizedFolderAccess(folder.treeUriString, hasAccess = false)
                        revokedList.add(folder.copy(hasAccess = false))
                        errorList.add("Permission lost for ${folder.displayName}: ${se.message ?: "Access denied"}")
                    } catch (e: Exception) {
                        errorList.add("Could not scan ${folder.displayName}: ${e.message ?: "Provider error"}")
                    }
                    completedSteps++
                }

                currentCoroutineContext().ensureActive()
                _scanProgress.value = _scanProgress.value.copy(
                    currentFolderName = "MediaStore Index",
                    foldersScanned = completedSteps
                )
                try {
                    val mediaPdfs = mediaStoreSource.scanMediaStorePdfs()
                    repository.syncScopeDocuments(
                        discovered = mediaPdfs,
                        sourceTypeScope = "MEDIASTORE"
                    )
                    discoveredTotal += mediaPdfs.size
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    errorList.add("MediaStore scan skipped: ${e.message ?: "Unavailable"}")
                }
                completedSteps++

                currentCoroutineContext().ensureActive()
                _scanProgress.value = _scanProgress.value.copy(
                    currentFolderName = "Local Vault",
                    foldersScanned = completedSteps
                )
                try {
                    val vaultPdfs = AndroidTreeDocumentSource.scanLocalDirectory(
                        rootDir = fileManager.vaultDir,
                        parentFolderUri = null,
                        rootDisplayName = "Local Vault",
                        sourceType = "VAULT"
                    )
                    repository.syncScopeDocuments(
                        discovered = vaultPdfs,
                        sourceTypeScope = "VAULT"
                    )
                    discoveredTotal += vaultPdfs.size
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    errorList.add("Vault scan issue: ${e.message ?: "IO error"}")
                }
                completedSteps++

                val allDocs = repository.getAllDocumentsSnapshot()
                val missingImported = allDocs
                    .filter { it.sourceType == "IMPORTED" && !fileManager.isUriAccessible(Uri.parse(it.uriString)) }
                    .map { it.uriString }
                if (missingImported.isNotEmpty()) {
                    repository.removeDocumentsByUris(missingImported)
                }

                if (inspectMetadataLimit > 0) {
                    val needsInspection = repository.getAllDocumentsSnapshot()
                        .filter { it.pageCount <= 0 && !it.isCorrupted }
                        .take(inspectMetadataLimit)
                    for (doc in needsInspection) {
                        currentCoroutineContext().ensureActive()
                        val uri = Uri.parse(doc.uriString)
                        val count = metadataInspector.inspectPageCount(uri)
                        if (count == null) {
                            repository.updateInspectedMetadata(doc.uriString, 0, doc.thumbnailPath, isCorrupted = true)
                        } else if (count != doc.pageCount || doc.isCorrupted) {
                            repository.updateInspectedMetadata(doc.uriString, count, doc.thumbnailPath, isCorrupted = false)
                        }
                    }
                }

                val finishedAt = System.currentTimeMillis()
                preferencesRepository.setLastLibraryScanAt(finishedAt)

                val finalState = ScanProgressState(
                    isScanning = false,
                    foldersScanned = totalSteps,
                    totalFolders = totalSteps,
                    pdfsDiscovered = repository.getAllDocumentsSnapshot().count { !it.isTrashed },
                    currentFolderName = "",
                    revokedFolders = revokedList,
                    errors = errorList,
                    lastScanCompletedAt = finishedAt
                )
                _scanProgress.value = finalState
                finalState
            }
        }
    }
}
