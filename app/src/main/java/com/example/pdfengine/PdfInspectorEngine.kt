package com.example.pdfengine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

data class PdfMetadataInfo(
    val title: String,
    val author: String,
    val subject: String,
    val keywords: String,
    val creator: String,
    val producer: String,
    val pageCount: Int,
    val pdfVersion: Float,
    val isEncrypted: Boolean,
    val canPrint: Boolean,
    val canCopy: Boolean,
    val canModify: Boolean,
    val fileSizeBytes: Long,
    val attachmentNames: List<String>
)

data class PdfTocEntry(
    val title: String,
    val pageIndex: Int,
    val level: Int
)

data class PdfHyperlinkItem(
    val pageIndex: Int,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val targetPage: Int?,
    val externalUri: String?
)

data class PdfSearchHit(
    val pageIndex: Int,
    val snippet: String,
    val matchText: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float
)

data class PdfCompareResult(
    val leftFileName: String,
    val rightFileName: String,
    val leftPageCount: Int,
    val rightPageCount: Int,
    val identicalTextPages: Int,
    val pageDiffs: List<PageDiffEntry>
)

data class PageDiffEntry(
    val pageNumber: Int,
    val status: String, // SAME, MODIFIED, ADDED, REMOVED
    val addedLines: List<String>,
    val removedLines: List<String>
)

class PdfInspectorEngine {

    suspend fun openDocument(file: File, password: String? = null): PDDocument =
        withContext(Dispatchers.IO) {
            if (!password.isNullOrEmpty()) {
                PDDocument.load(file, password)
            } else {
                PDDocument.load(file)
            }
        }

    suspend fun isPasswordProtected(file: File): Boolean = withContext(Dispatchers.IO) {
        try {
            PDDocument.load(file).use { false }
        } catch (e: Exception) {
            e.message?.contains("password", ignoreCase = true) == true ||
                e.javaClass.simpleName.contains("InvalidPassword", ignoreCase = true)
        }
    }

