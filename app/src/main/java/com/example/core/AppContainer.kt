package com.example.core

import android.content.Context
import com.example.database.DocumentRepository
import com.example.database.LtPdfDatabase
import com.example.datastore.PreferencesRepository
import com.example.discovery.AndroidMediaStorePdfSource
import com.example.discovery.AndroidPdfMetadataInspector
import com.example.discovery.AndroidTreeDocumentSource
import com.example.discovery.PdfDiscoveryEngine
import com.example.discovery.PdfThumbnailManager
import com.example.filemanagement.SafFileManager
import com.example.ocr.OcrEngine
import com.example.pdfengine.PdfAnnotationExporter
import com.example.pdfengine.PdfCompressorEngine
import com.example.pdfengine.PdfConverterEngine
import com.example.pdfengine.PdfCreationEngine
import com.example.pdfengine.PdfFormsEngine
import com.example.pdfengine.PdfInspectorEngine
import com.example.pdfengine.PdfOrganizerEngine
import com.example.pdfengine.PdfPageCache
import com.example.pdfengine.PdfSecurityEngine
import com.example.scanner.DocumentScannerEngine

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val fileManager: SafFileManager by lazy { SafFileManager(appContext) }
    val database: LtPdfDatabase by lazy { LtPdfDatabase.build(appContext) }
    val repository: DocumentRepository by lazy { DocumentRepository(database, fileManager) }
    val preferences: PreferencesRepository by lazy { PreferencesRepository(appContext) }
    val pageCache: PdfPageCache by lazy { PdfPageCache() }
    val thumbnailManager: PdfThumbnailManager by lazy {
        PdfThumbnailManager(appContext, pageCache, repository)
    }
    val discoveryEngine: PdfDiscoveryEngine by lazy {
        PdfDiscoveryEngine(
            repository = repository,
            fileManager = fileManager,
            preferencesRepository = preferences,
            treeSource = AndroidTreeDocumentSource(appContext, fileManager),
            mediaStoreSource = AndroidMediaStorePdfSource(appContext),
            metadataInspector = AndroidPdfMetadataInspector(appContext)
        )
    }
    val inspectorEngine: PdfInspectorEngine by lazy { PdfInspectorEngine() }
    val creationEngine: PdfCreationEngine by lazy { PdfCreationEngine(appContext) }
    val annotationExporter: PdfAnnotationExporter by lazy { PdfAnnotationExporter() }
    val organizerEngine: PdfOrganizerEngine by lazy { PdfOrganizerEngine() }
    val converterEngine: PdfConverterEngine by lazy { PdfConverterEngine(appContext, creationEngine, pageCache) }
    val compressorEngine: PdfCompressorEngine by lazy { PdfCompressorEngine() }
    val securityEngine: PdfSecurityEngine by lazy { PdfSecurityEngine() }
    val formsEngine: PdfFormsEngine by lazy { PdfFormsEngine() }
    val scannerEngine: DocumentScannerEngine by lazy { DocumentScannerEngine(creationEngine) }
    val ocrEngine: OcrEngine by lazy { OcrEngine(appContext, fileManager) }
}
