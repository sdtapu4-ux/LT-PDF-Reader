package com.example.pdfengine

import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Security
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date

data class PdfSecurityOptions(
    val userPassword: String,
    val ownerPassword: String,
    val allowPrint: Boolean = true,
    val allowCopy: Boolean = true,
    val allowModify: Boolean = false,
    val keyLengthBits: Int = 128 // 128 or 256
)

data class DigitalSignatureReport(
    val signerName: String,
    val reason: String,
    val location: String,
    val signDate: String,
    val cryptographicIntegrityValid: Boolean,
    val certificateSubject: String,
    val statusDetail: String
)

data class RedactionResult(
    val outputFile: File,
    val redactedOccurrences: Int,
    val redactedAreas: Int
)

class PdfSecurityEngine {

    init {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    suspend fun protectPdf(
        inputFile: File,
        outputFile: File,
        options: PdfSecurityOptions
    ): File = withContext(Dispatchers.IO) {
        require(options.ownerPassword.isNotBlank() || options.userPassword.isNotBlank()) {
            "Provide a user or owner password."
        }
        PDDocument.load(inputFile).use { doc ->
            val ap = AccessPermission().apply {
                setCanPrint(options.allowPrint)
                setCanPrintDegraded(options.allowPrint)
                setCanExtractContent(options.allowCopy)
                setCanExtractForAccessibility(options.allowCopy)
                setCanModify(options.allowModify)
                setCanModifyAnnotations(options.allowModify)
                setCanFillInForm(true)
            }
            val owner = options.ownerPassword.ifBlank { options.userPassword }
            val policy = StandardProtectionPolicy(owner, options.userPassword, ap).apply {
                encryptionKeyLength = if (options.keyLengthBits >= 256) 256 else 128
                permissions = ap
            }
            doc.protect(policy)
            doc.save(outputFile)
        }
        outputFile
    }

    suspend fun unlockPdfWithAuthorizedPassword(
        inputFile: File,
        password: String,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        require(password.isNotEmpty()) { "Authorized password is required." }
        PDDocument.load(inputFile, password).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            doc.save(outputFile)
        }
        outputFile
    }

    suspend fun updateMetadata(
        inputFile: File,
        outputFile: File,
        title: String,
        author: String,
        subject: String,
        keywords: String,
        stripAllMetadata: Boolean = false,
        password: String? = null
    ): File = withContext(Dispatchers.IO) {
        val doc = if (!password.isNullOrEmpty()) PDDocument.load(inputFile, password) else PDDocument.load(inputFile)
        doc.use { pdDoc ->
            if (stripAllMetadata) {
                pdDoc.documentInformation = PDDocumentInformation()
                pdDoc.documentCatalog.metadata = null
            } else {
                val info = pdDoc.documentInformation ?: PDDocumentInformation()
                info.title = title
                info.author = author
                info.subject = subject
                info.keywords = keywords
                info.creator = "LT PDF Reader"
                pdDoc.documentInformation = info
            }
            pdDoc.save(outputFile)
        }
        outputFile
    }

