package com.example.pdfengine

import kotlinx.serialization.Serializable

enum class EditorToolType(val label: String) {
    SELECT("Select / Move"),
    TEXT("Text Overlay"),
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strikethrough"),
    FREEHAND("Draw"),
    RECTANGLE("Rectangle"),
    ARROW("Arrow"),
    COMMENT("Sticky Note"),
    STAMP("Stamp"),
    WATERMARK("Watermark"),
    SIGNATURE("Signature"),
    IMAGE("Image")
}

@Serializable
data class NormalizedPoint(val x: Float, val y: Float)

@Serializable
data class PdfOverlayAnnotation(
    val localId: String,
    val pageIndex: Int,
    val toolType: String,
    val leftNorm: Float = 0.1f,
    val topNorm: Float = 0.1f,
    val rightNorm: Float = 0.4f,
    val bottomNorm: Float = 0.18f,
    val text: String = "",
    val fontSizeSp: Float = 14f,
    val colorArgb: Long = 0xFF00E5FF,
    val strokeWidthNorm: Float = 0.006f,
    val points: List<NormalizedPoint> = emptyList(),
    val imagePath: String? = null
)

@Serializable
data class SignatureStrokesPayload(
    val strokes: List<List<NormalizedPoint>>
)
