package com.example.mynotes.domain.model

/**
 * Single parsed token within a mixed text + inline math string (e.g. `"積分 $\\int f(x)\\,dx$"`).
 *
 * [startIndex] and [endIndex] record the inclusive-start, exclusive-end offsets in the original
 * source string so per-segment [ColoredTextSpan] colors map cleanly onto both text and math tokens.
 */
sealed class InlineContentSegment {
    abstract val startIndex: Int
    abstract val endIndex: Int

    data class Text(
        val text: String,
        override val startIndex: Int,
        override val endIndex: Int,
    ) : InlineContentSegment()

    data class Math(
        val latex: String,
        override val startIndex: Int,
        override val endIndex: Int,
    ) : InlineContentSegment()
}

/**
 * Movable/editable mixed text + inline LaTeX block positioned in page-local A4 world coordinates
 * (`0..1000 x 0..1414`), using `$ ... $` delimiters for inline math formulas (for example,
 * `"積分 $\\int f(x)\\,dx$"`).
 *
 * Persists seamlessly alongside plain [TextBlock]s in `{pageId}.text.json` via [toTextBlock] /
 * [fromTextBlock] so mixed blocks automatically participate in atomic JSON persistence, undo/redo,
 * lasso selection, drag/resize, copy/paste, and HomeScreen/sidebar thumbnail rendering.
 */
data class RichTextMathBlock(
    val id: String,
    val pageId: String = "",
    val content: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fontSize: Float = 42f,
    val colorArgb: Int = 0xFF1C1F26.toInt(),
    val colorSpans: List<ColoredTextSpan> = emptyList(),
) {
    val hasInlineMath: Boolean
        get() = InlineMathContentParser.containsInlineMath(content)

    fun toTextBlock(): TextBlock = TextBlock(
        id = id,
        pageId = pageId,
        text = content,
        x = x,
        y = y,
        width = width,
        height = height,
        fontSize = fontSize,
        color = colorArgb,
        colorSpans = colorSpans,
    )

    companion object {
        fun fromTextBlock(block: TextBlock): RichTextMathBlock = RichTextMathBlock(
            id = block.id,
            pageId = block.pageId,
            content = block.text,
            x = block.x,
            y = block.y,
            width = block.width,
            height = block.height,
            fontSize = block.fontSize,
            colorArgb = block.color,
            colorSpans = block.colorSpans,
        )
    }
}

/**
 * Pure-Kotlin inline `$ ... $` LaTeX markup parser supporting:
 * - Single-dollar inline math (`$...$`) and graceful double-dollar (`$$...$$`) delimiters
 * - Escaped literal dollar signs (`\$`) outside math mode
 * - Graceful fallback to plain text for unmatched opening `$` or empty `$$`
 * - Multi-line splitting via [parseLines] preserving original character indices
 */
object InlineMathContentParser {

    /**
     * Fast check returning `true` iff [content] contains at least one valid non-empty `$ ... $`
     * inline math segment.
     */
    fun containsInlineMath(content: String): Boolean {
        if (!content.contains('$')) return false
        return parse(content).any { it is InlineContentSegment.Math }
    }

    /**
     * Parses a single string into alternating [InlineContentSegment.Text] and
     * [InlineContentSegment.Math] tokens.
     */
    fun parse(content: String, baseOffset: Int = 0): List<InlineContentSegment> {
        if (content.isEmpty()) return emptyList()
        if (!content.contains('$')) {
            return listOf(
                InlineContentSegment.Text(
                    text = content,
                    startIndex = baseOffset,
                    endIndex = baseOffset + content.length,
                ),
            )
        }

        val segments = mutableListOf<InlineContentSegment>()
        val textBuffer = StringBuilder()
        var textStart = 0
        var i = 0
        val n = content.length

        fun flushText(endPos: Int) {
            if (textBuffer.isNotEmpty()) {
                segments.add(
                    InlineContentSegment.Text(
                        text = textBuffer.toString(),
                        startIndex = baseOffset + textStart,
                        endIndex = baseOffset + endPos,
                    ),
                )
                textBuffer.setLength(0)
            }
        }

        while (i < n) {
            val ch = content[i]
            // Escaped literal dollar sign outside math mode: \$
            if (ch == '\\' && i + 1 < n && content[i + 1] == '$') {
                if (textBuffer.isEmpty()) textStart = i
                textBuffer.append('$')
                i += 2
                continue
            }

            if (ch == '$') {
                val isDouble = (i + 1 < n && content[i + 1] == '$')
                val delimLen = if (isDouble) 2 else 1
                val mathContentStart = i + delimLen
                val closingIndex = findClosingDollar(content, mathContentStart, isDouble)

                if (closingIndex != -1) {
                    val rawLatex = content.substring(mathContentStart, closingIndex).trim()
                    if (rawLatex.isNotEmpty()) {
                        flushText(i)
                        val tokenEnd = closingIndex + delimLen
                        segments.add(
                            InlineContentSegment.Math(
                                latex = rawLatex,
                                startIndex = baseOffset + i,
                                endIndex = baseOffset + tokenEnd,
                            ),
                        )
                        i = tokenEnd
                        textStart = i
                        continue
                    }
                }
            }

            if (textBuffer.isEmpty()) textStart = i
            textBuffer.append(ch)
            i++
        }

        flushText(n)
        return segments
    }

    /**
     * Splits [content] by newline (`\n`) and parses each line into its [InlineContentSegment]s
     * while preserving exact indices relative to the full [content] string.
     */
    fun parseLines(content: String): List<List<InlineContentSegment>> {
        if (content.isEmpty()) return emptyList()
        val lines = mutableListOf<List<InlineContentSegment>>()
        var lineStart = 0
        val n = content.length
        while (lineStart <= n) {
            val nl = content.indexOf('\n', lineStart)
            val lineEnd = if (nl == -1) n else nl
            val lineSlice = content.substring(lineStart, lineEnd)
            lines.add(parse(lineSlice, baseOffset = lineStart))
            if (nl == -1) break
            lineStart = nl + 1
        }
        return lines
    }

    /**
     * Resolves the color ARGB for an [InlineContentSegment] given optional [colorSpans],
     * falling back to [defaultColorArgb] when no span covers the segment.
     */
    fun resolveSegmentColorArgb(
        segment: InlineContentSegment,
        defaultColorArgb: Int,
        colorSpans: List<ColoredTextSpan>,
    ): Int {
        if (colorSpans.isEmpty()) return defaultColorArgb
        val mid = (segment.startIndex + segment.endIndex) / 2
        val covering = colorSpans.firstOrNull { mid in it.start until it.end }
            ?: colorSpans.firstOrNull { span ->
                span.start < segment.endIndex && span.end > segment.startIndex
            }
        return covering?.colorArgb ?: defaultColorArgb
    }

    private fun findClosingDollar(content: String, fromIndex: Int, isDouble: Boolean): Int {
        val n = content.length
        var j = fromIndex
        while (j < n) {
            val ch = content[j]
            if (ch == '\\' && j + 1 < n) {
                // Skip escaped characters inside math (e.g., \$)
                j += 2
                continue
            }
            if (ch == '$') {
                if (isDouble) {
                    if (j + 1 < n && content[j + 1] == '$') {
                        return j
                    }
                } else {
                    return j
                }
            }
            j++
        }
        return -1
    }
}