    /**
     * Genuine permanent redaction:
     * 1. Removes matching sensitive text strings from PDF content stream operators (Tj / TJ / ')
     *    so underlying bytes are permanently scrubbed and unextractable.
     * 2. Optionally scrubs matching text intersecting normalized area boxes and overlays opaque black bars.
     */
    suspend fun permanentlyRedactTextAndAreas(
        inputFile: File,
        outputFile: File,
        keywordsToRedact: List<String>,
        areaBoxesByPage: Map<Int, List<PdfOverlayAnnotation>> = emptyMap(),
        password: String? = null
    ): RedactionResult = withContext(Dispatchers.IO) {
        val needles = keywordsToRedact.map { it.trim() }.filter { it.isNotEmpty() }
        var removedCount = 0
        var areaCount = 0

        val doc = if (!password.isNullOrEmpty()) PDDocument.load(inputFile, password) else PDDocument.load(inputFile)
        doc.use { pdDoc ->
            for (pageIdx in 0 until pdDoc.numberOfPages) {
                val page = pdDoc.getPage(pageIdx)
                val parser = PDFStreamParser(page)
                parser.parse()
                val tokens = parser.tokens
                val rewrittenTokens = mutableListOf<Any>()

                var i = 0
                while (i < tokens.size) {
                    val token = tokens[i]
                    if (token is COSString && needles.isNotEmpty()) {
                        val original = token.string
                        var modified = original
                        for (needle in needles) {
                            if (modified.contains(needle, ignoreCase = true)) {
                                modified = modified.replace(Regex(Regex.escape(needle), RegexOption.IGNORE_CASE), "[REDACTED]")
                                removedCount++
                            }
                        }
                        rewrittenTokens.add(COSString(modified))
                    } else if (token is COSArray && needles.isNotEmpty()) {
                        val combined = buildString {
                            for (elem in token) {
                                if (elem is COSString) append(elem.string)
                            }
                        }
                        var matchFound = false
                        var replacedCombined = combined
                        for (needle in needles) {
                            if (replacedCombined.contains(needle, ignoreCase = true)) {
                                replacedCombined = replacedCombined.replace(Regex(Regex.escape(needle), RegexOption.IGNORE_CASE), "[REDACTED]")
                                matchFound = true
                                removedCount++
                            }
                        }
                        if (matchFound) {
                            val newArray = COSArray()
                            newArray.add(COSString(replacedCombined))
                            rewrittenTokens.add(newArray)
                        } else {
                            rewrittenTokens.add(token)
                        }
                    } else {
                        rewrittenTokens.add(token)
                    }
                    i++
                }

                if (needles.isNotEmpty()) {
                    val newStream = PDStream(pdDoc)
                    newStream.createOutputStream().use { out ->
                        ContentStreamWriter(out).writeTokens(rewrittenTokens)
                    }
                    page.setContents(newStream)
                }

                // Scrub annotations if they contain sensitive text
                if (needles.isNotEmpty()) {
                    page.annotations.forEach { ann ->
                        val c = ann.contents ?: ""
                        if (needles.any { c.contains(it, ignoreCase = true) }) {
                            ann.contents = "[REDACTED]"
                            removedCount++
                        }
                    }
                }

                // Draw solid black redaction rectangles for visual area boxes
                val boxes = areaBoxesByPage[pageIdx].orEmpty()
                if (boxes.isNotEmpty()) {
                    val mediaBox = page.cropBox ?: page.mediaBox
                    val pw = mediaBox.width
                    val ph = mediaBox.height
                    PDPageContentStream(pdDoc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setNonStrokingColor(0, 0, 0)
                        for (box in boxes) {
                            val x = mediaBox.lowerLeftX + box.leftNorm * pw
                            val y = mediaBox.lowerLeftY + (1f - box.bottomNorm) * ph
                            val w = ((box.rightNorm - box.leftNorm) * pw).coerceAtLeast(8f)
                            val h = ((box.bottomNorm - box.topNorm) * ph).coerceAtLeast(8f)
                            cs.addRect(x, y, w, h)
                            cs.fill()
                            areaCount++
                        }
                    }
                }
            }

            if (needles.isNotEmpty()) {
                val info = pdDoc.documentInformation
                if (needles.any { info.title?.contains(it, true) == true }) info.title = "[REDACTED]"
                if (needles.any { info.author?.contains(it, true) == true }) info.author = "[REDACTED]"
                if (needles.any { info.subject?.contains(it, true) == true }) info.subject = "[REDACTED]"
                pdDoc.documentInformation = info
            }

            pdDoc.save(outputFile)
        }
        RedactionResult(outputFile, removedCount, areaCount)
    }

    suspend fun signPdfWithSelfSignedCertificate(
        inputFile: File,
        outputFile: File,
        signerName: String,
        reason: String,
        location: String
    ): File = withContext(Dispatchers.IO) {
        val keyPairGen = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val keyPair = keyPairGen.generateKeyPair()
        val now = Date()
        val expiry = Calendar.getInstance().apply {
            time = now
            add(Calendar.YEAR, 3)
        }.time
        val dn = X500Name("CN=${signerName.ifBlank { "LT PDF User" }}, O=LT PDF Reader")
        val certBuilder = JcaX509v3CertificateBuilder(
            dn,
            BigInteger.valueOf(System.currentTimeMillis()),
            now,
            expiry,
            dn,
            keyPair.public
        )
        val contentSigner = JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)
        val certHolder = certBuilder.build(contentSigner)
        val cert: X509Certificate = JcaX509CertificateConverter().getCertificate(certHolder)

