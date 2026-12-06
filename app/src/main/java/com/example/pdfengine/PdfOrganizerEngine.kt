package com.example.pdfengine

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.multipdf.Splitter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class PdfOrganizerEngine {

    suspend fun mergePdfs(inputFiles: List<File>, outputFile: File): File =
        withContext(Dispatchers.IO) {
            require(inputFiles.size >= 2) { "Select at least 2 PDF files to merge." }
            val merger = PDFMergerUtility().apply {
                destinationFileName = outputFile.absolutePath
                inputFiles.forEach { addSource(it) }
            }
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            outputFile
        }

    suspend fun splitByEveryNPages(
        inputFile: File,
        pagesPerSplit: Int,
        outputDir: File,
        baseName: String
    ): List<File> = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val results = mutableListOf<File>()
        PDDocument.load(inputFile).use { doc ->
            val splitter = Splitter().apply { setSplitAtPage(pagesPerSplit.coerceAtLeast(1)) }
            val parts = splitter.split(doc)
            parts.forEachIndexed { idx, partDoc ->
                partDoc.use {
                    val out = File(outputDir, "${baseName}_part_${idx + 1}.pdf")
                    it.save(out)
                    results.add(out)
                }
            }
        }
        results
    }

    suspend fun extractPageRange(
        inputFile: File,
        zeroBasedPages: List<Int>,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputFile).use { src ->
            PDDocument().use { outDoc ->
                val validIndices = zeroBasedPages.filter { it in 0 until src.numberOfPages }
                require(validIndices.isNotEmpty()) { "No valid pages selected." }
                for (idx in validIndices) {
                    outDoc.importPage(src.getPage(idx))
                }
                outDoc.save(outputFile)
            }
        }
        outputFile
    }

    suspend fun deletePages(
        inputFile: File,
        pagesToDeleteZeroBased: Set<Int>,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputFile).use { src ->
            val keepIndices = (0 until src.numberOfPages).filter { it !in pagesToDeleteZeroBased }
            require(keepIndices.isNotEmpty()) { "Cannot delete all pages from a PDF." }
            PDDocument().use { outDoc ->
                for (idx in keepIndices) {
                    outDoc.importPage(src.getPage(idx))
                }
                outDoc.save(outputFile)
            }
        }
        outputFile
    }

    suspend fun reorderAndTransformPages(
        inputFile: File,
        orderedZeroBasedIndices: List<Int>,
        rotationsPerOutputIndex: Map<Int, Int> = emptyMap(),
        cropMarginFraction: Float = 0f,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(inputFile).use { src ->
            require(orderedZeroBasedIndices.isNotEmpty()) { "Output must contain at least 1 page." }
            PDDocument().use { outDoc ->
                orderedZeroBasedIndices.forEachIndexed { outPos, srcIdx ->
                    if (srcIdx in 0 until src.numberOfPages) {
                        val imported = outDoc.importPage(src.getPage(srcIdx))
                        val extraRot = rotationsPerOutputIndex[outPos] ?: 0
                        if (extraRot != 0) {
                            imported.rotation = ((imported.rotation + extraRot) % 360 + 360) % 360
                        }
                        if (cropMarginFraction in 0.01f..0.35f) {
                            val box = imported.cropBox ?: imported.mediaBox
                            val dx = box.width * cropMarginFraction
                            val dy = box.height * cropMarginFraction
                            imported.cropBox = PDRectangle(
                                box.lowerLeftX + dx,
                                box.lowerLeftY + dy,
                                (box.width - 2f * dx).coerceAtLeast(36f),
                                (box.height - 2f * dy).coerceAtLeast(36f)
                            )
                        }
                    }
                }
                outDoc.save(outputFile)
            }
        }
        outputFile
    }

    suspend fun insertPagesFromPdf(
        baseFile: File,
        insertFile: File,
        insertAtZeroBased: Int,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(baseFile).use { baseDoc ->
            PDDocument.load(insertFile).use { insDoc ->
                PDDocument().use { outDoc ->
                    val insertPos = insertAtZeroBased.coerceIn(0, baseDoc.numberOfPages)
                    for (i in 0 until insertPos) {
                        outDoc.importPage(baseDoc.getPage(i))
                    }
                    for (j in 0 until insDoc.numberOfPages) {
                        outDoc.importPage(insDoc.getPage(j))
                    }
                    for (i in insertPos until baseDoc.numberOfPages) {
                        outDoc.importPage(baseDoc.getPage(i))
                    }
                    outDoc.save(outputFile)
                }
            }
        }
        outputFile
    }

    suspend fun replacePage(
        baseFile: File,
        targetZeroBasedPage: Int,
        replacementFile: File,
        replacementZeroBasedPage: Int,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(baseFile).use { baseDoc ->
            PDDocument.load(replacementFile).use { repDoc ->
                require(targetZeroBasedPage in 0 until baseDoc.numberOfPages) { "Invalid target page." }
                require(replacementZeroBasedPage in 0 until repDoc.numberOfPages) { "Invalid replacement page." }
                PDDocument().use { outDoc ->
                    for (i in 0 until baseDoc.numberOfPages) {
                        if (i == targetZeroBasedPage) {
                            outDoc.importPage(repDoc.getPage(replacementZeroBasedPage))
                        } else {
                            outDoc.importPage(baseDoc.getPage(i))
                        }
                    }
                    outDoc.save(outputFile)
                }
            }
        }
        outputFile
    }

    fun parsePageRangeExpression(expr: String, totalPages: Int): List<Int> {
        if (expr.isBlank()) return emptyList()
        val result = mutableListOf<Int>()
        expr.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            if (token.contains('-')) {
                val parts = token.split('-')
                val start = parts.getOrNull(0)?.trim()?.toIntOrNull()
                val end = parts.getOrNull(1)?.trim()?.toIntOrNull()
                if (start != null && end != null) {
                    val step = if (start <= end) 1 else -1
                    var p = start
                    while (if (step > 0) p <= end else p >= end) {
                        if (p in 1..totalPages) result.add(p - 1)
                        p += step
                    }
                }
            } else {
                token.toIntOrNull()?.let { p ->
                    if (p in 1..totalPages) result.add(p - 1)
                }
            }
        }
        return result.distinct()
    }
}
