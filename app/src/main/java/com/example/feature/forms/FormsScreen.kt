package com.example.feature.forms

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.AppContainer
import com.example.design.GlassCard
import com.example.design.GlassPrimaryButton
import com.example.design.GlassTopBar
import com.example.design.LiquidGlassBackground
import com.example.navigation.LtRoute
import com.example.pdfengine.PdfFormFieldItem
import com.example.pdfengine.PdfFormFieldType
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.RoseDanger
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FormsScreen(
    initialUriString: String?,
    container: AppContainer,
    darkTheme: Boolean,
    onBack: () -> Unit,
    onNavigate: (LtRoute) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var workingFile by remember { mutableStateOf<File?>(null) }
    var docName by remember { mutableStateOf("") }
    var fields by remember { mutableStateOf<List<PdfFormFieldItem>>(emptyList()) }
    var flattenExport by remember { mutableStateOf(false) }
    var validationErrors by remember { mutableStateOf<List<String>>(emptyList()) }

    fun loadPdf(uri: Uri) {
        scope.launch {
            runCatching {
                val tmp = container.fileManager.copyUriToTempFile(uri, "form_", ".pdf")
                workingFile = tmp
                docName = container.fileManager.resolveDisplayName(uri)
                fields = container.formsEngine.loadFormFields(tmp)
                validationErrors = emptyList()
            }.onFailure {
                snackbarHostState.showSnackbar("Failed to load PDF form: ${it.message}")
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::loadPdf)
    }

    LaunchedEffect(initialUriString) {
        if (!initialUriString.isNullOrBlank() && workingFile == null) {
            loadPdf(Uri.parse(initialUriString))
        }
    }

    LiquidGlassBackground(darkTheme = darkTheme) {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                GlassTopBar(
                    title = "PDF Forms (AcroForm)",
                    subtitle = docName.ifBlank { "Fill, Validate & Export Interactive Forms" },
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
                        text = docName.ifBlank { "Open PDF Form" },
                        icon = Icons.Default.FileOpen,
                        onClick = { picker.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (workingFile != null && fields.isEmpty()) {
                    item {
                        GlassCard(accentColor = ElectricBlue) {
                            Text("No AcroForm Fields Found", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "This PDF does not contain embedded interactive AcroForm fields. You can still fill static forms using Text Overlays in Edit PDF.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                itemsIndexed(fields) { index, field ->
                    GlassCard(accentColor = CyanGlow) {
                        Text(
                            text = field.label + if (field.isRequired) " *" else "",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        when (field.type) {
                            PdfFormFieldType.CHECKBOX -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = field.checked,
                                        enabled = !field.isReadOnly,
                                        onCheckedChange = { checked ->
                                            fields = fields.mapIndexed { i, it ->
                                                if (i == index) it.copy(checked = checked) else it
                                            }
                                        }
                                    )
                                    Text(if (field.checked) "Checked" else "Unchecked")
                                }
                            }
                            PdfFormFieldType.RADIO -> {
                                field.options.forEach { opt ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(
                                            selected = field.value == opt,
                                            enabled = !field.isReadOnly,
                                            onClick = {
                                                fields = fields.mapIndexed { i, it ->
                                                    if (i == index) it.copy(value = opt) else it
                                                }
                                            }
                                        )
                                        Text(opt)
                                    }
                                }
                            }
                            PdfFormFieldType.DROPDOWN -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    field.options.forEach { opt ->
                                        FilterChip(
                                            selected = field.value == opt,
                                            onClick = {
                                                if (!field.isReadOnly) {
                                                    fields = fields.mapIndexed { i, it ->
                                                        if (i == index) it.copy(value = opt) else it
                                                    }
                                                }
                                            },
                                            label = { Text(opt) }
                                        )
                                    }
                                }
                            }
                            else -> {
                                OutlinedTextField(
                                    value = field.value,
                                    enabled = !field.isReadOnly,
                                    onValueChange = { v ->
                                        fields = fields.mapIndexed { i, it ->
                                            if (i == index) it.copy(value = v) else it
                                        }
                                    },
                                    label = {
                                        Text(if (field.type == PdfFormFieldType.DATE) "Date (YYYY-MM-DD)" else "Value")
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                if (validationErrors.isNotEmpty()) {
                    item {
                        GlassCard(accentColor = RoseDanger) {
                            validationErrors.forEach { err ->
                                Text("• $err", color = RoseDanger, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (fields.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = flattenExport, onCheckedChange = { flattenExport = it })
                            Text("Flatten fields on export (uncheck to preserve editable AcroForm)")
                        }
                        GlassPrimaryButton(
                            text = "Validate & Export Filled PDF",
                            icon = Icons.Default.Save,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val src = workingFile ?: return@GlassPrimaryButton
                                val errs = container.formsEngine.validateFields(fields)
                                if (errs.isNotEmpty()) {
                                    validationErrors = errs.map { "${it.fieldName}: ${it.message}" }
                                    return@GlassPrimaryButton
                                }
                                validationErrors = emptyList()
                                scope.launch {
                                    runCatching {
                                        val out = container.fileManager.createVaultTempFile("Filled_${docName}")
                                        container.formsEngine.saveFilledForm(src, out, fields, flatten = flattenExport)
                                        val uri = container.fileManager.fileToUri(out)
                                        container.repository.registerOpenedDocument(uri, 1, 0)
                                        snackbarHostState.showSnackbar("Saved filled form: ${out.name}")
                                        onNavigate(LtRoute.Reader(uri.toString()))
                                    }.onFailure {
                                        snackbarHostState.showSnackbar("Save failed: ${it.message}")
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
