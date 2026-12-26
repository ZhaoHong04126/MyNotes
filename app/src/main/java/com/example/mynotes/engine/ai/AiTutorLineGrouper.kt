package com.example.mynotes.engine.ai

import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkEraserEngine
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ocr.HandwrittenTextRecognizer
import com.example.mynotes.engine.ocr.MixedContentSegmenter
import com.example.mynotes.engine.ocr.MixedRecognizedPiece
import com.example.mynotes.engine.ocr.MixedSegmentKind
import com.example.mynotes.engine.ocr.OnnxMathRecognizer
import com.example.mynotes.engine.ocr.SegmentStrokeGeometry
import com.example.mynotes.engine.ocr.StrokeBitmapRenderer
import com.example.mynotes.engine.ocr.TextRecognitionLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Single visual line of lasso-selected handwritten strokes prepared for Set-of-Mark AI tutoring.
 *
 * [lineId] is 1-based (`L1`, `L2`, ...), matching the red margin labels rendered on the image
 * sent to the backend. [pageStrokeIndices] stores the original indices inside `pageStrokes` so
 * `Show on page` can highlight the exact line directly on the canvas.
 */
data class TutorInkLine(
    val lineId: Int,
    val pageStrokeIndices: List<Int>,
    val strokes: List<Stroke>,
    val worldBounds: WorldBounds,
    val localTranscript: String = "",
)

/**
 * Pure-Kotlin line grouping result used internally and by JVM unit tests without Jetpack Ink JNI.
 */
data class GroupedLineGeometry(
    val lineId: Int,
    val pageStrokeIndices: List<Int>,
    val worldBounds: WorldBounds,
)

/**
 * Groups lasso-selected page strokes into ordered top-to-bottom math proof lines (`L1`, `L2`, ...)
 * while preventing fractions, tall `∑` / `∫` operators, limits, and matrices from splitting a
 * single mathematical line into multiple fragments.
 *
 * Reuses [MixedContentSegmenter.groupIntoVisualLines] for the initial clustering pass and applies
 * a conservative math-structure merge pass on top without altering `MixedContentSegmenter` behavior.
 */
object AiTutorLineGrouper {