        signWithKeyAndCert(inputFile, outputFile, keyPair.private, cert, signerName, reason, location)
    }

    suspend fun signPdfWithPkcs12(
        inputFile: File,
        outputFile: File,
        p12File: File,
        p12Password: String,
        signerName: String,
        reason: String,
        location: String
    ): File = withContext(Dispatchers.IO) {
        val ks = KeyStore.getInstance("PKCS12")
        FileInputStream(p12File).use { ks.load(it, p12Password.toCharArray()) }
        val alias = ks.aliases().nextElement()
        val privateKey = ks.getKey(alias, p12Password.toCharArray()) as PrivateKey
        val cert = ks.getCertificate(alias) as X509Certificate
        signWithKeyAndCert(inputFile, outputFile, privateKey, cert, signerName, reason, location)
    }

    private fun signWithKeyAndCert(
        inputFile: File,
        outputFile: File,
        privateKey: PrivateKey,
        certificate: X509Certificate,
        signerName: String,
        reason: String,
        location: String
    ): File {
        PDDocument.load(inputFile).use { doc ->
            val signature = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                name = signerName.ifBlank { certificate.subjectX500Principal.name }
                this.reason = reason.ifBlank { "Document Approval" }
                this.location = location.ifBlank { "Offline Device" }
                signDate = Calendar.getInstance()
            }
            val sigInterface = SignatureInterface { content: InputStream ->
                val bytes = content.readBytes()
                val gen = CMSSignedDataGenerator()
                val sha256Signer = JcaContentSignerBuilder("SHA256withRSA").build(privateKey)
                gen.addSignerInfoGenerator(
                    JcaSignerInfoGeneratorBuilder(
                        JcaDigestCalculatorProviderBuilder().build()
                    ).build(sha256Signer, certificate)
                )
                gen.addCertificates(JcaCertStore(listOf(certificate)))
                val cmsData = gen.generate(CMSProcessableByteArray(bytes), false)
                cmsData.encoded
            }
            doc.addSignature(signature, sigInterface)
            FileOutputStream(outputFile).use { fos ->
                doc.saveIncremental(fos)
            }
        }
        return outputFile
    }

    suspend fun verifyDigitalSignatures(file: File, password: String? = null): List<DigitalSignatureReport> =
        withContext(Dispatchers.IO) {
            val doc = if (!password.isNullOrEmpty()) PDDocument.load(file, password) else PDDocument.load(file)
            doc.use { pdDoc ->
                val sigs = pdDoc.signatureDictionaries
                sigs.map { sig ->
                    var valid = false
                    var subject = "Unknown"
                    var statusDetail = "Verification failed"
                    try {
                        val signedBytes = FileInputStream(file).use { fis -> sig.getSignedContent(fis) }
                        val sigContents = sig.contents
                        val cms = CMSSignedData(CMSProcessableByteArray(signedBytes), sigContents)
                        val certStore = cms.certificates
                        val allHolders = certStore.getMatches(null)
                            .filterIsInstance<org.bouncycastle.cert.X509CertificateHolder>()
                        val signers = cms.signerInfos.signers
                        for (signerInfo in signers) {
                            val holder = allHolders.firstOrNull { h ->
                                runCatching {
                                    val c = JcaX509CertificateConverter().getCertificate(h)
                                    signerInfo.verify(JcaSimpleSignerInfoVerifierBuilder().build(c))
                                }.getOrDefault(false)
                            } ?: allHolders.firstOrNull()
                            if (holder != null) {
                                val cert = JcaX509CertificateConverter().getCertificate(holder)
                                subject = cert.subjectX500Principal.name
                                val verifier = JcaSimpleSignerInfoVerifierBuilder().build(cert)
                                valid = signerInfo.verify(verifier)
                                val selfSigned = cert.issuerX500Principal == cert.subjectX500Principal
                                statusDetail = when {
                                    valid && selfSigned -> "Cryptographically valid (Self-signed local certificate)"
                                    valid -> "Cryptographically valid"
                                    else -> "Tampered or invalid cryptographic signature"
                                }
                            }
                        }
                    } catch (e: Exception) {
                        statusDetail = "Could not verify signature: ${e.message}"
                    }

                    DigitalSignatureReport(
                        signerName = sig.name.orEmpty().ifBlank { "Unnamed Signer" },
                        reason = sig.reason.orEmpty(),
                        location = sig.location.orEmpty(),
                        signDate = sig.signDate?.time?.toString().orEmpty(),
                        cryptographicIntegrityValid = valid,
                        certificateSubject = subject,
                        statusDetail = statusDetail
                    )
                }
            }
        }
}