    suspend fun inspectMetadata(file: File, password: String? = null): PdfMetadataInfo =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                val info = doc.documentInformation
                val perm = doc.currentAccessPermission
                val attachments = mutableListOf<String>()
                runCatching {
                    val namesTree = doc.documentCatalog.names?.embeddedFiles
                    namesTree?.names?.keys?.forEach { attachments.add(it) }
                }
                PdfMetadataInfo(
                    title = info.title.orEmpty(),
                    author = info.author.orEmpty(),
                    subject = info.subject.orEmpty(),
                    keywords = info.keywords.orEmpty(),
                    creator = info.creator.orEmpty(),
                    producer = info.producer.orEmpty(),
                    pageCount = doc.numberOfPages,
                    pdfVersion = doc.version,
                    isEncrypted = doc.isEncrypted,
                    canPrint = perm?.canPrint() ?: true,
                    canCopy = perm?.canExtractContent() ?: true,
                    canModify = perm?.canModify() ?: true,
                    fileSizeBytes = file.length(),
                    attachmentNames = attachments
                )
            }
        }

    suspend fun extractTableOfContents(file: File, password: String? = null): List<PdfTocEntry> =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                val outline = doc.documentCatalog.documentOutline ?: return@use emptyList()
                val result = mutableListOf<PdfTocEntry>()
                fun walk(item: PDOutlineItem?, level: Int) {
                    var curr = item
                    while (curr != null) {
                        val destPage = runCatching {
                            val page = curr.findDestinationPage(doc)
                            if (page != null) doc.pages.indexOf(page) else -1
                        }.getOrDefault(-1)
                        result.add(
                            PdfTocEntry(
                                title = curr.title ?: "Section",
                                pageIndex = destPage.coerceAtLeast(0),
                                level = level
                            )
                        )
                        if (curr.hasChildren()) {
                            walk(curr.firstChild, level + 1)
                        }
                        curr = curr.nextSibling
                    }
                }
                walk(outline.firstChild, 0)
                result
            }
        }

    suspend fun extractHyperlinks(file: File, pageIndex: Int, password: String? = null): List<PdfHyperlinkItem> =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use emptyList()
                val page = doc.getPage(pageIndex)
                val box: PDRectangle = page.cropBox ?: page.mediaBox
                val pw = box.width.coerceAtLeast(1f)
                val ph = box.height.coerceAtLeast(1f)

                page.annotations.filterIsInstance<PDAnnotationLink>().mapNotNull { link ->
                    val rect = link.rectangle ?: return@mapNotNull null
                    var targetPage: Int? = null
                    var externalUri: String? = null
                    when (val action = link.action) {
                        is PDActionURI -> externalUri = action.uri
                        is PDActionGoTo -> {
                            val dest = action.destination
                            if (dest is PDPageDestination && dest.page != null) {
                                targetPage = doc.pages.indexOf(dest.page).takeIf { it >= 0 }
                            }
                        }
                    }
                    if (targetPage == null) {
                        val dest = link.destination
                        if (dest is PDPageDestination && dest.page != null) {
                            targetPage = doc.pages.indexOf(dest.page).takeIf { it >= 0 }
                        }
                    }
                    if (targetPage == null && externalUri == null) return@mapNotNull null

                    val leftNorm = ((rect.lowerLeftX - box.lowerLeftX) / pw).coerceIn(0f, 1f)
                    val rightNorm = ((rect.upperRightX - box.lowerLeftX) / pw).coerceIn(0f, 1f)
                    val topNorm = (1f - (rect.upperRightY - box.lowerLeftY) / ph).coerceIn(0f, 1f)
                    val bottomNorm = (1f - (rect.lowerLeftY - box.lowerLeftY) / ph).coerceIn(0f, 1f)
                    PdfHyperlinkItem(
                        pageIndex = pageIndex,
                        leftNorm = leftNorm,
                        topNorm = topNorm,
                        rightNorm = rightNorm,
                        bottomNorm = bottomNorm,
                        targetPage = targetPage,
                        externalUri = externalUri
                    )
                }
            }
        }

    suspend fun extractTextPerPage(file: File, password: String? = null): List<String> =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                val stripper = PDFTextStripper()
                (1..doc.numberOfPages).map { p ->
                    stripper.startPage = p
                    stripper.endPage = p
                    stripper.getText(doc).trim()
                }
            }
        }

    suspend fun extractPageText(file: File, pageIndex: Int, password: String? = null): String =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use ""
                val stripper = PDFTextStripper().apply {
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }
                stripper.getText(doc).trim()
            }
        }

    suspend fun searchInsidePdf(
        file: File,
        query: String,
        password: String? = null,
        maxHits: Int = 120
    ): List<PdfSearchHit> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty()) return@withContext emptyList()
        openDocument(file, password).use { doc ->
            val hits = mutableListOf<PdfSearchHit>()
            for (pageIdx in 0 until doc.numberOfPages) {
                if (hits.size >= maxHits) break
                val page = doc.getPage(pageIdx)
                val box = page.cropBox ?: page.mediaBox
                val pw = box.width.coerceAtLeast(1f)
                val ph = box.height.coerceAtLeast(1f)

                val positions = mutableListOf<TextPosition>()
                val builder = StringBuilder()
                val stripper = object : PDFTextStripper() {
                    override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                        if (text != null && textPositions != null) {
                            for (tp in textPositions) {
                                builder.append(tp.unicode)
                                positions.add(tp)
                            }
                        }
                        super.writeString(text, textPositions)
                    }
                }.apply {
                    startPage = pageIdx + 1
                    endPage = pageIdx + 1
                }
                stripper.getText(doc)
                val full = builder.toString()
                var startFrom = 0
                while (startFrom < full.length && hits.size < maxHits) {
                    val foundAt = full.indexOf(needle, startIndex = startFrom, ignoreCase = true)
                    if (foundAt < 0) break
                    val endIdx = (foundAt + needle.length - 1).coerceAtMost(positions.lastIndex)
                    val matchedPos = if (foundAt <= endIdx && positions.isNotEmpty()) {
                        positions.subList(foundAt, endIdx + 1)
                    } else emptyList()

                    val minX = matchedPos.minOfOrNull { it.xDirAdj } ?: 0f
                    val maxX = matchedPos.maxOfOrNull { it.xDirAdj + it.widthDirAdj } ?: pw * 0.2f
                    val minY = matchedPos.minOfOrNull { it.yDirAdj - it.heightDir } ?: 0f
                    val maxY = matchedPos.maxOfOrNull { it.yDirAdj } ?: ph * 0.05f

                    val snippetStart = (foundAt - 28).coerceAtLeast(0)
                    val snippetEnd = (foundAt + needle.length + 36).coerceAtMost(full.length)
                    val snippet = full.substring(snippetStart, snippetEnd).replace('\n', ' ').trim()

                    hits.add(
                        PdfSearchHit(
                            pageIndex = pageIdx,
                            snippet = snippet,
                            matchText = full.substring(foundAt, (foundAt + needle.length).coerceAtMost(full.length)),
                            leftNorm = (minX / pw).coerceIn(0f, 1f),
                            topNorm = (minY / ph).coerceIn(0f, 1f),
                            rightNorm = (maxX / pw).coerceIn(0f, 1f),
                            bottomNorm = (maxY / ph).coerceIn(0f, 1f)
                        )
                    )
                    startFrom = foundAt + needle.length
                }
            }
            hits
        }
    }

    suspend fun extractTablesCsv(file: File, password: String? = null): List<String> =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                val tablesPerPage = mutableListOf<String>()
                for (p in 0 until doc.numberOfPages) {
                    val rows = mutableMapOf<Int, MutableList<Pair<Float, String>>>()
                    val stripper = object : PDFTextStripper() {
                        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                            if (!text.isNullOrBlank() && !textPositions.isNullOrEmpty()) {
                                val yBucket = (textPositions.first().yDirAdj / 6f).toInt()
                                val x = textPositions.first().xDirAdj
                                rows.getOrPut(yBucket) { mutableListOf() }.add(x to text.trim())
                            }
                        }
                    }.apply {
                        startPage = p + 1
                        endPage = p + 1
                    }
                    stripper.getText(doc)
                    val tableLines = rows.toSortedMap().values
                        .filter { it.size >= 2 }
                        .map { cells ->
                            cells.sortedBy { it.first }
                                .joinToString(",") { "\"${it.second.replace("\"", "\"\"")}\"" }
                        }
                    if (tableLines.size >= 2) {
                        tablesPerPage.add("# Page ${p + 1}\n" + tableLines.joinToString("\n"))
                    }
                }
                tablesPerPage
            }
        }

    suspend fun extractImages(file: File, outputDir: File, password: String? = null): List<File> =
        withContext(Dispatchers.IO) {
            outputDir.mkdirs()
            val exported = mutableListOf<File>()
            openDocument(file, password).use { doc ->
                var index = 1
                doc.pages.forEachIndexed { pageIdx, page ->
                    val resources = page.resources ?: return@forEachIndexed
                    for (name: COSName in resources.xObjectNames) {
                        val xobj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xobj is PDImageXObject) {
                            val bmp = runCatching { xobj.image }.getOrNull() ?: continue
                            val outFile = File(outputDir, "extracted_p${pageIdx + 1}_img${index++}.png")
                            FileOutputStream(outFile).use { fos ->
                                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                            }
                            bmp.recycle()
                            exported.add(outFile)
                        }
                    }
                }
            }
            exported
        }

    suspend fun extractAttachment(file: File, attachmentName: String, destFile: File, password: String? = null): Boolean =
        withContext(Dispatchers.IO) {
            openDocument(file, password).use { doc ->
                val efMap = doc.documentCatalog.names?.embeddedFiles?.names ?: return@use false
                val spec = efMap[attachmentName] ?: return@use false
                val embedded = spec.embeddedFile ?: return@use false
                embedded.createInputStream().use { input ->
                    FileOutputStream(destFile).use { output -> input.copyTo(output) }
                }
                true
            }
        }

    suspend fun comparePdfs(leftFile: File, leftName: String, rightFile: File, rightName: String): PdfCompareResult =
        withContext(Dispatchers.IO) {
            val leftPages = extractTextPerPage(leftFile)
            val rightPages = extractTextPerPage(rightFile)
            val maxPages = maxOf(leftPages.size, rightPages.size)
            val diffs = mutableListOf<PageDiffEntry>()
            var identical = 0
            for (i in 0 until maxPages) {
                val lText = leftPages.getOrNull(i)
                val rText = rightPages.getOrNull(i)
                when {
                    lText == null -> diffs.add(
                        PageDiffEntry(i + 1, "ADDED", rText.orEmpty().lines().filter { it.isNotBlank() }.take(8), emptyList())
                    )
                    rText == null -> diffs.add(
                        PageDiffEntry(i + 1, "REMOVED", emptyList(), lText.lines().filter { it.isNotBlank() }.take(8))
                    )
                    lText == rText -> {
                        identical++
                        diffs.add(PageDiffEntry(i + 1, "SAME", emptyList(), emptyList()))
                    }
                    else -> {
                        val lLines = lText.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                        val rLines = rText.lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                        diffs.add(
                            PageDiffEntry(
                                pageNumber = i + 1,
                                status = "MODIFIED",
                                addedLines = (rLines - lLines).take(6),
                                removedLines = (lLines - rLines).take(6)
                            )
                        )
                    }
                }
            }
            PdfCompareResult(
                leftFileName = leftName,
                rightFileName = rightName,
                leftPageCount = leftPages.size,
                rightPageCount = rightPages.size,
                identicalTextPages = identical,
                pageDiffs = diffs
            )
        }
}
