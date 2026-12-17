package com.example.mynotes.ui.editor

import android.graphics.Color
import android.graphics.Paint
import android.text.TextPaint
import com.example.mynotes.domain.model.InlineContentSegment
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlin.math.ceil
import kotlin.math.max

/**
 * Estimated tight world-coordinate bounding dimensions (`0..1000 x 0..1414`) for a rendered
 * [com.example.mynotes.domain.model.TextBlock] (plain text or mixed text + inline `$ ... $` math).
 */
data class EstimatedBlockSize(
    val widthWorld: Float,
    val heightWorld: Float,
)

/**
 * Measures the natural rendered size of plain or mixed inline-math [TextBlock] content in A4
 * world coordinates so newly converted and edited blocks tightly hug their typography instead of
 * inheriting oversized handwritten bounding boxes.
 *
 * Uses Android [TextPaint] + [LatexDrawableRenderer] at runtime and falls back cleanly to
 * pure-Kotlin CJK/Latin/LaTeX metrics in headless JVM unit tests.
 */
object TextBlockSizeEstimator {

    fun estimateWorldSize(
        content: String,
        fontSizeWorld: Float,
        maxWidthWorld: Float = DocumentLayout.PAGE_WIDTH_WORLD - 32f,
    ): EstimatedBlockSize {
        val safeFontSize = fontSizeWorld.coerceIn(16f, 180f)
        val padH = TEXT_BLOCK_PAD_H_WORLD * 2f
        val padV = TEXT_BLOCK_PAD_V_WORLD * 2f
        val safeMaxTotalWidth = maxWidthWorld.coerceIn(48f, DocumentLayout.PAGE_WIDTH_WORLD)
        val maxContentWidth = (safeMaxTotalWidth - padH).coerceAtLeast(32f)

        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return EstimatedBlockSize(
                widthWorld = (safeFontSize + padH).coerceIn(32f, safeMaxTotalWidth),
                heightWorld = (safeFontSize * 1.24f + padV).coerceAtLeast(24f),
            )
        }

        val textPaint = createTextPaintOrNull(safeFontSize)
        val lineHeight = safeFontSize * 1.24f
        val lineSpacing = (safeFontSize * 0.22f).coerceIn(2f, 12f)
        val mathHorizontalPad = (safeFontSize * 0.05f).coerceIn(1f, 6f) * 2f
        val renderMathSizePx = (safeFontSize * 2f).coerceIn(64f, 160f)
        val mathOpticalScale = (safeFontSize * INLINE_MATH_OPTICAL_RATIO) / renderMathSizePx

        val parsedLines = InlineMathContentParser.parseLines(trimmed)
        var maxLineWidth = 0f
        var totalHeight = 0f

        parsedLines.forEachIndexed { lineIdx, segments ->
            if (lineIdx > 0) {
                totalHeight += lineSpacing
            }
            if (segments.isEmpty()) {
                totalHeight += lineHeight
                return@forEachIndexed
            }

            var currentRowWidth = 0f
            var currentRowHeight = lineHeight
            var rowCount = 0

            for (seg in segments) {
                val (segWidth, segHeight) = when (seg) {
                    is InlineContentSegment.Text -> {
                        val measured = measurePlainTextWidthWorld(seg.text, safeFontSize, textPaint)
                        if (measured > maxContentWidth && segments.size == 1) {
                            val wrappedLines = ceil(measured / maxContentWidth).toInt().coerceAtLeast(1)
                            maxContentWidth to (wrappedLines * lineHeight)
                        } else {
                            measured to lineHeight
                        }
                    }

                    is InlineContentSegment.Math -> {
                        val (mathW, mathH) = measureInlineMathSizeWorld(
                            latex = seg.latex,
                            fontSizeWorld = safeFontSize,
                            renderMathSizePx = renderMathSizePx,
                            opticalScale = mathOpticalScale,
                        )
                        (mathW + mathHorizontalPad) to max(lineHeight, mathH)
                    }
                }

                if (currentRowWidth > 0f && currentRowWidth + segWidth > maxContentWidth) {
                    maxLineWidth = max(maxLineWidth, currentRowWidth)
                    totalHeight += currentRowHeight + if (rowCount > 0) lineSpacing else 0f
                    rowCount++
                    currentRowWidth = segWidth.coerceAtMost(maxContentWidth)
                    currentRowHeight = segHeight
                } else {
                    currentRowWidth += segWidth
                    currentRowHeight = max(currentRowHeight, segHeight)
                }
            }

            maxLineWidth = max(maxLineWidth, currentRowWidth.coerceAtMost(maxContentWidth))
            totalHeight += currentRowHeight + if (rowCount > 0) lineSpacing else 0f
        }

