package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.database.BookmarkEntity
import com.example.database.DocumentEntity
import com.example.database.LtPdfDatabase
import com.example.filemanagement.SafFileManager
import com.example.pdfengine.CompressionLevel
import com.example.pdfengine.EditorToolType
import com.example.pdfengine.NormalizedPoint
import com.example.pdfengine.PdfAnnotationExporter
import com.example.pdfengine.PdfCompressorEngine
import com.example.pdfengine.PdfConverterEngine
import com.example.pdfengine.PdfCreationEngine
import com.example.pdfengine.PdfFormsEngine
import com.example.pdfengine.PdfInspectorEngine
import com.example.pdfengine.PdfOrganizerEngine
import com.example.pdfengine.PdfOverlayAnnotation
import com.example.pdfengine.PdfPageCache
import com.example.pdfengine.PdfSecurityEngine
import com.example.pdfengine.PdfSecurityOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfEnginesTest {

    private lateinit var context: Context
    private lateinit var workDir: File
    private val inspector = PdfInspectorEngine()
    private val organizer = PdfOrganizerEngine()
    private val security = PdfSecurityEngine()
    private val exporter = PdfAnnotationExporter()
    private val compressor = PdfCompressorEngine()
    private val forms = PdfFormsEngine()

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        PDFBoxResourceLoader.init(context)
        workDir = File(context.cacheDir, "unit_pdf_test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    private fun createSamplePdf(name: String, linesPerPage: List<String>, embedImage: Boolean = false): File {
        val file = File(workDir, name)
        PDDocument().use { doc ->
            linesPerPage.forEach { text ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(text)
                    cs.endText()
                    if (embedImage) {
                        val bmp = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.CYAN)
                        val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.95f)
                        cs.drawImage(pdImg, 50f, 400f, 200f, 200f)
                        bmp.recycle()
                    }
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun mergeSplitReorderAndSearchWorkOnRealPdfs() = runBlocking {
        val pdfA = createSamplePdf("a.pdf", listOf("Alpha Page One", "Alpha Page Two"))
        val pdfB = createSamplePdf("b.pdf", listOf("Beta Secret Token"))
        val merged = File(workDir, "merged.pdf")

        organizer.mergePdfs(listOf(pdfA, pdfB), merged)
        val meta = inspector.inspectMetadata(merged)
        assertEquals(3, meta.pageCount)

        val hits = inspector.searchInsidePdf(merged, "Beta")
        assertEquals(1, hits.size)
        assertEquals(2, hits.first().pageIndex)

        val splitOut = File(workDir, "split_p2_p3.pdf")
        val indices = organizer.parsePageRangeExpression("2-3", meta.pageCount)
        assertEquals(listOf(1, 2), indices)
        organizer.extractPageRange(merged, indices, splitOut)
        assertEquals(2, inspector.inspectMetadata(splitOut).pageCount)

        val rotated = File(workDir, "rotated.pdf")
        organizer.reorderAndTransformPages(
            splitOut,
            orderedZeroBasedIndices = listOf(1, 0),
            rotationsPerOutputIndex = mapOf(0 to 90),
            outputFile = rotated
        )
        val texts = inspector.extractTextPerPage(rotated)
        assertTrue(texts[0].replace(Regex("\\s+"), "").contains("Beta"))
        assertTrue(texts[1].contains("Alpha"))
        PDDocument.load(rotated).use { doc ->
            assertEquals(90, doc.getPage(0).rotation)
        }
    }

    @Test
    fun annotationExportPreservesOriginalAndAddsOverlay() = runBlocking {
        val src = createSamplePdf("orig.pdf", listOf("Original Content"))
        val out = File(workDir, "annotated.pdf")
        val anns = listOf(
            PdfOverlayAnnotation(
                localId = "1",
                pageIndex = 0,
                toolType = EditorToolType.TEXT.name,
                leftNorm = 0.2f,
                topNorm = 0.2f,
                rightNorm = 0.6f,
                bottomNorm = 0.3f,
                text = "Reviewed by LT"
            ),
            PdfOverlayAnnotation(
                localId = "2",
                pageIndex = 0,
                toolType = EditorToolType.FREEHAND.name,
                points = listOf(NormalizedPoint(0.1f, 0.5f), NormalizedPoint(0.4f, 0.6f))
            )
        )
        exporter.exportAnnotatedCopy(src, out, anns, headerText = "LT Header", addPageNumbers = true)
        val extracted = inspector.extractPageText(out, 0)
        assertTrue(extracted.contains("Original Content"))
        assertTrue(extracted.contains("Reviewed by LT"))
        assertFalse(inspector.extractPageText(src, 0).contains("Reviewed by LT"))
    }

    @Test
    fun passwordProtectionUnlockAndPermanentRedaction() = runBlocking {
        val src = createSamplePdf("secret.pdf", listOf("Account SSN 123-45-6789 is confidential"))
        val protectedFile = File(workDir, "protected.pdf")
        security.protectPdf(
            src,
            protectedFile,
            PdfSecurityOptions(userPassword = "lt123", ownerPassword = "owner123", allowPrint = false, allowCopy = false)
        )
        assertTrue(inspector.isPasswordProtected(protectedFile))

        val unlockedFile = File(workDir, "unlocked.pdf")
        security.unlockPdfWithAuthorizedPassword(protectedFile, "owner123", unlockedFile)
        assertFalse(inspector.isPasswordProtected(unlockedFile))

        val redactedFile = File(workDir, "redacted.pdf")
        val redRes = security.permanentlyRedactTextAndAreas(unlockedFile, redactedFile, listOf("123-45-6789"))
        assertTrue(redRes.redactedOccurrences >= 1)
        val postText = inspector.extractPageText(redactedFile, 0)
        assertFalse(postText.contains("123-45-6789"))
        assertTrue(postText.contains("[REDACTED]"))
    }

    @Test
    fun digitalSignatureAndVerificationSucceed() = runBlocking {
        val src = createSamplePdf("contract.pdf", listOf("Agreement between parties"))
        val signed = File(workDir, "signed.pdf")
        security.signPdfWithSelfSignedCertificate(src, signed, "LT Tapu Sutradhar", "Approval", "Dhaka")
        val reports = security.verifyDigitalSignatures(signed)
        assertEquals(1, reports.size)
        assertTrue(reports.first().cryptographicIntegrityValid)
    }

    @Test
    fun acroFormFillAndValidationWork() = runBlocking {
        val formPdf = File(workDir, "form.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val acroForm = PDAcroForm(doc)
            doc.documentCatalog.acroForm = acroForm
            val field = PDTextField(acroForm).apply {
                partialName = "applicantName"
                isRequired = true
            }
            acroForm.fields.add(field)
            doc.save(formPdf)
        }
        val loaded = forms.loadFormFields(formPdf)
        assertEquals(1, loaded.size)
        assertEquals(1, forms.validateFields(loaded).size)

        val filledOut = File(workDir, "filled.pdf")
        forms.saveFilledForm(formPdf, filledOut, loaded.map { it.copy(value = "Tapu") }, flatten = false)
        val reloaded = forms.loadFormFields(filledOut)
        assertEquals("Tapu", reloaded.first().value)
    }

    @Test
    fun compressionAndImageConversionWork() = runBlocking {
        val imgSrc = createSamplePdf("with_img.pdf", listOf("Image Page"), embedImage = true)
        val compressed = File(workDir, "compressed.pdf")
        val report = compressor.compressPdf(imgSrc, compressed, CompressionLevel.HIGH)
        assertEquals(1, report.optimizedImageCount)
        assertTrue(compressed.exists() && compressed.length() > 0)

        val imgFile = File(workDir, "sample.jpg")
        val bmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLUE)
        FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bmp.recycle()

        val converter = PdfConverterEngine(context, PdfCreationEngine(context), PdfPageCache())
        val pdfFromImg = File(workDir, "from_img.pdf")
        converter.imagesToPdf(listOf(imgFile), pdfFromImg)
        assertTrue(pdfFromImg.exists() && pdfFromImg.length() > 0)
    }

    @Test
    fun roomDatabaseAndSafFilenameUniquenessWork() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, LtPdfDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val docId = db.documentDao().upsert(DocumentEntity(uriString = "file:///tmp/demo.pdf", displayName = "demo.pdf", pageCount = 4))
        db.bookmarkDao().insert(BookmarkEntity(documentId = docId, pageIndex = 2, title = "Chapter 3"))
        val bookmarks = db.bookmarkDao().observeForDocument(docId).first()
        assertEquals(1, bookmarks.size)
        db.close()

        val fm = SafFileManager(context)
        File(workDir, "report.pdf").writeText("x")
        val unique = fm.ensureUniqueFilename(workDir, "report.pdf")
        assertEquals("report (1).pdf", unique)
    }
}
