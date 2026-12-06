package com.example

import android.app.Application
import android.os.Build
import com.example.core.AppContainer
import com.example.discovery.PdfLibrarySyncWorker
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class LtPdfApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(applicationContext)
        val isRobolectric = "robolectric".equals(Build.FINGERPRINT, ignoreCase = true)
        if (!isRobolectric) {
            runCatching { PdfLibrarySyncWorker.schedulePeriodicSync(applicationContext) }
            appScope.launch {
                container.fileManager.cleanupTempFiles()
                container.discoveryEngine.scanAllNow(inspectMetadataLimit = 40)
            }
        }
    }
}
