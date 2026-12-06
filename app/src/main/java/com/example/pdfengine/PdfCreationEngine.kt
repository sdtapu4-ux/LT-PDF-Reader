package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4 (595×842)", 595, 842),
    A3("A3 (842×1191)", 842, 1191),
    LETTER("Letter (612×792)", 612, 792),
    LEGAL("Legal (612×1008)", 612, 1008),
    CUSTOM("Custom", 595, 842)
}

enum class PageOrientation(val label: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

data class CreatePdfConfig(
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val customWidthPt: Int = 595,
    val customHeightPt: Int = 842,
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
    val marginPt: Int = 42,
    val paragraphSpacingPt: Float = 12f,
    val backgroundColorArgb: Int = Color.WHITE,
    val textColorArgb: Int = Color.rgb(20, 28, 42),
    val headingText: String = "",
    val bodyText: String = "",
    val headerText: String = "",
    val footerText: String = "",
    val watermarkText: String = "",
    val includePageNumbers: Boolean = true,
    val includeDateStamp: Boolean = false,
    val includeDecorativeShape: Boolean = false,
    val blankPageCount: Int = 1,
    val imageFiles: List<File> = emptyList(),
    val imageQuality: Int = 85,
    val signaturePayload: SignatureStrokesPayload? = null
) {
    fun resolvedDimensions(): Pair<Int, Int> {
        val baseW = if (pageSize == PdfPageSize.CUSTOM) customWidthPt.coerceIn(200, 2400) else pageSize.widthPt
        val baseH = if (pageSize == PdfPageSize.CUSTOM) customHeightPt.coerceIn(200, 3200) else pageSize.heightPt
        return if (orientation == PageOrientation.PORTRAIT) {
            minOf(baseW, baseH) to maxOf(baseW, baseH)
        } else {
            maxOf(baseW, baseH) to minOf(baseW, baseH)
        }
    }
}

class PdfCreationEngine(private val context: Context) {

    suspend fun createPdf(config: CreatePdfConfig, outputFile: File): File =
        withContext(Dispatchers.IO) {
            if (config.imageFiles.isNotEmpty() && config.headingText.isBlank() && config.bodyText.isBlank()) {
                return@withContext createImagePdfWithPdfBox(config, outputFile)
            }
            val androidAttempt = runCatching {
                createWithAndroidPdfDocument(config, outputFile)
            }
            if (androidAttempt.isSuccess) {
                return@withContext outputFile
            }
            createWithPdfBoxFallback(config, outputFile)
        }

    private fun createImagePdfWithPdfBox(config: CreatePdfConfig, outputFile: File): File {
        val (pageW, pageH) = config.resolvedDimensions()
        val margin = config.marginPt.coerceIn(12, minOf(pageW, pageH) / 4).toFloat()
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
            config.imageFiles.forEach { imgFile ->
                val pageRect = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(pageW.toFloat(), pageH.toFloat())
                val page = com.tom_roush.pdfbox.pdmodel.PDPage(pageRect)
                doc.addPage(page)
                val bmp = BitmapFactory.decodeFile(imgFile.absolutePath)
                if (bmp != null) {
                    val pdImg = com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(
                        doc,
                        bmp,
                        (config.imageQuality / 100f).coerceIn(0.35f, 0.98f)
                    )
                    val availW = pageW - margin * 2
                    val availH = pageH - margin * 2
                    val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val drawX = margin + (availW - drawW) / 2f
                    val drawY = margin + (availH - drawH) / 2f
                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(pdImg, drawX, drawY, drawW, drawH)
                    }
                    bmp.recycle()
                }
            }
            doc.save(outputFile)
        }
        return outputFile
    }

    private fun createWithPdfBoxFallback(config: CreatePdfConfig, outputFile: File): File {
        val (pageW, pageH) = config.resolvedDimensions()
        val margin = config.marginPt.coerceIn(12, minOf(pageW, pageH) / 4).toFloat()
        com.tom_roush.pdfbox.pdmodel.PDDocument().use { doc ->
            val count = config.blankPageCount.coerceIn(1, 50)
            for (i in 0 until count) {
                val pageRect = com.tom_roush.pdfbox.pdmodel.common.PDRectangle(pageW.toFloat(), pageH.toFloat())
                val page = com.tom_roush.pdfbox.pdmodel.PDPage(pageRect)
                doc.addPage(page)
                com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, page).use { cs ->
                    var y = pageH - margin - 20f
                    if (i == 0 && config.headingText.isNotBlank()) {
                        cs.beginText()
                        cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA_BOLD, 16f)
                        cs.newLineAtOffset(margin, y)
                        cs.showText(config.headingText.map { if (it.code in 32..126) it else '?' }.joinToString(""))
                        cs.endText()
                        y -= 26f
                    }
                    if (i == 0 && config.bodyText.isNotBlank()) {
                        config.bodyText.lines().take(35).forEach { line ->
                            if (y > margin + 20f) {
                                cs.beginText()
                                cs.setFont(com.tom_roush.pdfbox.pdmodel.font.PDType1Font.HELVETICA, 11f)
                                cs.newLineAtOffset(margin, y)
                                cs.showText(line.map { if (it.code in 32..126) it else '?' }.joinToString(""))
                                cs.endText()
                                y -= 16f
                            }
                        }
                    }
                }
            }
            doc.save(outputFile)
        }
        return outputFile
    }

    private fun createWithAndroidPdfDocument(config: CreatePdfConfig, outputFile: File): File {
            val (pageW, pageH) = config.resolvedDimensions()
            val margin = config.marginPt.coerceIn(12, minOf(pageW, pageH) / 4).toFloat()
            val contentWidth = (pageW - margin * 2).toInt().coerceAtLeast(100)
            val pdfDoc = PdfDocument()
            val dateString = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

            try {
                if (config.imageFiles.isNotEmpty() && config.headingText.isBlank() && config.bodyText.isBlank()) {
                    config.imageFiles.forEachIndexed { idx, imgFile ->
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                        val page = pdfDoc.startPage(pageInfo)
                        val canvas = page.canvas
                        drawPageChrome(canvas, pageW, pageH, margin, idx + 1, config.imageFiles.size, config, dateString)
                        drawImageFit(canvas, imgFile, margin, margin + 20f, pageW - margin * 2, pageH - margin * 2 - 40f, config.imageQuality)
                        pdfDoc.finishPage(page)
                    }
                } else {
                    val headingPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = config.textColorArgb
                        textSize = 20f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = config.textColorArgb
                        textSize = 12.5f
                        typeface = Typeface.DEFAULT
                    }

                    val blocks = buildTextPages(
                        heading = config.headingText,
                        body = config.bodyText,
                        headingPaint = headingPaint,
                        bodyPaint = bodyPaint,
                        contentWidth = contentWidth,
                        maxContentHeight = (pageH - margin * 2 - 56f).coerceAtLeast(120f),
                        paragraphSpacing = config.paragraphSpacingPt
                    )

                    val pageCount = if (blocks.isEmpty()) config.blankPageCount.coerceIn(1, 50) else blocks.size
                    val totalPages = pageCount + config.imageFiles.size

                    for (i in 0 until pageCount) {
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create()
                        val page = pdfDoc.startPage(pageInfo)
                        val canvas = page.canvas
                        drawPageChrome(canvas, pageW, pageH, margin, i + 1, totalPages, config, dateString)

                        var cursorY = margin + 22f
                        if (config.includeDecorativeShape && i == 0) {
                            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.argb(35, 0, 180, 230)
                                style = Paint.Style.FILL
                            }
                            canvas.drawRoundRect(
                                RectF(margin, cursorY, pageW - margin, cursorY + 8f),
                                4f,
                                4f,
                                accentPaint
                            )
                            cursorY += 18f
                        }

                        val pageLayouts = blocks.getOrNull(i).orEmpty()
                        for (layout in pageLayouts) {
                            canvas.save()
                            canvas.translate(margin, cursorY)
                            layout.draw(canvas)
                            canvas.restore()
                            cursorY += layout.height + config.paragraphSpacingPt
                        }

                        if (i == pageCount - 1 && config.signaturePayload != null) {
                            drawSignatureBlock(
                                canvas = canvas,
                                payload = config.signaturePayload,
                                left = pageW - margin - 140f,
                                top = pageH - margin - 78f,
                                width = 140f,
                                height = 52f
                            )
                        }
                        pdfDoc.finishPage(page)
                    }

                    config.imageFiles.forEachIndexed { idx, imgFile ->
                        val pageNum = pageCount + idx + 1
                        val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create()
                        val page = pdfDoc.startPage(pageInfo)
                        val canvas = page.canvas
                        drawPageChrome(canvas, pageW, pageH, margin, pageNum, totalPages, config, dateString)
                        drawImageFit(canvas, imgFile, margin, margin + 20f, pageW - margin * 2, pageH - margin * 2 - 40f, config.imageQuality)
                        pdfDoc.finishPage(page)
                    }
                }

                FileOutputStream(outputFile).use { fos ->
                    pdfDoc.writeTo(fos)
                }
            } finally {
                pdfDoc.close()
            }
            return outputFile
        }

    private fun buildTextPages(
        heading: String,
        body: String,
        headingPaint: TextPaint,
        bodyPaint: TextPaint,
        contentWidth: Int,
        maxContentHeight: Float,
        paragraphSpacing: Float
    ): List<List<StaticLayout>> {
        val segments = mutableListOf<Pair<String, TextPaint>>()
        if (heading.isNotBlank()) {
            segments.add(heading.trim() to headingPaint)
        }
        if (body.isNotBlank()) {
            body.split("\n\n").forEach { para ->
                if (para.isNotBlank()) {
                    segments.add(para.trimEnd() to bodyPaint)
                }
            }
        }
        if (segments.isEmpty()) return emptyList()

        val pages = mutableListOf<MutableList<StaticLayout>>()
        var currentPage = mutableListOf<StaticLayout>()
        var currentHeight = 0f

        for ((text, paint) in segments) {
            val lines = text.split('\n')
            val chunkBuffer = StringBuilder()
            for (lineIdx in lines.indices) {
                val candidate = if (chunkBuffer.isEmpty()) lines[lineIdx] else "${chunkBuffer}\n${lines[lineIdx]}"
                val candidateLayout = StaticLayout.Builder.obtain(
                    candidate,
                    0,
                    candidate.length,
                    paint,
                    contentWidth
                ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1.15f).build()

                if (currentHeight + candidateLayout.height > maxContentHeight && chunkBuffer.isNotEmpty()) {
                    val flushStr = chunkBuffer.toString()
                    val flushLayout = StaticLayout.Builder.obtain(
                        flushStr, 0, flushStr.length, paint, contentWidth
                    ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1.15f).build()
                    currentPage.add(flushLayout)
                    pages.add(currentPage)
                    currentPage = mutableListOf()
                    currentHeight = 0f
                    chunkBuffer.clear()
                    chunkBuffer.append(lines[lineIdx])
                } else {
                    chunkBuffer.clear()
                    chunkBuffer.append(candidate)
                }
            }
            if (chunkBuffer.isNotEmpty()) {
                val finalStr = chunkBuffer.toString()
                val finalLayout = StaticLayout.Builder.obtain(
                    finalStr, 0, finalStr.length, paint, contentWidth
                ).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1.15f).build()
                if (currentHeight + finalLayout.height > maxContentHeight && currentPage.isNotEmpty()) {
                    pages.add(currentPage)
                    currentPage = mutableListOf()
                    currentHeight = 0f
                }
                currentPage.add(finalLayout)
                currentHeight += finalLayout.height + paragraphSpacing
            }
        }
        if (currentPage.isNotEmpty()) {
            pages.add(currentPage)
        }
        return pages
    }

    private fun drawPageChrome(
        canvas: Canvas,
        pageW: Int,
        pageH: Int,
        margin: Float,
        pageNumber: Int,
        totalPages: Int,
        config: CreatePdfConfig,
        dateString: String
    ) {
        canvas.drawColor(config.backgroundColorArgb)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(170, 90, 105, 130)
            textSize = 9f
        }
        if (config.headerText.isNotBlank()) {
            canvas.drawText(config.headerText, margin, margin - 8f, metaPaint)
        }
        if (config.includeDateStamp) {
            val dW = metaPaint.measureText(dateString)
            canvas.drawText(dateString, pageW - margin - dW, margin - 8f, metaPaint)
        }
        if (config.footerText.isNotBlank()) {
            canvas.drawText(config.footerText, margin, pageH - margin + 16f, metaPaint)
        }
        if (config.includePageNumbers) {
            val label = "Page $pageNumber / $totalPages"
            val lW = metaPaint.measureText(label)
            canvas.drawText(label, pageW - margin - lW, pageH - margin + 16f, metaPaint)
        }
        if (config.watermarkText.isNotBlank()) {
            val wmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(42, 0, 165, 225)
                textSize = 44f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.save()
            canvas.translate(pageW / 2f, pageH / 2f)
            canvas.rotate(-35f)
            val tw = wmPaint.measureText(config.watermarkText)
            canvas.drawText(config.watermarkText, -tw / 2f, 0f, wmPaint)
            canvas.restore()
        }
    }

    private fun drawImageFit(
        canvas: Canvas,
        imgFile: File,
        left: Float,
        top: Float,
        availW: Float,
        availH: Float,
        quality: Int
    ) {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = if (quality < 70) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(imgFile.absolutePath, opts) ?: return
        try {
            val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val drawLeft = left + (availW - drawW) / 2f
            val drawTop = top + (availH - drawH) / 2f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(bmp, null, RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH), paint)
        } finally {
            bmp.recycle()
        }
    }

    private fun drawSignatureBlock(
        canvas: Canvas,
        payload: SignatureStrokesPayload,
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 44, 110)
            strokeWidth = 2.2f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (stroke in payload.strokes) {
            if (stroke.size < 2) continue
            for (i in 0 until stroke.lastIndex) {
                val p1 = stroke[i]
                val p2 = stroke[i + 1]
                canvas.drawLine(
                    left + p1.x * width,
                    top + p1.y * height,
                    left + p2.x * width,
                    top + p2.y * height,
                    strokePaint
                )
            }
        }
    }
}
