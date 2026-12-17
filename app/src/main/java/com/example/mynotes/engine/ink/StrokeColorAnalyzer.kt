package com.example.mynotes.engine.ink

import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.example.mynotes.domain.model.ColoredTextSpan
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin weighted color sample used to determine the dominant ink color and detect
 * multi-color selections without requiring native Android / Jetpack Ink JNI bindings in tests.
 */
data class WeightedColorSample(
    val colorArgb: Int,
    val weight: Float,
)

/**
 * Result of analyzing the non-highlighter ink colors in a Lasso selection.
 *
 * - [dominantColorArgb] is the highest-weight opaque ink color (weighted by stroke length and point count).
 * - [detectedColors] lists all distinct opaque ink colors ordered by descending total weight.
 */
data class StrokeColorAnalysis(
    val dominantColorArgb: Int,
    val detectedColors: List<Int>,
) {
    val isMultiColor: Boolean
        get() = detectedColors.size > 1
}

/**
 * Pure-Kotlin geometric representation of a stroke for spatial same-color clustering.
 */
data class PositionedColorStroke(
    val strokeIndex: Int,
    val colorArgb: Int,
    val bounds: WorldBounds,
)

/**
 * A spatially contiguous group of strokes sharing the same opaque ink color.
 */
data class ColorStrokeCluster(
    val strokeIndices: List<Int>,
    val colorArgb: Int,
    val bounds: WorldBounds,
    val lineIndex: Int,
    val gapBeforeWorld: Float,
)

/**
 * Result of spatially segmenting a multi-color math expression along X.
 */
data class MathColorSegmentation(
    val clusters: List<ColorStrokeCluster>,
    val isHorizontallySeparable: Boolean,
)

/**
 * Result of joining per-cluster recognized text fragments into a single string with exact
 * character-range [ColoredTextSpan]s.
 */
data class ColoredTextAssembly(
    val text: String,
    val spans: List<ColoredTextSpan>,
)

/**
 * Extracts dominant/distinct handwritten ink colors and spatially segments multi-color strokes
 * into ordered same-color runs so both Text (`T`) and Math (`Σ`) conversions preserve the exact
 * ink color of every word or sub-expression.
 */
object StrokeColorAnalyzer {

    /**
     * Analyzes [selectedStrokes] to determine the dominant printable ink color and all distinct
     * detected pen colors (ordered by descending stroke arc-length + point-count weight).
     */
    fun analyzeStrokes(selectedStrokes: List<Stroke>): StrokeColorAnalysis {
        if (selectedStrokes.isEmpty()) {
            return StrokeColorAnalysis(
                dominantColorArgb = InkColorPalette.BLACK_ARGB,
                detectedColors = listOf(InkColorPalette.BLACK_ARGB),
            )
        }

        val penStrokes = selectedStrokes.filterNot { InkEraserEngine.isHighlighterStroke(it) }
        val effectiveStrokes = if (penStrokes.isNotEmpty()) penStrokes else selectedStrokes

        val scratch = StrokeInput()
        val samples = ArrayList<WeightedColorSample>(effectiveStrokes.size)

        for (stroke in effectiveStrokes) {
            val inputs = stroke.inputs
            val count = inputs.size
            var arcLength = 0f
            var prevX = 0f
            var prevY = 0f
            for (i in 0 until count) {
                inputs.populate(i, scratch)
                if (i > 0) {
                    arcLength += hypot(scratch.x - prevX, scratch.y - prevY)
                }
                prevX = scratch.x
                prevY = scratch.y
            }
            val weight = (arcLength + count * 2f).coerceAtLeast(1f)
            samples.add(
                WeightedColorSample(
                    colorArgb = stroke.brush.colorIntArgb,
                    weight = weight,
                ),
            )
        }

        return analyzeWeightedSamples(samples)
    }