    /**
     * Groups the strokes at [selectedStrokeIndices] within [pageStrokes] into ordered [TutorInkLine]s.
     * Highlighters are attached to the best matching pen line so color emphasis is preserved in the
     * rendered image without distorting line geometry.
     */
    fun groupLines(
        pageStrokes: List<Stroke>,
        selectedStrokeIndices: Set<Int>,
    ): List<TutorInkLine> {
        if (pageStrokes.isEmpty() || selectedStrokeIndices.isEmpty()) return emptyList()

        val validIndexed = selectedStrokeIndices
            .filter { it in pageStrokes.indices }
            .sorted()
            .map { it to pageStrokes[it] }
        if (validIndexed.isEmpty()) return emptyList()

        val [penIndexed, highlighterIndexed] = validIndexed.partition { (_, stroke) ->
            !InkEraserEngine.isHighlighterStroke(stroke)
        }
        val effectiveIndexed = penIndexed.ifEmpty { validIndexed }
        val attachedHighlighters = if (penIndexed.isNotEmpty()) highlighterIndexed else emptyList()

        val scratch = StrokeInput()
        val geometries = effectiveIndexed.mapNotNull { [pageIdx, stroke] ->
            val box = stroke.shape.computeBoundingBox() ?: return@mapNotNull null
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
            SegmentStrokeGeometry(
                strokeIndex = pageIdx,
                bounds = WorldBounds(box.xMin, box.yMin, box.xMax, box.yMax),
                colorArgb = InkColorPalette.toOpaqueArgb(stroke.brush.colorIntArgb),
                pointCount = count,
                arcLength = arcLength,
            )
        }

        val grouped = groupLineGeometries(geometries)
        if (grouped.isEmpty()) return emptyList()

        val indicesByLine = grouped.map { it.pageStrokeIndices.toMutableList() }
        val boundsByLine = grouped.map { it.worldBounds }.toMutableList()

        // Attach selected highlighters to whichever line they overlap most vertically
        for ([hlIndex, hlStroke] in attachedHighlighters) {
            val box = hlStroke.shape.computeBoundingBox() ?: continue
            val hlBounds = WorldBounds(box.xMin, box.yMin, box.xMax, box.yMax)
            val hlCenterY = (hlBounds.top + hlBounds.bottom) * 0.5f

            val bestLineIdx = boundsByLine.indices.maxByOrNull { idx ->
                val b = boundsByLine[idx]
                val vOverlap = min(b.bottom, hlBounds.bottom) - max(b.top, hlBounds.top)
                if (vOverlap > 0f) {
                    val hOverlap = (min(b.right, hlBounds.right) - max(b.left, hlBounds.left)).coerceAtLeast(0f)
                    vOverlap * 10f + hOverlap
                } else {
                    -abs((b.top + b.bottom) * 0.5f - hlCenterY)
                }
            } ?: 0

            indicesByLine[bestLineIdx].add(hlIndex)
            boundsByLine[bestLineIdx] = unionTwo(boundsByLine[bestLineIdx], hlBounds)
        }

        return grouped.indices.map { idx ->
            val sortedPageIndices = indicesByLine[idx].distinct().sorted()
            val lineStrokes = sortedPageIndices.mapNotNull { pageStrokes.getOrNull(it) }
            TutorInkLine(
                lineId = idx + 1,
                pageStrokeIndices = sortedPageIndices,
                strokes = lineStrokes,
                worldBounds = boundsByLine[idx],
            )
        }
    }

    /**
     * Pure-Kotlin line grouper accepting pre-extracted [SegmentStrokeGeometry] entries where
     * [SegmentStrokeGeometry.strokeIndex] is the original page stroke index.
     */
    internal fun groupLineGeometries(items: List<SegmentStrokeGeometry>): List<GroupedLineGeometry> {
        if (items.isEmpty()) return emptyList()

        val initialBuckets = MixedContentSegmenter.groupIntoVisualLines(items)
        val mergedBuckets = mergeMathLineBuckets(initialBuckets, items)

        return mergedBuckets
            .map { bucket ->
                val sortedIndices = bucket.map { it.strokeIndex }.distinct().sorted()
                val bounds = unionAll(bucket.map { it.bounds })
                bounds to sortedIndices
            }
            .sortedWith(
                compareBy<Pair<WorldBounds, List<Int>>> { (it.first.top + it.first.bottom) * 0.5f }
                    .thenBy { it.first.top },
            )
            .mapIndexed { idx, [bounds, sortedIndices] ->
                GroupedLineGeometry(
                    lineId = idx + 1,
                    pageStrokeIndices = sortedIndices,
                    worldBounds = bounds,
                )
            }
    }

