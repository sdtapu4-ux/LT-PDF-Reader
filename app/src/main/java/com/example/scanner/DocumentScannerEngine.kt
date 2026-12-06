package com.example.scanner

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import com.example.pdfengine.CreatePdfConfig
import com.example.pdfengine.PdfCreationEngine
import com.example.pdfengine.PdfPageSize
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

enum class ScanEnhancementFilter(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Auto Enhance"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("Crisp B&W")
}

data class ScanQuadCorners(
    val topLeftX: Float = 0.06f,
    val topLeftY: Float = 0.06f,
    val topRightX: Float = 0.94f,
    val topRightY: Float = 0.06f,
    val bottomRightX: Float = 0.94f,
    val bottomRightY: Float = 0.94f,
    val bottomLeftX: Float = 0.06f,
    val bottomLeftY: Float = 0.94f
)

data class ScannedPageItem(
    val id: String,
    val rawImageFile: File,
    val processedImageFile: File,
    val corners: ScanQuadCorners = ScanQuadCorners(),
    val rotationDegrees: Int = 0,
    val filter: ScanEnhancementFilter = ScanEnhancementFilter.ENHANCED,
    val brightness: Float = 0f, // -50f .. +50f
    val contrast: Float = 1.12f  // 0.7f .. 1.8f
)

