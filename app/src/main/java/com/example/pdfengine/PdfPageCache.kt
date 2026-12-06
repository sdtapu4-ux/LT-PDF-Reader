package com.example.pdfengine

import android.graphics.Bitmap
import android.util.LruCache

class PdfPageCache {
    private val maxCacheBytes: Int = run {
        val maxAppMemKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val targetKb = (maxAppMemKb / 10).coerceIn(8 * 1024, 36 * 1024)
        targetKb
    }

    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    fun get(key: String): Bitmap? = cache.get(key)?.takeIf { !it.isRecycled }

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    fun clearForDocument(docKey: String) {
        cache.snapshot().keys
            .filter { it.startsWith(docKey) }
            .forEach { cache.remove(it) }
    }

    fun evictAll() {
        cache.evictAll()
    }
}
