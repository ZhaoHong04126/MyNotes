package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.InlineContentSegment
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.engine.ocr.LatexDrawableRenderer

/**
 * Renders mixed plain text and inline `$ ... $` LaTeX math (e.g. `"積分 $\\int f(x)\\,dx$"`)
 * seamlessly on baseline-aligned rows using Compose [Text] for text segments and
 * `JLatexMathDrawable` bitmaps sized and colored to match surrounding ink for math segments.
 *
 * When [content] contains no `$ ... $` delimiters, takes a zero-overhead pure-text fast path.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InlineMathTextView(
    content: String,
    fontSizePx: Float,
    colorArgb: Int,
    modifier: Modifier = Modifier,
    colorSpans: List<ColoredTextSpan> = emptyList(),
    lineHeightMultiplier: Float = 1.24f,
    wrapLines: Boolean = true,
) {
    val density = LocalDensity.current
    val safeFontSizePx = fontSizePx.coerceAtLeast(10f)
    val scaledFontSizeSp = with(density) { safeFontSizePx.toSp() }
    val scaledLineHeightSp = with(density) { (safeFontSizePx * lineHeightMultiplier).toSp() }

    val hasInlineMath = remember(content) {
        InlineMathContentParser.containsInlineMath(content)
    }

    // Pure text fast path — zero parsing/bitmap overhead when no $...$ math is present
    if (!hasInlineMath) {
        Text(
            text = buildColoredAnnotatedString(
                text = content,
                defaultColorArgb = colorArgb,
                colorSpans = colorSpans,
            ),
            style = TextStyle(
                fontSize = scaledFontSizeSp,
                lineHeight = scaledLineHeightSp,
                fontWeight = FontWeight.Normal,
            ),
            modifier = modifier,
        )
        return
    }

    val parsedLines = remember(content) {
        InlineMathContentParser.parseLines(content)
    }
    val lineSpacingDp = with(density) { (safeFontSizePx * 0.22f).coerceIn(2f, 12f).toDp() }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(lineSpacingDp),
    ) {
        parsedLines.forEach { lineSegments ->
            if (lineSegments.isEmpty()) {
                Text(
                    text = " ",
                    style = TextStyle(
                        fontSize = scaledFontSizeSp,
                        lineHeight = scaledLineHeightSp,
                    ),
                )
            } else if (wrapLines) {
                FlowRow(
                    horizontalArrangement = Arrangement.Start,
                    verticalArrangement = Arrangement.spacedBy(lineSpacingDp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    lineSegments.forEach { segment ->
                        RenderInlineSegment(
                            segment = segment,
                            fontSizePx = safeFontSizePx,
                            defaultColorArgb = colorArgb,
                            colorSpans = colorSpans,
                            lineHeightMultiplier = lineHeightMultiplier,
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                ) {
                    lineSegments.forEach { segment ->
                        RenderInlineSegment(
                            segment = segment,
                            fontSizePx = safeFontSizePx,
                            defaultColorArgb = colorArgb,
                            colorSpans = colorSpans,
                            lineHeightMultiplier = lineHeightMultiplier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderInlineSegment(
    segment: InlineContentSegment,
    fontSizePx: Float,
    defaultColorArgb: Int,
    colorSpans: List<ColoredTextSpan>,
    lineHeightMultiplier: Float,
) {
    val density = LocalDensity.current
    val scaledFontSizeSp = with(density) { fontSizePx.toSp() }
    val scaledLineHeightSp = with(density) { (fontSizePx * lineHeightMultiplier).toSp() }

    when (segment) {
        is InlineContentSegment.Text -> {
            val localSpans = remember(segment, colorSpans) {
                if (colorSpans.isEmpty()) {
                    emptyList()
                } else {
                    colorSpans.mapNotNull { span ->
                        val localStart = (span.start - segment.startIndex).coerceIn(0, segment.text.length)
                        val localEnd = (span.end - segment.startIndex).coerceIn(0, segment.text.length)
                        if (localEnd > localStart) {
                            ColoredTextSpan(localStart, localEnd, span.colorArgb)
                        } else {
                            null
                        }
                    }
                }
            }
            Text(
                text = buildColoredAnnotatedString(
                    text = segment.text,
                    defaultColorArgb = defaultColorArgb,
                    colorSpans = localSpans,
                ),
                style = TextStyle(
                    fontSize = scaledFontSizeSp,
                    lineHeight = scaledLineHeightSp,
                    fontWeight = FontWeight.Normal,
                ),
            )
        }

        is InlineContentSegment.Math -> {
            val segmentColor = remember(segment, defaultColorArgb, colorSpans) {
                InlineMathContentParser.resolveSegmentColorArgb(
                    segment = segment,
                    defaultColorArgb = defaultColorArgb,
                    colorSpans = colorSpans,
                )
            }
            // Oversample JLatexMath so inline formulas remain crisp across all zoom levels
            val renderTextSizePx = (fontSizePx * 2f).coerceIn(64f, 160f)
            val bitmap = rememberInlineLatexBitmap(
                latex = segment.latex,
                renderTextSizePx = renderTextSizePx,
                colorArgb = segmentColor,
            )

            if (bitmap != null) {
                // Optical scale aligns math x-height cleanly with surrounding CJK & Latin text
                val opticalScale = (fontSizePx * INLINE_MATH_OPTICAL_RATIO) / renderTextSizePx
                val displayWidthDp = with(density) {
                    (bitmap.width * opticalScale).coerceAtLeast(8f).toDp()
                }
                val displayHeightDp = with(density) {
                    (bitmap.height * opticalScale).coerceAtLeast(10f).toDp()
                }
                val mathHorizontalPadDp = with(density) {
                    (fontSizePx * 0.05f).coerceIn(1f, 6f).toDp()
                }
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "LaTeX: ${segment.latex}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .padding(horizontal = mathHorizontalPadDp)
                        .width(displayWidthDp)
                        .height(displayHeightDp),
                )
            } else {
                Text(
                    text = "$${segment.latex}$",
                    style = TextStyle(
                        fontSize = scaledFontSizeSp,
                        lineHeight = scaledLineHeightSp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.error,
                    ),
                )
            }
        }
    }
}

@Composable
private fun rememberInlineLatexBitmap(
    latex: String,
    renderTextSizePx: Float,
    colorArgb: Int,
): Bitmap? {
    val bitmap = remember(latex, renderTextSizePx, colorArgb) {
        LatexDrawableRenderer.renderToBitmap(
            latex = latex,
            textSizePx = renderTextSizePx,
            colorArgb = colorArgb,
            paddingPx = 2,
            backgroundColorArgb = android.graphics.Color.TRANSPARENT,
        )
    }
    DisposableEffect(bitmap) {
        onDispose {
            bitmap?.recycle()
        }
    }
    return bitmap
}

/**
 * Matches JLatexMath's nominal glyph height optically to surrounding Android/Compose CJK & Latin
 * body text while allowing tall operators (`\int`, `\sum`, `\frac`) to extend naturally.
 */
internal const val INLINE_MATH_OPTICAL_RATIO = 1.06f
