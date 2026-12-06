package com.example.pdfengine

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class PdfFormFieldType {
    TEXT, CHECKBOX, RADIO, DROPDOWN, DATE, UNKNOWN
}

data class PdfFormFieldItem(
    val fullyQualifiedName: String,
    val label: String,
    val type: PdfFormFieldType,
    val value: String,
    val checked: Boolean = false,
    val options: List<String> = emptyList(),
    val isRequired: Boolean = false,
    val isReadOnly: Boolean = false
)

data class FormValidationError(
    val fieldName: String,
    val message: String
)

class PdfFormsEngine {

    suspend fun loadFormFields(file: File, password: String? = null): List<PdfFormFieldItem> =
        withContext(Dispatchers.IO) {
            val doc = if (!password.isNullOrEmpty()) PDDocument.load(file, password) else PDDocument.load(file)
            doc.use { pdDoc ->
                val acroForm: PDAcroForm = pdDoc.documentCatalog.acroForm ?: return@use emptyList()
                acroForm.fieldTree.mapNotNull { field ->
                    toFieldItem(field)
                }
            }
        }

    private fun toFieldItem(field: PDField): PdfFormFieldItem? {
        val name = field.fullyQualifiedName ?: return null
        val label = field.alternateFieldName?.takeIf { it.isNotBlank() } ?: name
        return when (field) {
            is PDCheckBox -> PdfFormFieldItem(
                fullyQualifiedName = name,
                label = label,
                type = PdfFormFieldType.CHECKBOX,
                value = field.valueAsString.orEmpty(),
                checked = field.isChecked,
                isRequired = field.isRequired,
                isReadOnly = field.isReadOnly
            )
            is PDRadioButton -> PdfFormFieldItem(
                fullyQualifiedName = name,
                label = label,
                type = PdfFormFieldType.RADIO,
                value = field.value.orEmpty(),
                options = field.onValues.toList(),
                isRequired = field.isRequired,
                isReadOnly = field.isReadOnly
            )
            is PDComboBox -> PdfFormFieldItem(
                fullyQualifiedName = name,
                label = label,
                type = PdfFormFieldType.DROPDOWN,
                value = field.value.firstOrNull().orEmpty(),
                options = field.options.orEmpty(),
                isRequired = field.isRequired,
                isReadOnly = field.isReadOnly
            )
            is PDListBox -> PdfFormFieldItem(
                fullyQualifiedName = name,
                label = label,
                type = PdfFormFieldType.DROPDOWN,
                value = field.value.firstOrNull().orEmpty(),
                options = field.options.orEmpty(),
                isRequired = field.isRequired,
                isReadOnly = field.isReadOnly
            )
            is PDTextField -> {
                val isDate = name.contains("date", ignoreCase = true) || label.contains("date", ignoreCase = true)
                PdfFormFieldItem(
                    fullyQualifiedName = name,
                    label = label,
                    type = if (isDate) PdfFormFieldType.DATE else PdfFormFieldType.TEXT,
                    value = field.value.orEmpty(),
                    isRequired = field.isRequired,
                    isReadOnly = field.isReadOnly
                )
            }
            else -> null
        }
    }

    fun validateFields(fields: List<PdfFormFieldItem>): List<FormValidationError> {
        val errors = mutableListOf<FormValidationError>()
        val dateRegex = Regex("^(\\d{4}-\\d{2}-\\d{2}|\\d{2}/\\d{2}/\\d{4})$")
        for (f in fields) {
            if (f.isRequired && f.type != PdfFormFieldType.CHECKBOX && f.value.isBlank()) {
                errors.add(FormValidationError(f.label, "Required field cannot be empty."))
            }
            if (f.type == PdfFormFieldType.DATE && f.value.isNotBlank() && !dateRegex.matches(f.value.trim())) {
                errors.add(FormValidationError(f.label, "Use YYYY-MM-DD or MM/DD/YYYY date format."))
            }
        }
        return errors
    }

    suspend fun saveFilledForm(
        sourceFile: File,
        outputFile: File,
        updatedFields: List<PdfFormFieldItem>,
        flatten: Boolean = false,
        password: String? = null
    ): File = withContext(Dispatchers.IO) {
        val doc = if (!password.isNullOrEmpty()) PDDocument.load(sourceFile, password) else PDDocument.load(sourceFile)
        doc.use { pdDoc ->
            val acroForm = pdDoc.documentCatalog.acroForm
                ?: throw IllegalStateException("This PDF does not contain interactive AcroForm fields.")
            val map = updatedFields.associateBy { it.fullyQualifiedName }
            for (field in acroForm.fieldTree) {
                val item = map[field.fullyQualifiedName] ?: continue
                if (field.isReadOnly) continue
                when (field) {
                    is PDCheckBox -> if (item.checked) field.check() else field.unCheck()
                    is PDRadioButton -> if (item.value.isNotBlank()) runCatching { field.value = item.value }
                    is PDComboBox -> if (item.value.isNotBlank()) runCatching { field.setValue(item.value) }
                    is PDListBox -> if (item.value.isNotBlank()) runCatching { field.setValue(item.value) }
                    is PDTextField -> runCatching { field.value = item.value }
                }
            }
            acroForm.refreshAppearances()
            if (flatten) {
                acroForm.flatten()
            }
            pdDoc.save(outputFile)
        }
        outputFile
    }
}
