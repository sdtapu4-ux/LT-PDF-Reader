package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Xml
import com.example.datastore.ReaderThemeMode
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

enum class ExportImageFormat(val ext: String, val compressFormat: Bitmap.CompressFormat) {
    PNG("png", Bitmap.CompressFormat.PNG),
    JPEG("jpg", Bitmap.CompressFormat.JPEG)
}

class PdfConverterEngine(
    private val context: Context,
    private val creationEngine: PdfCreationEngine,
    private val pageCache: PdfPageCache
) {

    suspend fun imagesToPdf(
        imageFiles: List<File>,
        outputFile: File,
        pageSize: PdfPageSize = PdfPageSize.A4,
        orientation: PageOrientation = PageOrientation.PORTRAIT,
        quality: Int = 85
    ): File {
        require(imageFiles.isNotEmpty()) { "Select at least one image." }
        return creationEngine.createPdf(
            CreatePdfConfig(
                pageSize = pageSize,
                orientation = orientation,
                imageFiles = imageFiles,
                imageQuality = quality,
                includePageNumbers = false
            ),
            outputFile
        )
    }

    suspend fun pdfToImages(
        pdfFile: File,
        outputDir: File,
        baseName: String,
        format: ExportImageFormat = ExportImageFormat.PNG,
        quality: Int = 90,
        selectedZeroBasedPages: List<Int>? = null
    ): List<File> = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val exported = mutableListOf<File>()
        val backend = AndroidPdfRendererBackend(pdfFile, pageCache)
        backend.use { renderer ->
            val indices = selectedZeroBasedPages?.filter { it in 0 until renderer.pageCount }
                ?: (0 until renderer.pageCount).toList()
            for (idx in indices) {
                val bmp = renderer.renderPage(
                    docKey = "conv_${pdfFile.name}",
                    pageIndex = idx,
                    targetWidthPx = 1440,
                    themeMode = ReaderThemeMode.DAY
                )
                val out = File(outputDir, "${baseName}_page_${idx + 1}.${format.ext}")
                FileOutputStream(out).use { fos ->
                    bmp.compress(format.compressFormat, quality.coerceIn(30, 100), fos)
                }
                exported.add(out)
            }
        }
        exported
    }

    suspend fun textFileToPdf(
        txtFile: File,
        outputFile: File,
        title: String = "",
        pageSize: PdfPageSize = PdfPageSize.A4
    ): File = withContext(Dispatchers.IO) {
        val text = txtFile.readText(Charsets.UTF_8)
        creationEngine.createPdf(
            CreatePdfConfig(
                pageSize = pageSize,
                headingText = title.ifBlank { txtFile.nameWithoutExtension },
                bodyText = text,
                includePageNumbers = true
            ),
            outputFile
        )
    }

    suspend fun pdfToTextFile(pdfFile: File, outputFile: File, password: String? = null): File =
        withContext(Dispatchers.IO) {
            val doc = if (!password.isNullOrEmpty()) PDDocument.load(pdfFile, password) else PDDocument.load(pdfFile)
            doc.use {
                val extracted = PDFTextStripper().getText(it)
                outputFile.writeText(extracted, Charsets.UTF_8)
            }
            outputFile
        }

    suspend fun htmlToPdf(htmlContent: String, title: String, outputFile: File): File =
        withContext(Dispatchers.IO) {
            // Structured offline HTML-to-PDF conversion extracting headings, paragraphs, list items, and table cells cleanly
            val stripped = htmlContent
                .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
                .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
                .replace(Regex("</(h[1-6]|p|div|li|tr|br\\s*/?)>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<(td|th)[^>]*>", RegexOption.IGNORE_CASE), " | ")
                .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "• ")
                .replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n\n")

            creationEngine.createPdf(
                CreatePdfConfig(
                    headingText = title.ifBlank { "HTML Document" },
                    bodyText = stripped.ifBlank { "(Empty HTML content)" },
                    includePageNumbers = true
                ),
                outputFile
            )
        }

    suspend fun officeXmlToPdf(
        officeFile: File,
        extension: String,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val ext = extension.lowercase().trimStart('.')
        val extracted = when (ext) {
            "docx" -> extractDocxText(officeFile)
            "xlsx" -> extractXlsxText(officeFile)
            "pptx" -> extractPptxText(officeFile)
            "html", "htm" -> return@withContext htmlToPdf(
                officeFile.readText(Charsets.UTF_8),
                officeFile.nameWithoutExtension,
                outputFile
            )
            "txt", "csv", "md" -> officeFile.readText(Charsets.UTF_8)
            "doc", "xls", "ppt" -> throw UnsupportedOperationException(
                "Legacy binary .$ext format is not supported offline. Please re-save as .${ext}x (Office Open XML) and try again."
            )
            else -> throw UnsupportedOperationException("Unsupported document format: .$ext")
        }

        creationEngine.createPdf(
            CreatePdfConfig(
                headingText = officeFile.nameWithoutExtension,
                bodyText = extracted.ifBlank { "(No readable text found in document)" },
                includePageNumbers = true
            ),
            outputFile
        )
    }

    private fun extractDocxText(file: File): String {
        val sb = StringBuilder()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    val parser = Xml.newPullParser().apply {
                        setInput(zip, "UTF-8")
                    }
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG && parser.name == "t") {
                            sb.append(parser.nextText())
                        } else if (event == XmlPullParser.END_TAG && parser.name == "p") {
                            sb.append("\n\n")
                        }
                        event = parser.next()
                    }
                    break
                }
                entry = zip.nextEntry
            }
        }
        return sb.toString().trim()
    }

    private fun extractXlsxText(file: File): String {
        val sharedStrings = mutableListOf<String>()
        val sheetBuffers = linkedMapOf<String, String>()

        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                if (name == "xl/sharedStrings.xml") {
                    val parser = Xml.newPullParser().apply { setInput(zip, "UTF-8") }
                    var event = parser.eventType
                    val itemText = StringBuilder()
                    var inSi = false
                    while (event != XmlPullParser.END_DOCUMENT) {
                        when (event) {
                            XmlPullParser.START_TAG -> {
                                if (parser.name == "si") {
                                    inSi = true
                                    itemText.clear()
                                } else if (inSi && parser.name == "t") {
                                    itemText.append(parser.nextText())
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                if (parser.name == "si") {
                                    sharedStrings.add(itemText.toString())
                                    inSi = false
                                }
                            }
                        }
                        event = parser.next()
                    }
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    sheetBuffers[name] = zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }

        val out = StringBuilder()
        sheetBuffers.toSortedMap().forEach { (sheetName, xml) ->
            out.append("=== ").append(sheetName.substringAfterLast('/').removeSuffix(".xml")).append(" ===\n")
            val parser = Xml.newPullParser().apply { setInput(xml.reader()) }
            var event = parser.eventType
            var cellType: String? = null
            val rowCells = mutableListOf<String>()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> rowCells.clear()
                        "c" -> cellType = parser.getAttributeValue(null, "t")
                        "v" -> {
                            val raw = parser.nextText()
                            val value = if (cellType == "s") {
                                sharedStrings.getOrNull(raw.toIntOrNull() ?: -1) ?: raw
                            } else raw
                            rowCells.add(value)
                        }
                        "t" -> rowCells.add(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "row" && rowCells.isNotEmpty()) {
                        out.append(rowCells.joinToString(" | ")).append("\n")
                    }
                }
                event = parser.next()
            }
            out.append("\n")
        }
        return out.toString().trim()
    }

    private fun extractPptxText(file: File): String {
        val slides = linkedMapOf<Int, String>()
        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val match = Regex("ppt/slides/slide(\\d+)\\.xml").matchEntire(entry.name)
                if (match != null) {
                    val slideNum = match.groupValues[1].toIntOrNull() ?: 0
                    val parser = Xml.newPullParser().apply { setInput(zip, "UTF-8") }
                    val slideText = StringBuilder()
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG && parser.name == "t") {
                            slideText.append(parser.nextText()).append(' ')
                        } else if (event == XmlPullParser.END_TAG && parser.name == "p") {
                            slideText.append('\n')
                        }
                        event = parser.next()
                    }
                    slides[slideNum] = slideText.toString().trim()
                }
                entry = zip.nextEntry
            }
        }
        return slides.toSortedMap().entries.joinToString("\n\n") { (num, body) ->
            "Slide $num\n$body"
        }
    }
}