data class OcrWordBox(
    val text: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

class DocumentScannerEngine(
    private val creationEngine: PdfCreationEngine
) {

    /**
     * Heuristic edge detection estimating document boundary inset from image luminance contrast.
     */
    suspend fun detectDocumentCorners(source: Bitmap): ScanQuadCorners = withContext(Dispatchers.Default) {
        val sampleW = 96
        val sampleH = 128
        val small = Bitmap.createScaledBitmap(source, sampleW, sampleH, true)
        try {
            fun lum(x: Int, y: Int): Int {
                val p = small.getPixel(x.coerceIn(0, sampleW - 1), y.coerceIn(0, sampleH - 1))
                return (Color.red(p) * 30 + Color.green(p) * 59 + Color.blue(p) * 11) / 100
            }

            var leftEdge = 0.05f
            var rightEdge = 0.95f
            var topEdge = 0.05f
            var bottomEdge = 0.95f

            val midY = sampleH / 2
            for (x in 2 until sampleW / 3) {
                if (abs(lum(x, midY) - lum(x - 2, midY)) > 24) {
                    leftEdge = (x.toFloat() / sampleW).coerceIn(0.02f, 0.25f)
                    break
                }
            }
            for (x in sampleW - 3 downTo (sampleW * 2) / 3) {
                if (abs(lum(x, midY) - lum(x + 2, midY)) > 24) {
                    rightEdge = (x.toFloat() / sampleW).coerceIn(0.75f, 0.98f)
                    break
                }
            }
            val midX = sampleW / 2
            for (y in 2 until sampleH / 3) {
                if (abs(lum(midX, y) - lum(midX, y - 2)) > 24) {
                    topEdge = (y.toFloat() / sampleH).coerceIn(0.02f, 0.25f)
                    break
                }
            }
            for (y in sampleH - 3 downTo (sampleH * 2) / 3) {
                if (abs(lum(midX, y) - lum(midX, y + 2)) > 24) {
                    bottomEdge = (y.toFloat() / sampleH).coerceIn(0.75f, 0.98f)
                    break
                }
            }

            ScanQuadCorners(
                topLeftX = leftEdge, topLeftY = topEdge,
                topRightX = rightEdge, topRightY = topEdge,
                bottomRightX = rightEdge, bottomRightY = bottomEdge,
                bottomLeftX = leftEdge, bottomLeftY = bottomEdge
            )
        } finally {
            small.recycle()
        }
    }

    suspend fun processScannedBitmap(
        source: Bitmap,
        corners: ScanQuadCorners,
        rotationDegrees: Int,
        filter: ScanEnhancementFilter,
        brightness: Float,
        contrast: Float,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val warped = warpPerspective(source, corners)
        val rotated = rotateBitmap(warped, rotationDegrees)
        if (rotated !== warped) warped.recycle()

        val enhanced = applyFilter(rotated, filter, brightness, contrast)
        if (enhanced !== rotated) rotated.recycle()

        FileOutputStream(outputFile).use { fos ->
            enhanced.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        enhanced.recycle()
        outputFile
    }

    private fun warpPerspective(src: Bitmap, corners: ScanQuadCorners): Bitmap {
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val srcPts = floatArrayOf(
            corners.topLeftX * w, corners.topLeftY * h,
            corners.topRightX * w, corners.topRightY * h,
            corners.bottomRightX * w, corners.bottomRightY * h,
            corners.bottomLeftX * w, corners.bottomLeftY * h
        )
        val outW = ((corners.topRightX - corners.topLeftX) * w).toInt().coerceIn(240, src.width)
        val outH = ((corners.bottomLeftY - corners.topLeftY) * h).toInt().coerceIn(240, src.height)
        val dstPts = floatArrayOf(
            0f, 0f,
            outW.toFloat(), 0f,
            outW.toFloat(), outH.toFloat(),
            0f, outH.toFloat()
        )
        val matrix = Matrix().apply {
            setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private fun rotateBitmap(src: Bitmap, degrees: Int): Bitmap {
        val norm = ((degrees % 360) + 360) % 360
        if (norm == 0) return src
        val m = Matrix().apply { postRotate(norm.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun applyFilter(
        src: Bitmap,
        filter: ScanEnhancementFilter,
        brightness: Float,
        contrast: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val cm = ColorMatrix()

        val c = when (filter) {
            ScanEnhancementFilter.ORIGINAL -> 1f
            ScanEnhancementFilter.ENHANCED -> contrast.coerceIn(0.8f, 1.8f)
            ScanEnhancementFilter.GRAYSCALE -> contrast.coerceIn(0.8f, 1.8f)
            ScanEnhancementFilter.BLACK_AND_WHITE -> 2.1f
        }
        val b = when (filter) {
            ScanEnhancementFilter.ORIGINAL -> 0f
            ScanEnhancementFilter.BLACK_AND_WHITE -> brightness - 40f
            else -> brightness
        }
        val translate = (-0.5f * c + 0.5f) * 255f + b

        if (filter == ScanEnhancementFilter.GRAYSCALE || filter == ScanEnhancementFilter.BLACK_AND_WHITE) {
            val gray = ColorMatrix().apply { setSaturation(0f) }
            cm.postConcat(gray)
        }
        val bcMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, translate,
                0f, c, 0f, 0f, translate,
                0f, 0f, c, 0f, translate,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(bcMatrix)
        paint.colorFilter = ColorMatrixColorFilter(cm)
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    suspend fun exportScannedPdf(
        pages: List<ScannedPageItem>,
        outputFile: File
    ): File = creationEngine.createPdf(
        CreatePdfConfig(
            pageSize = PdfPageSize.A4,
            imageFiles = pages.map { it.processedImageFile },
            marginPt = 16,
            includePageNumbers = true
        ),
        outputFile
    )

    /**
     * Generates a genuine Searchable PDF preserving the original scanned image as page background
     * and embedding invisible selectable text at the OCR bounding box positions.
     */
    suspend fun exportSearchablePdf(
        imageAndOcrPages: List<Pair<File, List<OcrWordBox>>>,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument().use { doc ->
            for ((imgFile, words) in imageAndOcrPages) {
                val bmp = android.graphics.BitmapFactory.decodeFile(imgFile.absolutePath) ?: continue
                val pageRect = PDRectangle(PDRectangle.A4.width, PDRectangle.A4.height)
                val page = PDPage(pageRect)
                doc.addPage(page)

                val pdImage = JPEGFactory.createFromImage(doc, bmp, 0.86f)
                bmp.recycle()

                PDPageContentStream(doc, page).use { cs ->
                    // Draw scanned page image full-bleed background
                    cs.drawImage(pdImage, 0f, 0f, pageRect.width, pageRect.height)

                    // Draw invisible OCR text layer for search & copy-paste
                    for (word in words) {
                        val safe = word.text.map { if (it.code in 32..126) it else ' ' }.joinToString("").trim()
                        if (safe.isEmpty()) continue
                        val x = word.leftNorm * pageRect.width
                        val y = (1f - word.bottomNorm) * pageRect.height
                        val fontSize = ((word.bottomNorm - word.topNorm) * pageRect.height).coerceIn(6f, 36f)
                        cs.beginText()
                        cs.setRenderingMode(RenderingMode.NEITHER)
                        cs.setFont(PDType1Font.HELVETICA, fontSize)
                        cs.newLineAtOffset(x, y)
                        cs.showText(safe)
                        cs.endText()
                    }
                }
            }
            doc.save(outputFile)
        }
        outputFile
    }
}
