package com.example.mynotes.domain.model

/**
 * Contiguous character range `[start, end)` within [TextBlock.text] colored with [colorArgb]
 * so multi-color handwritten sentences preserve each word/segment's original ink color.
 */
data class ColoredTextSpan(
    val start: Int,
    val end: Int,
    val colorArgb: Int,
)

/**
 * Movable/editable printed text block converted from handwritten strokes via offline ML Kit
 * Digital Ink Recognition, positioned in page-local A4 world coordinates (`0..1000 x 0..1414`).
 */
data class TextBlock(
    val id: String,
    val pageId: String,
    val text: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fontSize: Float = 42f,
    val color: Int = 0xFF1C1F26.toInt(),
    val colorSpans: List<ColoredTextSpan> = emptyList(),
    val groupId: String? = null,
)