    /**
     * Runs local offline OCR (`mathRecognizer` / `textRecognizer`) in parallel across [lines]
     * to populate each line's [TutorInkLine.localTranscript].
     *
     * Any single line's failure gracefully produces `""` without aborting the batch.
     * Mock math fallback results are discarded so real LLM backends are never fed synthetic formulas.
     */
    suspend fun transcribeLines(
        lines: List<TutorInkLine>,
        mathRecognizer: OnnxMathRecognizer? = null,
        textRecognizer: HandwrittenTextRecognizer? = null,
        language: TextRecognitionLanguage = TextRecognitionLanguage.AUTO,
    ): List<TutorInkLine> {
        if (lines.isEmpty()) return emptyList()
        if (mathRecognizer == null && textRecognizer == null) return lines

        return coroutineScope {
            lines.map { line ->
                async {
                    val transcript = try {
                        transcribeSingleLine(
                            strokes = line.strokes,
                            mathRecognizer = mathRecognizer,
                            textRecognizer = textRecognizer,
                            language = language,
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        ""
                    }
                    line.copy(localTranscript = transcript)
                }
            }.awaitAll()
        }
    }

    private suspend fun transcribeSingleLine(
        strokes: List<Stroke>,
        mathRecognizer: OnnxMathRecognizer?,
        textRecognizer: HandwrittenTextRecognizer?,
        language: TextRecognitionLanguage,
    ): String {
        if (strokes.isEmpty()) return ""
        val clusters = withContext(Dispatchers.Default) {
            MixedContentSegmenter.segmentAndClassify(strokes)
        }
        if (clusters.isEmpty()) {
            return transcribeWholeLineFallback(strokes, mathRecognizer, textRecognizer, language)
        }

        val hasText = clusters.any { it.kind == MixedSegmentKind.TEXT }
        val hasMath = clusters.any { it.kind == MixedSegmentKind.MATH }

        return when {
            hasMath && !hasText && mathRecognizer != null -> {
                recognizeMathStrokes(strokes, mathRecognizer)
            }

            hasText && !hasMath && textRecognizer != null -> {
                textRecognizer.recognize(strokes = strokes, language = language).text.trim()
            }

            hasMath && hasText && mathRecognizer != null && textRecognizer != null -> {
                val pieces = coroutineScope {
                    clusters.map { cluster ->
                        async {
                            val clusterStrokes = cluster.strokeIndices.mapNotNull { strokes.getOrNull(it) }
                            val value = when (cluster.kind) {
                                MixedSegmentKind.MATH -> recognizeMathStrokes(clusterStrokes, mathRecognizer)
                                MixedSegmentKind.TEXT -> textRecognizer.recognize(
                                    strokes = clusterStrokes,
                                    language = language,
                                ).text.trim()
                            }
                            MixedRecognizedPiece(
                                kind = cluster.kind,
                                value = value,
                                colorArgb = cluster.colorArgb,
                                lineIndex = cluster.lineIndex,
                                gapBeforeWorld = cluster.gapBeforeWorld,
                            )
                        }
                    }.awaitAll()
                }
                MixedContentSegmenter.assembleMixedContent(pieces).content.trim()
            }

            else -> transcribeWholeLineFallback(strokes, mathRecognizer, textRecognizer, language)
        }
    }

    private suspend fun transcribeWholeLineFallback(
        strokes: List<Stroke>,
        mathRecognizer: OnnxMathRecognizer?,
        textRecognizer: HandwrittenTextRecognizer?,
        language: TextRecognitionLanguage,
    ): String {
        if (mathRecognizer != null) {
            val math = recognizeMathStrokes(strokes, mathRecognizer)
            if (math.isNotBlank()) return math
        }
        if (textRecognizer != null) {
            return textRecognizer.recognize(strokes = strokes, language = language).text.trim()
        }
        return ""
    }

    private suspend fun recognizeMathStrokes(
        strokes: List<Stroke>,
        mathRecognizer: OnnxMathRecognizer,
    ): String = withContext(Dispatchers.Default) {
        val bitmap = StrokeBitmapRenderer.renderToOcrBitmap(strokes) ?: return@withContext ""
        try {
            val result = mathRecognizer.recognize(bitmap)
            if (result.usedMockFallback) "" else result.latex.trim()
        } finally {
            bitmap.recycle()
        }
    }

    // --- Pure-Kotlin Math-Aware Line Merging ---

    private data class LineBucket(
        val strokes: MutableList<SegmentStrokeGeometry>,
        var bounds: WorldBounds,
    ) {
        val centerY: Float get() = (bounds.top + bounds.bottom) * 0.5f
    }

    private fun mergeMathLineBuckets(
        initialBuckets: List<List<SegmentStrokeGeometry>>,
        allItems: List<SegmentStrokeGeometry>,
    ): List<List<SegmentStrokeGeometry>> {
        if (initialBuckets.size <= 1) return initialBuckets

        val significantHeights = allItems
            .map { it.height }
            .filter { it >= 6f }
            .sorted()
            .ifEmpty { allItems.map { it.height }.sorted() }
        val medianHeight = significantHeights[significantHeights.size / 2].coerceAtLeast(18f)

        val buckets = initialBuckets
            .filter { it.isNotEmpty() }
            .map { LineBucket(it.toMutableList(), unionAll(it.map { s -> s.bounds })) }
            .sortedBy { it.centerY }
            .toMutableList()

        var iteration = 0
        var changed = true
        while (changed && iteration < 20 && buckets.size > 1) {
            changed = false
            iteration++
            var i = 0
            while (i < buckets.size - 1) {
                val top = buckets[i]
                val bot = buckets[i + 1]
                if (shouldMergeAdjacentMathLines(top, bot, medianHeight)) {
                    top.strokes.addAll(bot.strokes)
                    top.bounds = unionTwo(top.bounds, bot.bounds)
                    buckets.removeAt(i + 1)
                    changed = true
                } else {
                    i++
                }
            }
        }

        return buckets.map { it.strokes }
    }

    private fun shouldMergeAdjacentMathLines(
        top: LineBucket,
        bot: LineBucket,
        medianHeight: Float,
    ): Boolean {
        if (hasTallSpanningSymbol(top, bot, medianHeight)) return true
        if (hasSharedFractionBar(top, bot, medianHeight)) return true
        if (isOrphanedOperatorLimit(top, bot, medianHeight)) return true
        if (isOrphanedOperatorLimit(bot, top, medianHeight)) return true
        return false
    }

    /**
     * Merges when a tall integral (`∫`), summation (`∑`), product (`∏`), or matrix bracket
     * spans vertically across both buckets within the same horizontal equation region.
     */
    private fun hasTallSpanningSymbol(
        top: LineBucket,
        bot: LineBucket,
        medianHeight: Float,
    ): Boolean {
        val tallThreshold = medianHeight * 1.85f
        val overlapMargin = medianHeight * 0.15f
        val maxHorizGap = medianHeight * 3.0f

        fun checkOwner(owner: LineBucket, other: LineBucket): Boolean {
            val otherCoreTop = other.strokes.minOf { it.bounds.top }
            val otherCoreBot = other.strokes.maxOf { it.bounds.bottom }
            val otherXMin = other.bounds.left
            val otherXMax = other.bounds.right
            return owner.strokes.any { stroke ->
                val isTall = stroke.height >= tallThreshold
                if (!isTall) return@any false
                val verticalOverlap = min(stroke.bounds.bottom, otherCoreBot) -
                    max(stroke.bounds.top, otherCoreTop)
                val xGap = horizontalGap(stroke.bounds, WorldBounds(otherXMin, otherCoreTop, otherXMax, otherCoreBot))
                verticalOverlap >= overlapMargin && xGap <= maxHorizGap
            }
        }

        return checkOwner(top, bot) || checkOwner(bot, top)
    }

    /**
     * Merges when a thin horizontal fraction bar sits between vertically stacked numerator and
     * denominator strokes with overlapping X ranges and a small gap.
     */
    private fun hasSharedFractionBar(
        top: LineBucket,
        bot: LineBucket,
        medianHeight: Float,
    ): Boolean {
        val verticalGap = bot.bounds.top - top.bounds.bottom
        if (verticalGap > medianHeight * 0.95f) return false

        val allCandidates = top.strokes + bot.strokes
        val bars = allCandidates.filter { s ->
            s.width >= max(medianHeight * 0.6f, 16f) &&
                s.width >= s.height * 2.8f
        }
        if (bars.isEmpty()) return false

        for (bar in bars) {
            val barBelongsToTop = top.strokes.any { it.strokeIndex == bar.strokeIndex }
            val otherBucket = if (barBelongsToTop) bot else top
            val sameBucket = if (barBelongsToTop) top else bot

            // Require at least one stroke on the opposite side of the bar in the same bucket
            // and at least one stroke in the other bucket horizontally overlapping the bar.
            val hasOppositeInSame = sameBucket.strokes.any { other ->
                other.strokeIndex != bar.strokeIndex &&
                    hasHorizontalOverlap(bar.bounds, other.bounds) &&
                    if (barBelongsToTop) {
                        other.centerY < bar.bounds.top
                    } else {
                        other.centerY > bar.bounds.bottom
                    }
            }

            val overlappingInOther = otherBucket.strokes.filter { other ->
                hasHorizontalOverlap(bar.bounds, other.bounds) &&
                    if (barBelongsToTop) {
                        other.centerY > bar.bounds.bottom
                    } else {
                        other.centerY < bar.bounds.top
                    }
            }
            if (overlappingInOther.isEmpty()) continue

            val otherNearestDist = if (barBelongsToTop) {
                overlappingInOther.minOf { (it.bounds.top - bar.bounds.bottom).coerceAtLeast(0f) }
            } else {
                overlappingInOther.minOf { (bar.bounds.top - it.bounds.bottom).coerceAtLeast(0f) }
            }
            if (otherNearestDist > medianHeight * 0.9f) continue

            // Avoid merging two separate proof lines separated by a long underline unless the bar
            // is strictly sandwiched between numerator/denominator strokes of a single fraction.
            val barIsSandwichedBetweenBuckets =
                (sameBucket.strokes.size == 1 && bar.strokeIndex == sameBucket.strokes.first().strokeIndex) ||
                    (hasOppositeInSame && overlappingInOther.size <= 6)
            if (barIsSandwichedBetweenBuckets) return true
        }
        return false
    }

    /**
     * Merges a small summation/integral limit bucket (e.g., `n=1`, `0`, `∞`) into the adjacent
     * line containing a tall `∑`, `∏`, or `∫` operator.
     */
    private fun isOrphanedOperatorLimit(
        smallCandidate: LineBucket,
        operatorOwner: LineBucket,
        medianHeight: Float,
    ): Boolean {
        if (smallCandidate.strokes.size > 4) return false
        if (smallCandidate.bounds.height > medianHeight * 0.95f) return false
        if (smallCandidate.bounds.width > medianHeight * 2.8f) return false

        val vGap = max(
            smallCandidate.bounds.top - operatorOwner.bounds.bottom,
            operatorOwner.bounds.top - smallCandidate.bounds.bottom,
        ).coerceAtLeast(0f)
        if (vGap > medianHeight * 0.65f) return false

        val tallOperators = operatorOwner.strokes.filter { it.height >= medianHeight * 1.55f }
        if (tallOperators.isEmpty()) return false

        return tallOperators.any { op ->
            horizontalGap(smallCandidate.bounds, op.bounds) <= medianHeight * 0.75f
        }
    }

    private fun hasHorizontalOverlap(a: WorldBounds, b: WorldBounds): Boolean {
        val overlap = min(a.right, b.right) - max(a.left, b.left)
        return overlap > 0f
    }

    private fun horizontalGap(a: WorldBounds, b: WorldBounds): Float =
        max(0f, max(a.left - b.right, b.left - a.right))

    private fun unionTwo(a: WorldBounds, b: WorldBounds): WorldBounds = WorldBounds(
        left = min(a.left, b.left),
        top = min(a.top, b.top),
        right = max(a.right, b.right),
        bottom = max(a.bottom, b.bottom),
    )

    private fun unionAll(bounds: List<WorldBounds>): WorldBounds {
        var acc = bounds.first()
        for (i in 1 until bounds.size) {
            acc = unionTwo(acc, bounds[i])
        }
        return acc
    }
}
