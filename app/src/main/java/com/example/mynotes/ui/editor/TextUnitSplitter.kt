package com.example.mynotes.ui.editor

import android.graphics.Paint
import android.text.TextPaint
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlin.math.max

/**
 * A single tokenized text unit inside a line of text.
 * - CJK ideographs, Kana, Hangul, and full-width symbols: 1 character per unit (MyScript Notes style).
 * - ASCII/Latin words, contractions (`don't`), hyphenated words (`well-known`), and numbers (`3.14`):
 *   1 word/number per unit.
 * - Inline LaTeX math (`$...$`): preserved intact as a single unit.
 */
internal data class TextUnitToken(
    val text: String,
    val start: Int,
    val end: Int,
    val isWhitespace: Boolean,
    val isNewline: Boolean = false,
    val isInlineMath: Boolean = false,
)

/**
 * Pure-Kotlin tokenizer & line layout engine that splits typed or OCR-converted text into
 * individual movable [TextBlock] entities modeled after MyScript Notes:
 * - Each CJK character is its own selectable/movable block.
 * - Each English/Latin word or number is its own selectable/movable block.
 * - Inline `$...$` LaTeX expressions stay intact as single blocks.
 * - Characters keep exact visual advance spacing so split blocks align seamlessly on the page.
 */
object TextUnitSplitter {

    /**
     * Returns true when [text] contains 2 or more independent movable text units.
     */
    fun canSplit(text: String): Boolean {
        var unitCount = 0
        for (token in tokenize(text)) {
            if (!token.isWhitespace && !token.isNewline) {
                unitCount++
                if (unitCount >= 2) return true
            }
        }
        return false
    }

    /**
     * Tokenizes [text] into ordered [TextUnitToken] items while preserving exact UTF-16
     * `[start, end)` indices into [text] so [ColoredTextSpan] ranges map cleanly.
     */
    internal fun tokenize(text: String): List<TextUnitToken> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<TextUnitToken>()
        val n = text.length
        var i = 0

