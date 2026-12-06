package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.filemanagement.SafFileManager
import com.example.scanner.OcrWordBox
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OcrLanguageMode(val label: String, val tessCode: String) {
    ENGLISH("English (Bundled Offline)", "eng"),
    BANGLA("Bangla (বাংলা)", "ben"),
    BANGLA_AND_ENGLISH("Bangla + English", "ben+eng")
}

data class OcrRecognitionResult(
    val fullText: String,
    val wordBoxes: List<OcrWordBox>,
    val engineUsed: String,
    val languageLabel: String
)

class OcrEngine(
    private val context: Context,
    private val fileManager: SafFileManager
) {
    private val tessRootDir: File get() = context.filesDir

    fun isTessDataInstalled(langCode: String): Boolean {
        val codes = langCode.split('+').filter { it.isNotBlank() }
        return codes.all { File(fileManager.ocrTessDataDir, "$it.traineddata").length() > 10_000L }
    }

    suspend fun importTrainedDataFromUri(uri: Uri, langCode: String): Boolean = withContext(Dispatchers.IO) {
        val dest = File(fileManager.ocrTessDataDir, "$langCode.traineddata")
        val input = context.contentResolver.openInputStream(uri) ?: return@withContext false
        input.use { stream ->
            FileOutputStream(dest).use { out -> stream.copyTo(out) }
        }
        dest.length() > 10_000L
    }

    /**
     * Downloads official Tesseract tessdata_fast language pack ONLY when explicitly requested by the user.
     * Core PDF reading and English OCR remain 100% offline.
     */
    suspend fun downloadTessDataPack(langCode: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(fileManager.ocrTessDataDir, "$langCode.traineddata")
            val temp = File(fileManager.tempDir, "$langCode.traineddata.part")
            val url = URL("https://github.com/tesseract-ocr/tessdata_fast/raw/main/$langCode.traineddata")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 45_000
                instanceFollowRedirects = true
            }
            conn.inputStream.use { input ->
                FileOutputStream(temp).use { output -> input.copyTo(output) }
            }
            if (temp.length() < 10_000L) {
                temp.delete()
                throw IllegalStateException("Downloaded file was incomplete.")
            }
            temp.copyTo(dest, overwrite = true)
            temp.delete()
            dest
        }
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        languageMode: OcrLanguageMode
    ): OcrRecognitionResult {
        return when (languageMode) {
            OcrLanguageMode.ENGLISH -> recognizeEnglishWithMlKit(bitmap)
            OcrLanguageMode.BANGLA, OcrLanguageMode.BANGLA_AND_ENGLISH -> {
                if (!isTessDataInstalled(languageMode.tessCode)) {
                    throw IllegalStateException(
                        "Bangla OCR language pack (${languageMode.tessCode}.traineddata) is not installed yet. " +
                            "Tap 'Download Bangla Pack' or import a .traineddata file to enable offline Bangla OCR. " +
                            "English OCR and all PDF tools continue working offline."
                    )
                }
                recognizeWithTesseract(bitmap, languageMode.tessCode, languageMode.label)
            }
        }
    }

    suspend fun recognizeImageFile(
        file: File,
        languageMode: OcrLanguageMode
    ): OcrRecognitionResult {
        val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath) }
            ?: throw IllegalStateException("Could not decode image for OCR.")
        return try {
            recognizeBitmap(bmp, languageMode)
        } finally {
            bmp.recycle()
        }
    }

    private suspend fun recognizeEnglishWithMlKit(bitmap: Bitmap): OcrRecognitionResult =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val w = bitmap.width.coerceAtLeast(1).toFloat()
            val h = bitmap.height.coerceAtLeast(1).toFloat()

            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    val boxes = mutableListOf<OcrWordBox>()
                    for (block in visionText.textBlocks) {
                        for (line in block.lines) {
                            for (element in line.elements) {
                                val r = element.boundingBox ?: continue
                                boxes.add(
                                    OcrWordBox(
                                        text = element.text,
                                        leftNorm = (r.left / w).coerceIn(0f, 1f),
                                        topNorm = (r.top / h).coerceIn(0f, 1f),
                                        rightNorm = (r.right / w).coerceIn(0f, 1f),
                                        bottomNorm = (r.bottom / h).coerceIn(0f, 1f)
                                    )
                                )
                            }
                        }
                    }
                    recognizer.close()
                    if (cont.isActive) {
                        cont.resume(
                            OcrRecognitionResult(
                                fullText = visionText.text,
                                wordBoxes = boxes,
                                engineUsed = "Google ML Kit Text Recognition (Offline)",
                                languageLabel = "English"
                            )
                        )
                    }
                }
                .addOnFailureListener { e ->
                    recognizer.close()
                    if (cont.isActive) cont.resumeWithException(e)
                }
        }

    private suspend fun recognizeWithTesseract(
        bitmap: Bitmap,
        tessCode: String,
        label: String
    ): OcrRecognitionResult = withContext(Dispatchers.IO) {
        val tess = TessBaseAPI()
        try {
            val ok = tess.init(tessRootDir.absolutePath, tessCode)
            if (!ok) {
                throw IllegalStateException("Failed to initialize Tesseract for '$tessCode'.")
            }
            tess.setImage(bitmap)
            val text = tess.utF8Text.orEmpty().trim()
            OcrRecognitionResult(
                fullText = text,
                wordBoxes = emptyList(),
                engineUsed = "Tesseract4Android (Offline)",
                languageLabel = label
            )
        } finally {
            runCatching { tess.recycle() }
        }
    }
}
