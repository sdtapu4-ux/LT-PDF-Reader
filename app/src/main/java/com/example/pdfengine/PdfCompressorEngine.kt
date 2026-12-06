package com.example.pdfengine

import android.graphics.Bitmap
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class CompressionLevel(
    val label: String,
    val jpegQuality: Float,
    val maxImageDimensionPx: Int,
    val stripMetadata: Boolean
) {
    LOW("Low (Best Quality)", 0.86f, 2000, false),
    MEDIUM("Medium (Balanced)", 0.65f, 1300, false),
    HIGH("High (Smallest Size)", 0.44f, 880, true)
}

data class CompressionReport(
    val outputFile: File,
    val originalBytes: Long,
    val compressedBytes: Long,
    val optimizedImageCount: Int
) {
    val savedBytes: Long get() = (originalBytes - compressedBytes).coerceAtLeast(0L)
    val reductionPercent: Int
        get() = if (originalBytes <= 0L) 0 else ((savedBytes * 100.0) / originalBytes).toInt().coerceIn(0, 99)
}

class PdfCompressorEngine {

    suspend fun compressPdf(
        inputFile: File,
        outputFile: File,
        level: CompressionLevel,
        customMaxDimPx: Int? = null,
        stripMetadataOverride: Boolean? = null
    ): CompressionReport = withContext(Dispatchers.IO) {
        val originalBytes = inputFile.length()
        val maxDim = (customMaxDimPx ?: level.maxImageDimensionPx).coerceIn(400, 3000)
        val stripMeta = stripMetadataOverride ?: level.stripMetadata
        var optimizedImages = 0

        PDDocument.load(inputFile).use { doc ->
            if (stripMeta) {
                doc.documentInformation = PDDocumentInformation()
                doc.documentCatalog.metadata = null
            }

            for (page in doc.pages) {
                val resources = page.resources ?: continue
                val names = resources.xObjectNames.toList()
                for (name: COSName in names) {
                    val xobj = runCatching { resources.getXObject(name) }.getOrNull()
                    if (xobj is PDImageXObject) {
                        val bmp = runCatching { xobj.image }.getOrNull() ?: continue
                        val scaled = downscaleIfNeeded(bmp, maxDim)
                        val replacement = JPEGFactory.createFromImage(doc, scaled, level.jpegQuality)
                        resources.put(name, replacement)
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                        optimizedImages++
                    }
                }
            }
            doc.save(outputFile)
        }

        CompressionReport(
            outputFile = outputFile,
            originalBytes = originalBytes,
            compressedBytes = outputFile.length(),
            optimizedImageCount = optimizedImages
        )
    }

    private fun downscaleIfNeeded(source: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDim) return source
        val scale = maxDim.toFloat() / maxSide.toFloat()
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }
}
