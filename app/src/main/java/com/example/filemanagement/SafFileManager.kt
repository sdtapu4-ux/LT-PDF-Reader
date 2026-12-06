package com.example.filemanagement

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class VaultStorageInfo(
    val usedBytes: Long,
    val documentCount: Int,
    val cacheBytes: Long,
    val freeDeviceBytes: Long
)

class SafFileManager(private val context: Context) {

    val vaultDir: File by lazy {
        File(context.filesDir, "lt_pdf_vault").apply { mkdirs() }
    }

    val tempDir: File by lazy {
        File(context.cacheDir, "lt_pdf_temp").apply { mkdirs() }
    }

    val ocrTessDataDir: File by lazy {
        File(context.filesDir, "tessdata").apply { mkdirs() }
    }

    fun takePersistableReadPermission(uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
    }

    fun takePersistableReadWritePermission(uri: Uri) {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }
    }

    fun hasPersistedTreeReadPermission(treeUri: Uri): Boolean {
        return runCatching {
            context.contentResolver.persistedUriPermissions.any {
                it.uri == treeUri && it.isReadPermission
            }
        }.getOrDefault(false)
    }

    fun releasePersistedTreePermission(treeUri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun buildInitialFolderHintUri(folderSegment: String): Uri? {
        return runCatching {
            android.provider.DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:$folderSegment"
            )
        }.getOrNull()
    }

    fun isUriAccessible(uri: Uri): Boolean {
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                File(path).exists()
            } else {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun resolveDisplayName(uri: Uri): String {
        if (uri.scheme == "file") {
            return File(uri.path ?: "document.pdf").name
        }
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document.pdf"
        } catch (_: Exception) {
            "document.pdf"
        }
    }

    fun resolveFileSize(uri: Uri): Long {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).length() } ?: 0L
        }
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0) cursor.getLong(idx) else 0L
                    } else 0L
                } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    fun resolveLastModified(uri: Uri): Long {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).lastModified() } ?: 0L
        }
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    if (idx >= 0) cursor.getLong(idx) else 0L
                } else 0L
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun copyUriToTempFile(uri: Uri, prefix: String = "work_", ext: String = ".pdf"): File =
        withContext(Dispatchers.IO) {
            val outFile = File.createTempFile(prefix, ext, tempDir)
            if (uri.scheme == "file" && uri.path != null) {
                File(uri.path!!).inputStream().use { input ->
                    FileOutputStream(outFile).use { output -> input.copyTo(output) }
                }
            } else {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Cannot read selected file. Permission may have been revoked.")
                input.use { stream ->
                    FileOutputStream(outFile).use { output -> stream.copyTo(output) }
                }
            }
            outFile
        }

    suspend fun copyFileToSafUri(sourceFile: File, destUri: Uri) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(destUri, "wt")
            ?: throw IllegalStateException("Cannot write to selected export destination.")
        output.use { out ->
            FileInputStream(sourceFile).use { input -> input.copyTo(out) }
        }
    }

    suspend fun saveFileToVault(sourceFile: File, desiredName: String): File = withContext(Dispatchers.IO) {
        val safeName = ensureUniqueFilename(vaultDir, sanitizeFilename(desiredName))
        val target = File(vaultDir, safeName)
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
        target
    }

    fun createVaultTempFile(desiredName: String): File {
        val safeName = ensureUniqueFilename(vaultDir, sanitizeFilename(desiredName))
        return File(vaultDir, safeName)
    }

    fun fileToUri(file: File): Uri = Uri.fromFile(file)

    fun toShareableUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun ensureUniqueFilename(directory: File, desiredName: String): String {
        val dotIndex = desiredName.lastIndexOf('.')
        val base = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""
        var candidate = desiredName
        var counter = 1
        while (File(directory, candidate).exists()) {
            candidate = "$base ($counter)$ext"
            counter++
        }
        return candidate
    }

    fun sanitizeFilename(name: String, defaultExt: String = ".pdf"): String {
        val cleaned = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "LT_Document" }
        return if (cleaned.contains('.')) cleaned else "$cleaned$defaultExt"
    }

    suspend fun cleanupTempFiles(maxAgeMs: Long = 3_600_000L) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        tempDir.listFiles()?.forEach { file ->
            if (now - file.lastModified() > maxAgeMs) {
                file.delete()
            }
        }
    }

    suspend fun getStorageInfo(): VaultStorageInfo = withContext(Dispatchers.IO) {
        val vaultFiles = vaultDir.listFiles().orEmpty()
        val used = vaultFiles.sumOf { it.length() }
        val cache = tempDir.listFiles().orEmpty().sumOf { it.length() }
        VaultStorageInfo(
            usedBytes = used,
            documentCount = vaultFiles.size,
            cacheBytes = cache,
            freeDeviceBytes = context.filesDir.usableSpace
        )
    }

    fun sharePdf(uri: Uri, displayName: String) {
        val shareUri = if (uri.scheme == "file" && uri.path != null) {
            toShareableUri(File(uri.path!!))
        } else {
            uri
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share PDF").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun openWithExternalApp(uri: Uri) {
        val viewUri = if (uri.scheme == "file" && uri.path != null) {
            toShareableUri(File(uri.path!!))
        } else {
            uri
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(viewUri, "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open PDF with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    fun printPdf(activityContext: Context, file: File, jobName: String) {
        val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: android.os.Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }
}