    /**
     * Pure-Kotlin aggregation over [WeightedColorSample]s. Normalizes RGB to opaque ARGB,
     * filters out near-white invisible strokes when darker ink is present, and ranks colors by
     * descending total weight.
     */
    fun analyzeWeightedSamples(samples: List<WeightedColorSample>): StrokeColorAnalysis {
        if (samples.isEmpty()) {
            return StrokeColorAnalysis(
                dominantColorArgb = InkColorPalette.BLACK_ARGB,
                detectedColors = listOf(InkColorPalette.BLACK_ARGB),
            )
        }

        val weightsByColor = LinkedHashMap<Int, Float>()
        for (sample in samples) {
            if (sample.weight <= 0f) continue
            val opaque = InkColorPalette.toOpaqueArgb(sample.colorArgb)
            weightsByColor[opaque] = (weightsByColor[opaque] ?: 0f) + sample.weight
        }

        if (weightsByColor.isEmpty()) {
            return StrokeColorAnalysis(
                dominantColorArgb = InkColorPalette.BLACK_ARGB,
                detectedColors = listOf(InkColorPalette.BLACK_ARGB),
            )
        }

        val visibleColors = weightsByColor.filterKeys { !isNearWhite(it) }
        val effectiveMap = if (visibleColors.isNotEmpty()) visibleColors else weightsByColor

        val ordered = effectiveMap.entries
            .sortedByDescending { it.value }
            .map { it.key }

        val dominant = ordered.firstOrNull()?.let { color ->
            if (isNearWhite(color)) InkColorPalette.BLACK_ARGB else color
        } ?: InkColorPalette.BLACK_ARGB

        val detected = ordered.map { if (isNearWhite(it)) InkColorPalette.BLACK_ARGB else it }.distinct()
        return StrokeColorAnalysis(
            dominantColorArgb = dominant,
            detectedColors = detected,
        )
    }

    /**
     * Extracts positioned non-highlighter strokes from [selectedStrokes] (indices are relative to
     * [selectedStrokes]).
     */
    fun toPositionedPenStrokes(selectedStrokes: List<Stroke>): List<PositionedColorStroke> {
        val indexedPen = selectedStrokes.mapIndexedNotNull { idx, stroke ->
            if (InkEraserEngine.isHighlighterStroke(stroke)) null else idx to stroke
        }
        val effective = if (indexedPen.isNotEmpty()) {
            indexedPen
        } else {
            selectedStrokes.mapIndexed { idx, stroke -> idx to stroke }
        }
        return effective.mapNotNull { (idx, stroke) ->
            val box = stroke.shape.computeBoundingBox() ?: return@mapNotNull null
            val opaque = resolveVisibleColor(stroke.brush.colorIntArgb)
            PositionedColorStroke(
                strokeIndex = idx,
                colorArgb = opaque,
                bounds = WorldBounds(box.xMin, box.yMin, box.xMax, box.yMax),
            )
        }
    }

