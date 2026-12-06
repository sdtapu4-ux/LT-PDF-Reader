package com.example

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.database.DiscoveredPdfRecord
import com.example.database.DocumentRepository
import com.example.database.LtPdfDatabase
import com.example.datastore.PreferencesRepository
import com.example.discovery.AndroidTreeDocumentSource
import com.example.discovery.LibraryFilter
import com.example.discovery.LibrarySortOrder
import com.example.discovery.LibraryViewMode
import com.example.discovery.MediaStorePdfSource
import com.example.discovery.PdfDiscoveryEngine
import com.example.discovery.PdfLibrarySyncWorker
import com.example.discovery.PdfMetadataInspector
import com.example.discovery.TreeDocumentSource
import com.example.feature.home.HomeViewModel
import com.example.filemanagement.SafFileManager
import com.example.pdfengine.PdfInspectorEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfDiscoveryTest {

    private lateinit var context: Context
    private lateinit var rootTestDir: File
    private lateinit var downloadsDir: File
    private lateinit var documentsDir: File
    private lateinit var emptyCustomDir: File
    private lateinit var database: LtPdfDatabase
    private lateinit var fileManager: SafFileManager
    private lateinit var repository: DocumentRepository
    private lateinit var preferences: PreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        rootTestDir = File(context.cacheDir, "discovery_test_root").apply {
            deleteRecursively()
            mkdirs()
        }
        downloadsDir = File(rootTestDir, "Download").apply { mkdirs() }
        documentsDir = File(rootTestDir, "Documents").apply { mkdirs() }
        emptyCustomDir = File(rootTestDir, "EmptyCustom").apply { mkdirs() }

        database = Room.inMemoryDatabaseBuilder(context, LtPdfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        fileManager = SafFileManager(context).also {
            it.vaultDir.listFiles()?.forEach { f -> f.deleteRecursively() }
        }
        repository = DocumentRepository(database, fileManager)
        preferences = PreferencesRepository(context)
    }

    @After
    fun tearDown() {
        database.close()
        rootTestDir.deleteRecursively()
    }

    private fun writePdf(file: File, pageCount: Int = 2) {
        file.parentFile?.mkdirs()
        PDDocument().use { doc ->
            repeat(pageCount) { doc.addPage(PDPage()) }
            doc.save(file)
        }
    }

    private fun buildEngine(
        treeSource: TreeDocumentSource = AndroidTreeDocumentSource(context, fileManager),
        mediaSource: MediaStorePdfSource = object : MediaStorePdfSource {
            override suspend fun scanMediaStorePdfs(): List<DiscoveredPdfRecord> = emptyList()
        }
    ): PdfDiscoveryEngine {
        val jvmMetadataInspector = object : PdfMetadataInspector {
            override suspend fun inspectPageCount(uri: Uri): Int? {
                val path = uri.path ?: return null
                val f = File(path)
                if (!f.exists()) return null
                return runCatching {
                    PDDocument.load(f).use { it.numberOfPages }
                }.getOrNull()
            }
        }
        return PdfDiscoveryEngine(
            repository = repository,
            fileManager = fileManager,
            preferencesRepository = preferences,
            treeSource = treeSource,
            mediaStoreSource = mediaSource,
            metadataInspector = jvmMetadataInspector
        )
    }

    @Test
    fun discoversDownloadsDocumentsNestedFoldersAndDuplicateFilenamesWithoutDuplicates() = runBlocking {
        writePdf(File(downloadsDir, "receipts/invoice.pdf"), pageCount = 3)
        writePdf(File(documentsDir, "books/invoice.pdf"), pageCount = 5)
        writePdf(File(documentsDir, "manual.pdf"), pageCount = 1)

        val engine = buildEngine()
        val downloadsUri = Uri.fromFile(downloadsDir)
        val documentsUri = Uri.fromFile(documentsDir)

        engine.authorizeAndScanFolder(downloadsUri, preferredCategory = "DOWNLOADS")
        engine.authorizeAndScanFolder(documentsUri, preferredCategory = "DOCUMENTS")
        val firstScan = engine.scanAllNow(inspectMetadataLimit = 50)

        assertEquals(3, firstScan.pdfsDiscovered)
        val docs = repository.activeDocuments.first()
        assertEquals(3, docs.size)
        // Duplicate filename across different folders must both remain indexed with distinct URIs
        assertEquals(2, docs.count { it.displayName == "invoice.pdf" })
        assertTrue(docs.any { it.folderName == "receipts" && it.pageCount == 3 })
        assertTrue(docs.any { it.folderName == "books" && it.pageCount == 5 })
        assertTrue(docs.any { it.folderName == "Documents" && it.displayName == "manual.pdf" })

        // Rescanning must not duplicate records
        val secondScan = engine.scanAllNow(inspectMetadataLimit = 50)
        assertEquals(3, secondScan.pdfsDiscovered)
        assertEquals(3, repository.activeDocuments.first().size)
    }

    @Test
    fun refreshDetectsNewDeletedAndModifiedPdfsWhilePreservingFavorites() = runBlocking {
        val invoiceFile = File(downloadsDir, "invoice.pdf")
        val obsoleteFile = File(documentsDir, "old_notes.pdf")
        writePdf(invoiceFile, pageCount = 2)
        writePdf(obsoleteFile, pageCount = 1)

        val engine = buildEngine()
        engine.authorizeAndScanFolder(Uri.fromFile(downloadsDir), "DOWNLOADS")
        engine.authorizeAndScanFolder(Uri.fromFile(documentsDir), "DOCUMENTS")
        engine.scanAllNow(inspectMetadataLimit = 50)

        val initialDocs = repository.activeDocuments.first()
        assertEquals(2, initialDocs.size)
        val favDoc = initialDocs.first { it.displayName == "invoice.pdf" }
        repository.toggleFavorite(favDoc)

        // Newly downloaded PDF + deleted PDF
        val newTicket = File(downloadsDir, "train_ticket.pdf")
        writePdf(newTicket, pageCount = 4)
        assertTrue(obsoleteFile.delete())

        engine.scanAllNow(inspectMetadataLimit = 50)
        val syncedDocs = repository.activeDocuments.first()
        assertEquals(2, syncedDocs.size)
        assertTrue(syncedDocs.any { it.displayName == "train_ticket.pdf" && it.pageCount == 4 })
        assertFalse(syncedDocs.any { it.displayName == "old_notes.pdf" })
        assertTrue(syncedDocs.first { it.displayName == "invoice.pdf" }.isFavorite)
    }

    @Test
    fun handlesRevokedPermissionsEmptyFoldersAndCorruptedPdfsGracefully() = runBlocking {
        val corruptPdf = File(downloadsDir, "broken.pdf").apply {
            writeText("NOT_A_VALID_PDF_HEADER")
        }
        assertTrue(corruptPdf.exists())

        var allowCustomAccess = true
        val customTreeUri = Uri.parse("content://com.example.fake.provider/tree/secret_folder")
        val realSource = AndroidTreeDocumentSource(context, fileManager)
        val mixedSource = object : TreeDocumentSource {
            override fun isTreeAccessible(treeUri: Uri): Boolean {
                return if (treeUri == customTreeUri) allowCustomAccess else realSource.isTreeAccessible(treeUri)
            }

            override fun resolveTreeDisplayName(treeUri: Uri): String {
                return if (treeUri == customTreeUri) "SecretFolder" else realSource.resolveTreeDisplayName(treeUri)
            }

            override suspend fun scanTreePdfs(
                treeUri: Uri,
                rootDisplayName: String,
                onPdfFound: (Int) -> Unit
            ): List<DiscoveredPdfRecord> {
                if (treeUri == customTreeUri) {
                    if (!allowCustomAccess) throw SecurityException("Revoked")
                    return emptyList()
                }
                return realSource.scanTreePdfs(treeUri, rootDisplayName, onPdfFound)
            }
        }

        val engine = buildEngine(treeSource = mixedSource)
        engine.authorizeAndScanFolder(Uri.fromFile(downloadsDir), "DOWNLOADS")
        engine.authorizeAndScanFolder(Uri.fromFile(emptyCustomDir), "CUSTOM")
        engine.authorizeAndScanFolder(customTreeUri, "CUSTOM")

        // Simulate user revoking SAF permission from system settings
        allowCustomAccess = false
        val scanResult = engine.scanAllNow(inspectMetadataLimit = 50)

        assertEquals(1, scanResult.revokedFolders.size)
        assertEquals("SecretFolder", scanResult.revokedFolders.first().displayName)
        assertFalse(repository.getAuthorizedFolders().first { it.treeUriString == customTreeUri.toString() }.hasAccess)

        val brokenEntity = repository.activeDocuments.first().first { it.displayName == "broken.pdf" }
        assertTrue(brokenEntity.isCorrupted)
    }

    @Test
    fun homeViewModelFilteringSortingAndGridModeWorkEndToEnd() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            withTimeout(15_000L) {
                val dlSmall = File(downloadsDir, "alpha_small.pdf").also { writePdf(it, 1) }
                val dlLarge = File(downloadsDir, "zeta_large.pdf").also { writePdf(it, 8) }
                val docMid = File(documentsDir, "beta_doc.pdf").also { writePdf(it, 3) }
                dlSmall.setLastModified(1_000_000L)
                docMid.setLastModified(2_000_000L)
                dlLarge.setLastModified(3_000_000L)

                val engine = buildEngine()
                engine.authorizeAndScanFolder(Uri.fromFile(downloadsDir), "DOWNLOADS")
                engine.authorizeAndScanFolder(Uri.fromFile(documentsDir), "DOCUMENTS")
                engine.scanAllNow(inspectMetadataLimit = 50)

                val vm = HomeViewModel(
                    repository = repository,
                    fileManager = fileManager,
                    inspectorEngine = PdfInspectorEngine(),
                    discoveryEngine = engine,
                    preferencesRepository = preferences
                )

                val initialState = vm.uiState.first { it.totalPdfCount == 3 }
                assertEquals(3, initialState.documents.size)
                assertEquals(LibraryViewMode.LIST, initialState.viewMode)

                vm.toggleViewMode()
                assertEquals(LibraryViewMode.GRID, vm.uiState.first { it.viewMode == LibraryViewMode.GRID }.viewMode)

                vm.setSortOrder(LibrarySortOrder.NAME_ASC)
                val sortedByName = vm.uiState.first {
                    it.sortOrder == LibrarySortOrder.NAME_ASC && it.documents.size == 3
                }
                assertEquals(
                    listOf("alpha_small.pdf", "beta_doc.pdf", "zeta_large.pdf"),
                    sortedByName.documents.map { it.displayName }
                )

                vm.setSortOrder(LibrarySortOrder.SIZE_DESC)
                val sortedBySize = vm.uiState.first {
                    it.sortOrder == LibrarySortOrder.SIZE_DESC && it.documents.size == 3
                }
                assertEquals("zeta_large.pdf", sortedBySize.documents.first().displayName)

                vm.selectFilter(LibraryFilter.DOWNLOADS)
                val downloadsOnly = vm.uiState.first {
                    it.selectedFilter == LibraryFilter.DOWNLOADS && it.documents.size == 2
                }
                assertTrue(downloadsOnly.documents.none { it.displayName == "beta_doc.pdf" })

                vm.selectFilter(LibraryFilter.ALL)
                vm.onSearchQueryChange("beta")
                val searched = vm.uiState.first {
                    it.searchQuery == "beta" && it.documents.size == 1
                }
                assertEquals("beta_doc.pdf", searched.documents.single().displayName)
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun backgroundWorkManagerSyncRunsCleanly() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val worker = TestListenableWorkerBuilder<PdfLibrarySyncWorker>(context).build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }
}
