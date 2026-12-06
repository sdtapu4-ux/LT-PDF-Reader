package com.example.feature.security

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassBadge
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.pdfengine.DigitalSignatureReport
import com.example.pdfengine.PdfSecurityOptions
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.RoseDanger
import com.example.ui.theme.VioletAccent
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SecurityScreen(
    initialUriString: String?,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var workingFile by remember { mutableStateOf<File?>(null) }
    var docName by remember { mutableStateOf("") }
    var userPass by remember { mutableStateOf("") }
    var ownerPass by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var allowModify by remember { mutableStateOf(false) }
    var keyBits by remember { mutableIntStateOf(256) }

    var unlockPass by remember { mutableStateOf("") }
    var redactKeywords by remember { mutableStateOf("") }
    var metaTitle by remember { mutableStateOf("") }
    var metaAuthor by remember { mutableStateOf("") }
    var sigReports by remember { mutableStateOf<List<DigitalSignatureReport>>(emptyList()) }
    var statusText by remember { mutableStateOf("") }

    fun loadFile(uri: android.net.Uri) {
        scope.launch {
            runCatching {
                val tmp = container.fileManager.copyUriToTempFile(uri, "sec_", ".pdf")
                workingFile = tmp
                docName = container.fileManager.resolveDisplayName(uri)
                val encrypted = container.inspectorEngine.isPasswordProtected(tmp)
                if (!encrypted) {
                    val m = container.inspectorEngine.inspectMetadata(tmp)
                    metaTitle = m.title
                    metaAuthor = m.author
                    sigReports = container.securityEngine.verifyDigitalSignatures(tmp)
                } else {
                    statusText = "PDF is encrypted. Enter authorized password below to unlock or inspect."
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::loadFile)
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && workingFile == null) {
            loadFile(android.net.Uri.parse(initialUriString))
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "PDF Security Center",
                    subtitle = docName.ifBlank { "Encryption, Redaction, Metadata & Verification" },
                    onBack = onBack
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassPrimaryButton(
                        text = docName.ifBlank { "Select PDF Document" },
                        icon = Icons.Default.FileOpen,
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (statusText.isNotBlank()) {
                    item {
                        GlassCard(accentColor = CyanGlow) {
                            Text(statusText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }

                // Password & Permission Protection
                item {
                    GlassCard(accentColor = RoseDanger) {
                        Text("Password Protection & Permissions", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = userPass,
                            onValueChange = { userPass = it },
                            label = { Text("Open Password (User)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = ownerPass,
                            onValueChange = { ownerPass = it },
                            label = { Text("Permissions Password (Owner)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it })
                            Text("Allow Print")
                            Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it })
                            Text("Allow Copy")
                            Checkbox(checked = allowModify, onCheckedChange = { allowModify = it })
                            Text("Modify")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = keyBits == 128, onClick = { keyBits = 128 }, label = { Text("AES-128") })
                            FilterChip(selected = keyBits == 256, onClick = { keyBits = 256 }, label = { Text("AES-256") })
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassPrimaryButton(
                            text = "Encrypt & Save Copy",
                            icon = Icons.Default.Lock,
                            accentColor = RoseDanger,
                            enabled = workingFile != null && (userPass.isNotBlank() || ownerPass.isNotBlank()),
                            onClick = {
                                val src = workingFile ?: return@GlassPrimaryButton
                                scope.launch {
                                    runCatching {
                                        val out = container.fileManager.createVaultTempFile("Protected_${docName}")
                                        container.securityEngine.protectPdf(
                                            src,
                                            out,
                                            PdfSecurityOptions(userPass, ownerPass, allowPrint, allowCopy, allowModify, keyBits)
                                        )
                                        val uri = container.fileManager.fileToUri(out)
                                        container.repository.registerOpenedDocument(uri, 1, 0)
                                        statusText = "Encrypted with AES-$keyBits -> ${out.name}"
                                        snackbarHostState.showSnackbar(statusText)
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Protection failed: ${it.message}")
                                    }
                                }
                            }
                        )
                    }
                }

                // Authorized Unlock
                item {
                    GlassCard(accentColor = CyanGlow) {
                        Text("Authorized PDF Unlock", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Removes encryption only when you supply the valid password. Never bypasses third-party passwords.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = unlockPass,
                            onValueChange = { unlockPass = it },
                            label = { Text("Current PDF Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                val src = workingFile ?: return@OutlinedButton
                                scope.launch {
                                    runCatching {
                                        val out = container.fileManager.createVaultTempFile("Unlocked_${docName}")
                                        container.securityEngine.unlockPdfWithAuthorizedPassword(src, unlockPass, out)
                                        statusText = "Unlocked authorized copy: ${out.name}"
                                        snackbarHostState.showSnackbar(statusText)
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Unlock failed: ${it.message}")
                                    }
                                }
                            },
                            enabled = workingFile != null && unlockPass.isNotEmpty()
                        ) {
                            Icon(Icons.Default.LockOpen, null)
                            Text(" Unlock Copy")
                        }
                    }
                }

                // Genuine Permanent Content-Stream Redaction
                item {
                    GlassCard(accentColor = VioletAccent) {
                        Text("Permanent Content-Stream Redaction", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Rewrites PDF content streams to permanently scrub sensitive text bytes with [REDACTED] (never just a visual black box).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = redactKeywords,
                            onValueChange = { redactKeywords = it },
                            label = { Text("Comma-separated sensitive words/numbers to redact") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        GlassPrimaryButton(
                            text = "Permanently Redact PDF",
                            icon = Icons.Default.Security,
                            accentColor = VioletAccent,
                            enabled = workingFile != null && redactKeywords.isNotBlank(),
                            onClick = {
                                val src = workingFile ?: return@GlassPrimaryButton
                                scope.launch {
                                    runCatching {
                                        val out = container.fileManager.createVaultTempFile("Redacted_${docName}")
                                        val res = container.securityEngine.permanentlyRedactTextAndAreas(
                                            src,
                                            out,
                                            redactKeywords.split(',').map { it.trim() }
                                        )
                                        val uri = container.fileManager.fileToUri(out)
                                        container.repository.registerOpenedDocument(uri, 1, 0)
                                        statusText = "Permanently scrubbed ${res.redactedOccurrences} occurrence(s) -> ${out.name}"
                                        snackbarHostState.showSnackbar(statusText)
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Redaction failed: ${it.message}")
                                    }
                                }
                            }
                        )
                    }
                }

                // Metadata Editor & Stripper
                item {
                    GlassCard(accentColor = CyanGlow) {
                        Text("Metadata Editor & Privacy Stripper", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = metaTitle,
                            onValueChange = { metaTitle = it },
                            label = { Text("Title") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = metaAuthor,
                            onValueChange = { metaAuthor = it },
                            label = { Text("Author") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val src = workingFile ?: return@OutlinedButton
                                    scope.launch {
                                        val out = container.fileManager.createVaultTempFile("CleanMeta_${docName}")
                                        container.securityEngine.updateMetadata(src, out, "", "", "", "", stripAllMetadata = true)
                                        statusText = "Stripped all metadata -> ${out.name}"
                                        snackbarHostState.showSnackbar(statusText)
                                    }
                                },
                                enabled = workingFile != null,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CleaningServices, null)
                                Text(" Strip All")
                            }
                            GlassPrimaryButton(
                                text = "Save Metadata",
                                enabled = workingFile != null,
                                onClick = {
                                    val src = workingFile ?: return@GlassPrimaryButton
                                    scope.launch {
                                        val out = container.fileManager.createVaultTempFile("Meta_${docName}")
                                        container.securityEngine.updateMetadata(src, out, metaTitle, metaAuthor, "", "", false)
                                        statusText = "Saved metadata -> ${out.name}"
                                        snackbarHostState.showSnackbar(statusText)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Cryptographic Signature Verification Results
                item {
                    GlassCard(accentColor = EmeraldSuccess) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.VerifiedUser, null, tint = EmeraldSuccess)
                            Text("Digital Signature Verification", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        if (sigReports.isEmpty()) {
                            Text("No embedded PKCS#7 digital signatures found in this document.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            sigReports.forEach { rep ->
                                GlassBadge(
                                    text = if (rep.cryptographicIntegrityValid) "CRYPTO VERIFIED" else "INVALID / UNVERIFIED",
                                    color = if (rep.cryptographicIntegrityValid) EmeraldSuccess else RoseDanger
                                )
                                Text("Signer: ${rep.signerName} (${rep.reason})", style = MaterialTheme.typography.bodySmall)
                                Text(rep.statusDetail, style = MaterialTheme.typography.labelSmall)
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