    /**
     * Groups strokes into visual lines (top-to-bottom) and contiguous same-color runs
     * (left-to-right within each line) for per-color handwritten text recognition.
     *
     * Inside each returned [ColorStrokeCluster], [ColorStrokeCluster.strokeIndices] are kept in
     * their original chronological drawing order so ML Kit Digital Ink receives natural stroke order.
     */
    fun segmentStrokesForText(items: List<PositionedColorStroke>): List<ColorStrokeCluster> {
        if (items.isEmpty()) return emptyList()
        val distinctColors = items.map { resolveVisibleColor(it.colorArgb) }.distinct()
        if (distinctColors.size <= 1) {
            return listOf(
                ColorStrokeCluster(
                    strokeIndices = items.map { it.strokeIndex }.sorted(),
                    colorArgb = distinctColors.first(),
                    bounds = unionAll(items.map { it.bounds }),
                    lineIndex = 0,
                    gapBeforeWorld = 0f,
                ),
            )
        }

        val heights = items.map { it.bounds.height.coerceAtLeast(1f) }.sorted()
        val medianHeight = heights[heights.size / 2].coerceAtLeast(18f)

        // Step 1: Group into horizontal text lines by vertical proximity/overlap
        class LineBucket(
            var minY: Float,
            var maxY: Float,
            val strokes: MutableList<PositionedColorStroke>,
        ) {
            val centerY: Float get() = (minY + maxY) * 0.5f
        }

        val sortedByY = items.sortedBy { (it.bounds.top + it.bounds.bottom) * 0.5f }
        val lines = mutableListOf<LineBucket>()
        for (item in sortedByY) {
            val cy = (item.bounds.top + item.bounds.bottom) * 0.5f
            val bestLine = lines.minByOrNull { line ->
                val verticalOverlap = min(line.maxY, item.bounds.bottom) - max(line.minY, item.bounds.top)
                val tolerance = max(medianHeight * 0.85f, (line.maxY - line.minY) * 0.6f)
                val centerDist = kotlin.math.abs(cy - line.centerY)
                if (verticalOverlap >= 0f || centerDist <= tolerance) centerDist else Float.POSITIVE_INFINITY
            }
            if (bestLine != null) {
                val verticalOverlap = min(bestLine.maxY, item.bounds.bottom) - max(bestLine.minY, item.bounds.top)
                val tolerance = max(medianHeight * 0.85f, (bestLine.maxY - bestLine.minY) * 0.6f)
                if (verticalOverlap >= 0f || kotlin.math.abs(cy - bestLine.centerY) <= tolerance) {
                    bestLine.strokes.add(item)
                    bestLine.minY = min(bestLine.minY, item.bounds.top)
                    bestLine.maxY = max(bestLine.maxY, item.bounds.bottom)
                    continue
                }
            }
            lines.add(LineBucket(item.bounds.top, item.bounds.bottom, mutableListOf(item)))
        }

        lines.sortBy { it.centerY }

        // Step 2: Within each line, sort left-to-right and merge consecutive same-color strokes
        val clusters = mutableListOf<ColorStrokeCluster>()
        lines.forEachIndexed { lineIdx, line ->
            val sortedX = line.strokes.sortedWith(
                compareBy<PositionedColorStroke> { (it.bounds.left + it.bounds.right) * 0.5f }
                    .thenBy { it.bounds.left }
                    .thenBy { it.strokeIndex },
            )
            var currentColor = resolveVisibleColor(sortedX.first().colorArgb)
            var currentIndices = mutableListOf(sortedX.first().strokeIndex)
            var currentBounds = sortedX.first().bounds
            var prevRightOnLine: Float? = null

            fun flushRun() {
                val gap = if (prevRightOnLine != null) {
                    (currentBounds.left - prevRightOnLine!!).coerceAtLeast(0f)
                } else {
                    0f
                }
                clusters.add(
                    ColorStrokeCluster(
                        strokeIndices = currentIndices.sorted(),
                        colorArgb = currentColor,
                        bounds = currentBounds,
                        lineIndex = lineIdx,
                        gapBeforeWorld = gap,
                    ),
                )
                prevRightOnLine = currentBounds.right
            }

            for (i in 1 until sortedX.size) {
                val item = sortedX[i]
                val itemColor = resolveVisibleColor(item.colorArgb)
                if (itemColor == currentColor) {
                    currentIndices.add(item.strokeIndex)
                    currentBounds = unionTwo(currentBounds, item.bounds)
                } else {
                    flushRun()
                    currentColor = itemColor
                    currentIndices = mutableListOf(item.strokeIndex)
                    currentBounds = item.bounds
                }
            }
            flushRun()
        }

        return clusters
    }