        while (i < n) {
            val ch = text[i]

            // 1. Explicit newline
            if (ch == '\n') {
                result.add(
                    TextUnitToken(
                        text = "\n",
                        start = i,
                        end = i + 1,
                        isWhitespace = true,
                        isNewline = true,
                    ),
                )
                i++
                continue
            }
            if (ch == '\r') {
                val end = if (i + 1 < n && text[i + 1] == '\n') i + 2 else i + 1
                result.add(
                    TextUnitToken(
                        text = "\n",
                        start = i,
                        end = end,
                        isWhitespace = true,
                        isNewline = true,
                    ),
                )
                i = end
                continue
            }

            // 2. Inline whitespace run (spaces / tabs)
            if (ch.isWhitespace()) {
                val start = i
                while (i < n && text[i] != '\n' && text[i] != '\r' && text[i].isWhitespace()) {
                    i++
                }
                result.add(
                    TextUnitToken(
                        text = text.substring(start, i),
                        start = start,
                        end = i,
                        isWhitespace = true,
                    ),
                )
                continue
            }

            // 3. Inline LaTeX math block `$...$` (keep completely intact)
            if (ch == '$' && i + 1 < n && text[i + 1] != '$') {
                val closeIdx = findClosingInlineDollar(text, i + 1)
                if (closeIdx > i + 1) {
                    val expr = text.substring(i, closeIdx + 1)
                    if (InlineMathContentParser.containsInlineMath(expr)) {
                        result.add(
                            TextUnitToken(
                                text = expr,
                                start = i,
                                end = closeIdx + 1,
                                isWhitespace = false,
                                isInlineMath = true,
                            ),
                        )
                        i = closeIdx + 1
                        continue
                    }
                }
            }

            // 4. ASCII/Latin word or number (contiguous word chars + internal `'`, `-`, or decimal `.`)
            if (isLatinWordOrDigitStart(ch)) {
                val start = i
                i++
                while (i < n) {
                    val c = text[i]
                    when {
                        isLatinWordOrDigitPart(c) -> i++
                        (c == '\'' || c == '’' || c == '-') &&
                            i + 1 < n &&
                            isLatinWordOrDigitPart(text[i + 1]) &&
                            !text[i - 1].isDigit() -> i++
                        c == '.' &&
                            i + 1 < n &&
                            text[i + 1].isDigit() &&
                            text[i - 1].isDigit() -> i++
                        else -> break
                    }
                }
                result.add(
                    TextUnitToken(
                        text = text.substring(start, i),
                        start = start,
                        end = i,
                        isWhitespace = false,
                    ),
                )
                continue
            }

            // 5. Single Unicode code point (covers every CJK char, Extension B surrogate pair, Kana, Hangul, punctuation, emoji)
            val cp = Character.codePointAt(text, i)
            val charCount = Character.charCount(cp)
            val end = (i + charCount).coerceAtMost(n)
            result.add(
                TextUnitToken(
                    text = text.substring(i, end),
                    start = i,
                    end = end,
                    isWhitespace = false,
                ),
            )
            i = end
        }
        return result
    }

    /**
     * Splits [text] into seamlessly positioned individual [TextBlock] entities starting at
     * page-local block coordinates `(originX, originY)` (matching [TextBlockOverlayLayer]'s
     * internal horizontal/vertical padding).
     */
    fun splitIntoBlocks(
        pageId: String,
        text: String,
        originX: Float,
        originY: Float,
        fontSize: Float,
        defaultColorArgb: Int,
        colorSpans: List<ColoredTextSpan> = emptyList(),
        maxWidthWorld: Float = DocumentLayout.PAGE_WIDTH_WORLD - originX - InlineTextEditorLogic.INSERT_MARGIN_WORLD,
        idProvider: () -> String,
    ): List<TextBlock> {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return emptyList()

        val safeFontSize = fontSize.coerceIn(16f, 180f)
        val opaqueDefault = InkColorPalette.toOpaqueArgb(defaultColorArgb)
        val padH = TEXT_BLOCK_PAD_H_WORLD
        val padV = TEXT_BLOCK_PAD_V_WORLD
        val lineHeight = safeFontSize * 1.24f
        val lineSpacing = (safeFontSize * 0.22f).coerceIn(2f, 12f)
        val safeMaxTotalWidth = maxWidthWorld.coerceIn(64f, DocumentLayout.PAGE_WIDTH_WORLD)
        val maxContentWidth = (safeMaxTotalWidth - padH * 2f).coerceAtLeast(32f)

        val originTextX = originX + padH
        val maxLineRight = originTextX + maxContentWidth

        val paint = createTextPaintOrNull(safeFontSize)
        val renderMathSizePx = (safeFontSize * 2f).coerceIn(64f, 160f)
        val mathOpticalScale = (safeFontSize * INLINE_MATH_OPTICAL_RATIO) / renderMathSizePx

        val blocks = ArrayList<TextBlock>(tokens.size)
        var cursorX = originTextX
        var cursorY = originY
        var currentLineMaxHeight = lineHeight
        var lineHasContent = false

        fun advanceToNextLine() {
            cursorX = originTextX
            cursorY += currentLineMaxHeight + lineSpacing
            currentLineMaxHeight = lineHeight
            lineHasContent = false
        }

        for (token in tokens) {
            if (token.isNewline) {
                advanceToNextLine()
                continue
            }

            if (token.isWhitespace) {
                if (lineHasContent) {
                    val spaceAdvance = measurePlainAdvanceWorld(token.text, safeFontSize, paint)
                    cursorX += spaceAdvance
                }
                continue
            }

            val (advanceW, contentH) = if (token.isInlineMath) {
                val innerLatex = token.text.removePrefix("$").removeSuffix("$").trim()
                val (mw, mh) = measureInlineMathSizeWorld(
                    latex = innerLatex,
                    fontSizeWorld = safeFontSize,
                    renderMathSizePx = renderMathSizePx,
                    opticalScale = mathOpticalScale,
                )
                val mathPad = (safeFontSize * 0.05f).coerceIn(1f, 6f) * 2f
                (mw + mathPad) to max(lineHeight, mh)
            } else {
                measurePlainAdvanceWorld(token.text, safeFontSize, paint) to lineHeight
            }

            // Wrap to next line if this unit exceeds the right edge
            if (lineHasContent && cursorX + advanceW > maxLineRight) {
                advanceToNextLine()
            }

            val blockX = (cursorX - padH).coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - 32f).coerceAtLeast(0f))
            val blockY = cursorY.coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - 24f).coerceAtLeast(0f))
            val blockW = (advanceW + padH * 2f).coerceIn(24f, DocumentLayout.PAGE_WIDTH_WORLD)
            val blockH = (contentH + padV * 2f).coerceIn(20f, DocumentLayout.PAGE_HEIGHT_WORLD)
            val unitColor = resolveDominantColor(
                start = token.start,
                end = token.end,
                colorSpans = colorSpans,
                fallbackColorArgb = opaqueDefault,
            )

            blocks.add(
                TextBlock(
                    id = idProvider(),
                    pageId = pageId,
                    text = token.text,
                    x = blockX,
                    y = blockY,
                    width = blockW,
                    height = blockH,
                    fontSize = safeFontSize,
                    color = unitColor,
                    colorSpans = emptyList(),
                ),
            )

            cursorX += advanceW
            currentLineMaxHeight = max(currentLineMaxHeight, contentH)
            lineHasContent = true
        }

        return blocks
    }

    /**
     * Splits an existing [block] in-place into individual CJK character / English word [TextBlock]s.
     * Returns a singleton list containing [block] unchanged if it cannot be split further.
     */
    fun splitExistingBlock(
        block: TextBlock,
        idProvider: () -> String,
    ): List<TextBlock> {
        if (!canSplit(block.text)) return listOf(block)
        val split = splitIntoBlocks(
            pageId = block.pageId,
            text = block.text,
            originX = block.x,
            originY = block.y,
            fontSize = block.fontSize,
            defaultColorArgb = block.color,
            colorSpans = block.colorSpans,
            maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - block.x).coerceAtLeast(block.width),
            idProvider = idProvider,
        )
        return if (split.size >= 2) split else listOf(block)
    }

    private fun resolveDominantColor(
        start: Int,
        end: Int,
        colorSpans: List<ColoredTextSpan>,
        fallbackColorArgb: Int,
    ): Int {
        if (colorSpans.isEmpty()) return fallbackColorArgb
        var bestColor = fallbackColorArgb
        var bestOverlap = 0
        for (span in colorSpans) {
            val overlapStart = max(start, span.start)
            val overlapEnd = minOf(end, span.end)
            val overlap = overlapEnd - overlapStart
            if (overlap > bestOverlap) {
                bestOverlap = overlap
                bestColor = InkColorPalette.toOpaqueArgb(span.colorArgb)
            }
        }
        return bestColor
    }

    private fun findClosingInlineDollar(text: String, fromIndex: Int): Int {
        var i = fromIndex
        while (i < text.length) {
            val ch = text[i]
            if (ch == '\n' || ch == '\r') return -1
            if (ch == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (ch == '$') return i
            i++
        }
        return -1
    }

    private fun isLatinWordOrDigitStart(ch: Char): Boolean =
        (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '_' ||
            (ch.code in 0x00C0..0x024F) // Latin Extended accented letters

    private fun isLatinWordOrDigitPart(ch: Char): Boolean =
        isLatinWordOrDigitStart(ch)

    private fun createTextPaintOrNull(fontSizeWorld: Float): TextPaint? = runCatching {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSizeWorld
        }
    }.getOrNull()

    private fun measurePlainAdvanceWorld(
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
            TextBlockSizeEstimator.estimatePlainTextFallbackWidth(text, fontSizeWorld)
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
                colorArgb = android.graphics.Color.BLACK,
                paddingPx = 2,
                backgroundColorArgb = android.graphics.Color.TRANSPARENT,
            )
        }.getOrNull()

        if (drawable != null && drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            return (drawable.intrinsicWidth * opticalScale) to (drawable.intrinsicHeight * opticalScale)
        }
        return TextBlockSizeEstimator.estimateInlineMathFallbackSize(latex, fontSizeWorld)
    }
}