        val finalWidth = (maxLineWidth + padH).coerceIn(32f, safeMaxTotalWidth)
        val finalHeight = (totalHeight + padV).coerceIn(24f, DocumentLayout.PAGE_HEIGHT_WORLD)
        return EstimatedBlockSize(widthWorld = finalWidth, heightWorld = finalHeight)
    }

    internal fun estimatePlainTextFallbackWidth(text: String, fontSizeWorld: Float): Float {
        var units = 0f
        for (ch in text) {
            units += when {
                ch == ' ' || ch == '\t' -> 0.34f
                isWideCjkChar(ch) -> 1.02f
                ch.isUpperCase() -> 0.68f
                ch in "ilI1.,;:!|'" -> 0.34f
                ch in "mwMW" -> 0.82f
                else -> 0.56f
            }
        }
        return units * fontSizeWorld
    }

    internal fun estimateInlineMathFallbackSize(latex: String, fontSizeWorld: Float): Pair<Float, Float> {
        val compact = latex
            .replace(Regex("""\\(left|right|displaystyle|textstyle|,|;|!|quad|qquad)"""), " ")
            .replace(Regex("""\\[a-zA-Z]+"""), "X")
            .replace("{", "")
            .replace("}", "")
            .trim()
        val hasTallOperator = latex.contains("\\int") ||
            latex.contains("\\sum") ||
            latex.contains("\\prod") ||
            latex.contains("\\frac")
        val width = max(fontSizeWorld * 0.9f, compact.length * fontSizeWorld * 0.58f)
        val height = if (hasTallOperator) fontSizeWorld * 2.15f else fontSizeWorld * 1.35f
        return width to height
    }

    private fun createTextPaintOrNull(fontSizeWorld: Float): TextPaint? = runCatching {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizeWorld
        }
    }.getOrNull()

    private fun measurePlainTextWidthWorld(
        text: String,
        fontSizeWorld: Float,
        paint: TextPaint?,
    ): Float {
        if (text.isEmpty()) return 0f
        val androidMeasured = paint?.let {
            runCatching { it.measureText(text) }.getOrNull()
        }
        return if (androidMeasured != null && androidMeasured > 0f) {
            androidMeasured
        } else {
            estimatePlainTextFallbackWidth(text, fontSizeWorld)
        }
    }

    private fun measureInlineMathSizeWorld(
        latex: String,
        fontSizeWorld: Float,
        renderMathSizePx: Float,
        opticalScale: Float,
    ): Pair<Float, Float> {
        val drawable = runCatching {
            LatexDrawableRenderer.createDrawable(
                latex = latex,
                textSizePx = renderMathSizePx,
                colorArgb = Color.BLACK,
                paddingPx = 2,
                backgroundColorArgb = Color.TRANSPARENT,
            )
        }.getOrNull()

        if (drawable != null && drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            return (drawable.intrinsicWidth * opticalScale) to (drawable.intrinsicHeight * opticalScale)
        }
        return estimateInlineMathFallbackSize(latex, fontSizeWorld)
    }

    private fun isWideCjkChar(ch: Char): Boolean {
        val code = ch.code
        return code in 0x2E80..0x9FFF ||
            code in 0xF900..0xFAFF ||
            code in 0xFE30..0xFE4F ||
            code in 0xFF00..0xFF60 ||
            code in 0x3000..0x303F
    }
}
