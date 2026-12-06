package com.example.discovery

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.database.DocumentRepository
import com.example.pdfengine.PdfPageCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class PdfThumbnailManager(
    private val context: Context,
    private val pageCache: PdfPageCache,
    private val repository: DocumentRepository
) {
    private val thumbDir: File by lazy {
        File(context.cacheDir, "pdf_thumbs").apply { mkdirs() }
    }
    private val renderSemaphore = Semaphore(2)
    private val failedUris = ConcurrentHashMap.newKeySet<String>()

    fun clearFailedCache() {
        failedUris.clear()
    }

    suspend fun getOrCreateThumbnail(
        uriString: String,
        cachedPath: String?,
        knownPageCount: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "thumb:$uriString"
        pageCache.get(cacheKey)?.let { return@withContext it }

        if (!cachedPath.isNullOrBlank()) {
            val diskFile = File(cachedPath)
            if (diskFile.exists() && diskFile.length() > 0L) {
                val decoded = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
                if (decoded != null) {
                    pageCache.put(cacheKey, decoded)
                    return@withContext decoded
                }
            }
        }

        if (uriString in failedUris) return@withContext null

        renderSemaphore.withPermit {
            pageCache.get(cacheKey)?.let { return@withPermit it }
            val outFile = File(thumbDir, "${sha256(uriString)}.jpg")
            if (outFile.exists() && outFile.length() > 0L) {
                val decoded = runCatching { BitmapFactory.decodeFile(outFile.absolutePath) }.getOrNull()
                if (decoded != null) {
                    pageCache.put(cacheKey, decoded)
                    if (cachedPath != outFile.absolutePath) {
                        repository.updateThumbnailPath(uriString, outFile.absolutePath)
                    }
                    return@withPermit decoded
                }
            }

            val uri = Uri.parse(uriString)
            val pfd: ParcelFileDescriptor? = runCatching {
                if (uri.scheme == "file" && uri.path != null) {
                    ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
                } else {
                    context.contentResolver.openFileDescriptor(uri, "r")
                }
            }.getOrNull()

            if (pfd == null) {
                failedUris.add(uriString)
                return@withPermit null
            }

            pfd.use { descriptor ->
                try {
                    PdfRenderer(descriptor).use { renderer ->
                        val count = renderer.pageCount
                        if (count <= 0) {
                            repository.updateInspectedMetadata(uriString, 0, null, isCorrupted = false)
                            failedUris.add(uriString)
                            return@withPermit null
                        }
                        val bitmap = renderer.openPage(0).use { page ->
                            val targetW = 180
                            val aspect = if (page.width <= 0) 1.414f else page.height.toFloat() / page.width.toFloat()
                            val targetH = (targetW * aspect).toInt().coerceIn(140, 280)
                            Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888).apply {
                                eraseColor(Color.WHITE)
                                page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            }
                        }
                        runCatching {
                            FileOutputStream(outFile).use { fos ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                            }
                        }
                        pageCache.put(cacheKey, bitmap)
                        val persistedPath = if (outFile.exists()) outFile.absolutePath else null
                        if (knownPageCount <= 0) {
                            repository.updateInspectedMetadata(uriString, count, persistedPath, isCorrupted = false)
                        } else if (persistedPath != cachedPath) {
                            repository.updateThumbnailPath(uriString, persistedPath)
                        }
                        bitmap
                    }
                } catch (_: SecurityException) {
                    failedUris.add(uriString)
                    null
                } catch (_: Throwable) {
                    repository.updateInspectedMetadata(uriString, 0, null, isCorrupted = true)
                    failedUris.add(uriString)
                    null
                }
            }
        }
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(32)
    }
}
