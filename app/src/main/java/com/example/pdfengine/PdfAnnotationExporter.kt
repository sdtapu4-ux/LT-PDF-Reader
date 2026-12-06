package com.example.pdfengine

import android.graphics.BitmapFactory
import android.graphics.Color
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class PdfAnnotationExporter {

    suspend fun exportAnnotatedCopy(
        sourcePdf: File,
        outputPdf: File,
        annotations: List<PdfOverlayAnnotation>,
        headerText: String = "",
        footerText: String = "",
        addPageNumbers: Boolean = false,
        watermarkText: String = "",
        password: String? = null
    ): File = withContext(Dispatchers.IO) {
        val doc = if (!password.isNullOrEmpty()) {
            PDDocument.load(sourcePdf, password)
        } else {
            PDDocument.load(sourcePdf)
        }
        doc.use { pdDoc ->
            val totalPages = pdDoc.numberOfPages
            val byPage = annotations.groupBy { it.pageIndex }

            for (pageIdx in 0 until totalPages) {
                val page = pdDoc.getPage(pageIdx)
                val mediaBox = page.cropBox ?: page.mediaBox
                val pw = mediaBox.width
                val ph = mediaBox.height
                val baseX = mediaBox.lowerLeftX
                val baseY = mediaBox.lowerLeftY
                val pageAnns = byPage[pageIdx].orEmpty()

                val hasPageExtras = headerText.isNotBlank() || footerText.isNotBlank() || addPageNumbers || watermarkText.isNotBlank()
                if (pageAnns.isEmpty() && !hasPageExtras) continue

                PDPageContentStream(
                    pdDoc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    // Global header / footer / page numbers / watermark
                    if (headerText.isNotBlank()) {
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 9f)
                        cs.setNonStrokingColor(80, 90, 110)
                        cs.newLineAtOffset(baseX + 36f, baseY + ph - 24f)
                        cs.showText(asciiSafe(headerText))
                        cs.endText()
                    }
                    if (footerText.isNotBlank() || addPageNumbers) {
                        val footerLine = buildString {
                            if (footerText.isNotBlank()) append(asciiSafe(footerText))
                            if (footerText.isNotBlank() && addPageNumbers) append("   •   ")
                            if (addPageNumbers) append("Page ${pageIdx + 1} of $totalPages")
                        }
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 9f)
                        cs.setNonStrokingColor(80, 90, 110)
                        cs.newLineAtOffset(baseX + 36f, baseY + 18f)
                        cs.showText(footerLine)
                        cs.endText()
                    }
                    if (watermarkText.isNotBlank()) {
                        val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.22f }
                        cs.saveGraphicsState()
                        cs.setGraphicsStateParameters(gs)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 42f)
                        cs.setNonStrokingColor(0, 150, 210)
                        cs.setTextMatrix(
                            com.tom_roush.pdfbox.util.Matrix.getRotateInstance(
                                Math.toRadians(35.0),
                                baseX + pw * 0.2f,
                                baseY + ph * 0.38f
                            )
                        )
                        cs.showText(asciiSafe(watermarkText))
                        cs.endText()
                        cs.restoreGraphicsState()
                    }

                    for (ann in pageAnns) {
                        val rgb = argbToRgb(ann.colorArgb)
                        val x1 = baseX + ann.leftNorm * pw
                        val x2 = baseX + ann.rightNorm * pw
                        val yTop = baseY + (1f - ann.topNorm) * ph
                        val yBottom = baseY + (1f - ann.bottomNorm) * ph
                        val boxW = (x2 - x1).coerceAtLeast(12f)
                        val boxH = (yTop - yBottom).coerceAtLeast(8f)

                        when (ann.toolType) {
                            EditorToolType.HIGHLIGHT.name -> {
                                val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.35f }
                                cs.saveGraphicsState()
                                cs.setGraphicsStateParameters(gs)
                                cs.setNonStrokingColor(rgb[0], rgb[1], rgb[2])
                                cs.addRect(x1, yBottom, boxW, boxH)
                                cs.fill()
                                cs.restoreGraphicsState()
                            }
                            EditorToolType.UNDERLINE.name -> {
                                cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
                                cs.setLineWidth(2f)
                                cs.moveTo(x1, yBottom)
                                cs.lineTo(x2, yBottom)
                                cs.stroke()
                            }
                            EditorToolType.STRIKETHROUGH.name -> {
                                val midY = (yTop + yBottom) / 2f
                                cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
                                cs.setLineWidth(2f)
                                cs.moveTo(x1, midY)
                                cs.lineTo(x2, midY)
                                cs.stroke()
                            }
                            EditorToolType.RECTANGLE.name -> {
                                cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
                                cs.setLineWidth((ann.strokeWidthNorm * pw).coerceIn(1f, 8f))
                                cs.addRect(x1, yBottom, boxW, boxH)
                                cs.stroke()
                            }
                            EditorToolType.ARROW.name -> {
                                val start = ann.points.firstOrNull() ?: NormalizedPoint(ann.leftNorm, ann.topNorm)
                                val end = ann.points.lastOrNull() ?: NormalizedPoint(ann.rightNorm, ann.bottomNorm)
                                val sx = baseX + start.x * pw
                                val sy = baseY + (1f - start.y) * ph
                                val ex = baseX + end.x * pw
                                val ey = baseY + (1f - end.y) * ph
                                cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
                                cs.setLineWidth((ann.strokeWidthNorm * pw).coerceIn(1.5f, 8f))
                                cs.moveTo(sx, sy)
                                cs.lineTo(ex, ey)
                                cs.stroke()
                                val angle = atan2((ey - sy).toDouble(), (ex - sx).toDouble())
                                val headLen = 12.0
                                cs.moveTo(ex, ey)
                                cs.lineTo(
                                    (ex - headLen * cos(angle - Math.PI / 6)).toFloat(),
                                    (ey - headLen * sin(angle - Math.PI / 6)).toFloat()
                                )
                                cs.moveTo(ex, ey)
                                cs.lineTo(
                                    (ex - headLen * cos(angle + Math.PI / 6)).toFloat(),
                                    (ey - headLen * sin(angle + Math.PI / 6)).toFloat()
                                )
                                cs.stroke()
                            }
                            EditorToolType.FREEHAND.name, EditorToolType.SIGNATURE.name -> {
                                if (ann.points.size >= 2) {
                                    cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
                                    cs.setLineWidth((ann.strokeWidthNorm * pw).coerceIn(1.2f, 6f))
                                    val first = ann.points.first()
                                    cs.moveTo(baseX + first.x * pw, baseY + (1f - first.y) * ph)
                                    for (pt in ann.points.drop(1)) {
                                        cs.lineTo(baseX + pt.x * pw, baseY + (1f - pt.y) * ph)
                                    }
                                    cs.stroke()
                                }
                            }
                            EditorToolType.TEXT.name, EditorToolType.STAMP.name, EditorToolType.WATERMARK.name -> {
                                val textVal = asciiSafe(ann.text.ifBlank { "Note" })
                                if (ann.toolType == EditorToolType.STAMP.name) {
                                    cs.setStrokingColor(rgb[0], rgb[1], rgb[2])
                                    cs.setLineWidth(2f)
                                    cs.addRect(x1, yBottom, boxW.coerceAtLeast(90f), boxH.coerceAtLeast(28f))
                                    cs.stroke()
                                }
                                cs.beginText()
                                cs.setFont(PDType1Font.HELVETICA_BOLD, ann.fontSizeSp.coerceIn(9f, 44f))
                                cs.setNonStrokingColor(rgb[0], rgb[1], rgb[2])
                                cs.newLineAtOffset(x1 + 4f, yBottom + 6f)
                                cs.showText(textVal)
                                cs.endText()
                            }
                            EditorToolType.IMAGE.name -> {
                                val imgFile = ann.imagePath?.let { File(it) }
                                if (imgFile != null && imgFile.exists()) {
                                    val bmp = BitmapFactory.decodeFile(imgFile.absolutePath)
                                    if (bmp != null) {
                                        val pdImg = LosslessFactory.createFromImage(pdDoc, bmp)
                                        cs.drawImage(pdImg, x1, yBottom, boxW, boxH)
                                        bmp.recycle()
                                    }
                                }
                            }
                            EditorToolType.COMMENT.name -> {
                                val sticky = PDAnnotationText().apply {
                                    rectangle = PDRectangle(x1, yBottom, 22f, 22f)
                                    contents = ann.text.ifBlank { "Comment" }
                                    titlePopup = "LT PDF Note"
                                }
                                page.annotations.add(sticky)
                            }
                        }
                    }
                }
            }
            pdDoc.save(outputPdf)
        }
        outputPdf
    }

    private fun argbToRgb(argb: Long): IntArray {
        val c = argb.toInt()
        return intArrayOf(Color.red(c), Color.green(c), Color.blue(c))
    }

    private fun asciiSafe(text: String): String =
        text.map { if (it.code in 32..126) it else '?' }.joinToString("")
}
