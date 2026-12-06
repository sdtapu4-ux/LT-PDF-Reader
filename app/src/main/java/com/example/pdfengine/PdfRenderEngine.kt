package com.example.pdfengine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.datastore.ReaderThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

interface PdfPageRenderBackend : Closeable {
    val pageCount: Int
    suspend fun getPageAspectRatio(pageIndex: Int): Float
    suspend fun renderPage(
        docKey: String,
        pageIndex: Int,
        targetWidthPx: Int,
        themeMode: ReaderThemeMode = ReaderThemeMode.DAY,
        rotationDegrees: Int = 0
    ): Bitmap
    suspend fun renderThumbnail(docKey: String, pageIndex: Int, widthPx: Int = 220): Bitmap
}

class AndroidPdfRendererBackend(
    private val file: File,
    private val pageCache: PdfPageCache
) : PdfPageRenderBackend {

    private val mutex = Mutex()
    private var descriptor: ParcelFileDescriptor? =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private var renderer: PdfRenderer? = descriptor?.let { PdfRenderer(it) }

    override val pageCount: Int
        get() = renderer?.pageCount ?: 0

    override suspend fun getPageAspectRatio(pageIndex: Int): Float = withContext(Dispatchers.IO) {
        mutex.withLock {
            val r = renderer ?: return@withLock 0.707f
            if (pageIndex !in 0 until r.pageCount) return@withLock 0.707f
            r.openPage(pageIndex).use { page ->
                if (page.height == 0) 0.707f else page.width.toFloat() / page.height.toFloat()
            }
        }
    }

    override suspend fun renderPage(
        docKey: String,
        pageIndex: Int,
        targetWidthPx: Int,
        themeMode: ReaderThemeMode,
        rotationDegrees: Int
    ): Bitmap = withContext(Dispatchers.IO) {
        val safeWidth = targetWidthPx.coerceIn(240, 2200)
        val cacheKey = "$docKey:p$pageIndex:w$safeWidth:${themeMode.name}:r$rotationDegrees"
        pageCache.get(cacheKey)?.let { return@withContext it }

        mutex.withLock {
            pageCache.get(cacheKey)?.let { return@withLock it }
            val r = renderer ?: throw IllegalStateException("PDF renderer is closed")
            if (pageIndex !in 0 until r.pageCount) {
                throw IndexOutOfBoundsException("Invalid page index $pageIndex")
            }
            r.openPage(pageIndex).use { page ->
                val aspect = if (page.width == 0) 1.414f else page.height.toFloat() / page.width.toFloat()
                val rawWidth = safeWidth
                val rawHeight = (rawWidth * aspect).toInt().coerceIn(240, 3200)
                val baseBitmap = Bitmap.createBitmap(rawWidth, rawHeight, Bitmap.Config.ARGB_8888)
                baseBitmap.eraseColor(Color.WHITE)
                page.render(baseBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                val themedBitmap = applyThemeAndRotation(baseBitmap, themeMode, rotationDegrees)
                if (themedBitmap !== baseBitmap) {
                    baseBitmap.recycle()
                }
                pageCache.put(cacheKey, themedBitmap)
                themedBitmap
            }
        }
    }

    override suspend fun renderThumbnail(
        docKey: String,
        pageIndex: Int,
        widthPx: Int
    ): Bitmap = renderPage(
        docKey = docKey,
        pageIndex = pageIndex,
        targetWidthPx = widthPx.coerceIn(120, 360),
        themeMode = ReaderThemeMode.DAY,
        rotationDegrees = 0
    )

    private fun applyThemeAndRotation(
        source: Bitmap,
        themeMode: ReaderThemeMode,
        rotationDegrees: Int
    ): Bitmap {
        val normalizedRot = ((rotationDegrees % 360) + 360) % 360
        if (themeMode == ReaderThemeMode.DAY && normalizedRot == 0) return source

        val swapDims = normalizedRot == 90 || normalizedRot == 270
        val outW = if (swapDims) source.height else source.width
        val outH = if (swapDims) source.width else source.height
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when (themeMode) {
            ReaderThemeMode.NIGHT -> {
                val invertMatrix = ColorMatrix(
                    floatArrayOf(
                        -0.92f, 0f, 0f, 0f, 240f,
                        0f, -0.92f, 0f, 0f, 242f,
                        0f, 0f, -0.88f, 0f, 248f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                paint.colorFilter = ColorMatrixColorFilter(invertMatrix)
            }
            ReaderThemeMode.SEPIA -> {
                val sepiaMatrix = ColorMatrix(
                    floatArrayOf(
                        0.95f, 0f, 0f, 0f, 0f,
                        0f, 0.90f, 0f, 0f, 0f,
                        0f, 0f, 0.78f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                paint.colorFilter = ColorMatrixColorFilter(sepiaMatrix)
            }
            ReaderThemeMode.DAY -> Unit
        }

        if (normalizedRot != 0) {
            canvas.save()
            canvas.translate(outW / 2f, outH / 2f)
            canvas.rotate(normalizedRot.toFloat())
            canvas.drawBitmap(source, -source.width / 2f, -source.height / 2f, paint)
            canvas.restore()
        } else {
            canvas.drawBitmap(source, 0f, 0f, paint)
        }
        return out
    }

    override fun close() {
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null
        descriptor = null
    }
}