    /**
     * Segments strokes into left-to-right same-color horizontal runs for multi-color Math OCR,
     * checking whether consecutive color runs are cleanly separable horizontally (so vertically
     * stacked structures like multi-color fractions `\frac{blue}{black}` are not broken apart).
     */
    fun segmentStrokesForMath(items: List<PositionedColorStroke>): MathColorSegmentation {
        if (items.isEmpty()) {
            return MathColorSegmentation(emptyList(), isHorizontallySeparable = false)
        }
        val distinctColors = items.map { resolveVisibleColor(it.colorArgb) }.distinct()
        if (distinctColors.size <= 1) {
            return MathColorSegmentation(
                clusters = listOf(
                    ColorStrokeCluster(
                        strokeIndices = items.map { it.strokeIndex }.sorted(),
                        colorArgb = distinctColors.first(),
                        bounds = unionAll(items.map { it.bounds }),
                        lineIndex = 0,
                        gapBeforeWorld = 0f,
                    ),
                ),
                isHorizontallySeparable = false,
            )
        }

        val sortedX = items.sortedWith(
            compareBy<PositionedColorStroke> { (it.bounds.left + it.bounds.right) * 0.5f }
                .thenBy { it.bounds.left }
                .thenBy { it.strokeIndex },
        )

        val runs = mutableListOf<ColorStrokeCluster>()
        var currentColor = resolveVisibleColor(sortedX.first().colorArgb)
        var currentIndices = mutableListOf(sortedX.first().strokeIndex)
        var currentBounds = sortedX.first().bounds
        var prevRight: Float? = null

        fun flush() {
            val gap = if (prevRight != null) (currentBounds.left - prevRight!!).coerceAtLeast(0f) else 0f
            runs.add(
                ColorStrokeCluster(
                    strokeIndices = currentIndices.sorted(),
                    colorArgb = currentColor,
                    bounds = currentBounds,
                    lineIndex = 0,
                    gapBeforeWorld = gap,
                ),
            )
            prevRight = currentBounds.right
        }

        for (i in 1 until sortedX.size) {
            val item = sortedX[i]
            val itemColor = resolveVisibleColor(item.colorArgb)
            if (itemColor == currentColor) {
                currentIndices.add(item.strokeIndex)
                currentBounds = unionTwo(currentBounds, item.bounds)
            } else {
                flush()
                currentColor = itemColor
                currentIndices = mutableListOf(item.strokeIndex)
                currentBounds = item.bounds
            }
        }
        flush()

        // Verify consecutive color runs don't overlap heavily in X (e.g., stacked numerator/denominator)
        var separable = runs.size > 1
        for (i in 1 until runs.size) {
            val prev = runs[i - 1].bounds
            val curr = runs[i].bounds
            val overlapX = min(prev.right, curr.right) - max(prev.left, curr.left)
            val minWidth = min(prev.width, curr.width).coerceAtLeast(1f)
            if (overlapX > minWidth * 0.35f) {
                separable = false
                break
            }
        }

        return MathColorSegmentation(
            clusters = runs,
            isHorizontallySeparable = separable,
        )
    }

    /**
     * Joins per-cluster recognized text fragments with smart inter-cluster spacing (`" "`, `""`,
     * or `"\n"`) and produces exact `[start, end)` [ColoredTextSpan] ranges for every segment.
     */
    fun assembleColoredText(
        fragments: List<Pair<ColorStrokeCluster, String>>,
        referenceLineHeight: Float,
    ): ColoredTextAssembly {
        val valid = fragments.filter { it.second.isNotBlank() }
        if (valid.isEmpty()) return ColoredTextAssembly("", emptyList())

        val sb = StringBuilder()
        val spans = mutableListOf<ColoredTextSpan>()
        val safeLineHeight = referenceLineHeight.coerceAtLeast(20f)

        valid.forEachIndexed { idx, (cluster, rawText) ->
            val piece = rawText.trim()
            if (idx > 0) {
                val prevCluster = valid[idx - 1].first
                val prevText = valid[idx - 1].second.trim()
                val separator = when {
                    cluster.lineIndex != prevCluster.lineIndex -> "\n"
                    shouldInsertSpaceBetween(
                        prevText = prevText,
                        nextText = piece,
                        gapWorld = cluster.gapBeforeWorld,
                        lineHeight = safeLineHeight,
                    ) -> " "
                    else -> ""
                }
                sb.append(separator)
            }
            val start = sb.length
            sb.append(piece)
            val end = sb.length
            spans.add(ColoredTextSpan(start = start, end = end, colorArgb = cluster.colorArgb))
        }

        return ColoredTextAssembly(text = sb.toString(), spans = spans)
    }

    /**
     * Remaps existing word/segment [oldSpans] onto [newText] when the user manually tweaks text
     * in the preview editor, preserving per-word colors wherever possible.
     */
    fun remapSpansOnEdit(
        oldText: String,
        oldSpans: List<ColoredTextSpan>,
        newText: String,
        fallbackColorArgb: Int,
    ): List<ColoredTextSpan> {
        if (oldSpans.isEmpty() || newText.isEmpty()) return emptyList()
        if (oldText == newText) return oldSpans

        // Token-level preservation: if whitespace-delimited token counts match, map token i -> color i
        val oldTokens = extractTokenRanges(oldText)
        val newTokens = extractTokenRanges(newText)
        if (oldTokens.isNotEmpty() && oldTokens.size == newTokens.size) {
            return newTokens.mapIndexed { idx, range ->
                val oldRange = oldTokens[idx]
                val mid = (oldRange.first + oldRange.last) / 2
                val color = oldSpans.firstOrNull { mid in it.start until it.end }?.colorArgb
                    ?: fallbackColorArgb
                ColoredTextSpan(start = range.first, end = range.last + 1, colorArgb = color)
            }
        }

        // Fallback: clamp valid spans proportionally to newText length
        return oldSpans.mapNotNull { span ->
            val s = span.start.coerceIn(0, newText.length)
            val e = span.end.coerceIn(0, newText.length)
            if (e > s) span.copy(start = s, end = e) else null
        }
    }

    private fun extractTokenRanges(text: String): List<IntRange> {
        val result = mutableListOf<IntRange>()
        var i = 0
        while (i < text.length) {
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length) break
            val start = i
            while (i < text.length && !text[i].isWhitespace()) i++
            result.add(start until i)
        }
        return result
    }

    private fun shouldInsertSpaceBetween(
        prevText: String,
        nextText: String,
        gapWorld: Float,
        lineHeight: Float,
    ): Boolean {
        val prevLast = prevText.lastOrNull() ?: return false
        val nextFirst = nextText.firstOrNull() ?: return false
        val bothLatinOrDigit = isAsciiWordChar(prevLast) && isAsciiWordChar(nextFirst)
        return if (bothLatinOrDigit) {
            gapWorld >= lineHeight * 0.16f
        } else {
            gapWorld >= lineHeight * 0.72f
        }
    }

    private fun isAsciiWordChar(ch: Char): Boolean =
        ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9'

    private fun resolveVisibleColor(colorArgb: Int): Int {
        val opaque = InkColorPalette.toOpaqueArgb(colorArgb)
        return if (isNearWhite(opaque)) InkColorPalette.BLACK_ARGB else opaque
    }

    private fun unionTwo(a: WorldBounds, b: WorldBounds): WorldBounds =
        WorldBounds(
            left = min(a.left, b.left),
            top = min(a.top, b.top),
            right = max(a.right, b.right),
            bottom = max(a.bottom, b.bottom),
        )

    private fun unionAll(list: List<WorldBounds>): WorldBounds {
        var acc = list.first()
        for (i in 1 until list.size) {
            acc = unionTwo(acc, list[i])
        }
        return acc
    }

    private fun isNearWhite(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        val luminance = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
        return luminance > 0.94f
    }
}
