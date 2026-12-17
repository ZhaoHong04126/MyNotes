package com.example.mynotes.engine.ocr

import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkEraserEngine
import com.example.mynotes.engine.ink.StrokeColorAnalyzer
import com.example.mynotes.engine.ink.WeightedColorSample
import com.example.mynotes.engine.ink.WorldBounds
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Classification of a horizontal stroke cluster in Hybrid Mixed-Content (`T+Σ`) mode.
 */
enum class MixedSegmentKind {
    TEXT,
    MATH,
}

/**
 * Pure-Kotlin geometric summary of a single ink stroke used by [MixedContentSegmenter]
 * so clustering and heuristic classification are deterministic and fully unit-testable on JVM.
 */
data class SegmentStrokeGeometry(
    val strokeIndex: Int,
    val bounds: WorldBounds,
    val colorArgb: Int = InkColorPalette.BLACK_ARGB,
    val pointCount: Int = 4,
    val arcLength: Float = 0f,
) {
    val width: Float get() = bounds.width.coerceAtLeast(1f)
    val height: Float get() = bounds.height.coerceAtLeast(1f)
    val centerX: Float get() = (bounds.left + bounds.right) * 0.5f
    val centerY: Float get() = (bounds.top + bounds.bottom) * 0.5f
    val weight: Float get() = (arcLength + pointCount * 2f + hypot(width, height)).coerceAtLeast(1f)
}

/**
 * A classified, left-to-right ordered cluster of strokes ready to be dispatched to either
 * [HandwrittenTextRecognizer] (`TEXT`) or [OnnxMathRecognizer] (`MATH`).
 */
data class MixedStrokeCluster(
    val strokeIndices: List<Int>,
    val kind: MixedSegmentKind,
    val bounds: WorldBounds,
    val colorArgb: Int,
    val lineIndex: Int,
    val gapBeforeWorld: Float,
    val mathScore: Float = 0f,
)

/**
 * Single recognized piece produced from one [MixedStrokeCluster] before final inline assembly.
 */
data class MixedRecognizedPiece(
    val kind: MixedSegmentKind,
    val value: String,
    val colorArgb: Int,
    val lineIndex: Int,
    val gapBeforeWorld: Float = 0f,
)

/**
 * Combined inline markup string (using `$ ... $` delimiters for math segments) plus per-segment
 * [ColoredTextSpan] ranges preserving original handwritten ink colors.
 */
data class MixedContentAssembly(
    val content: String,
    val colorSpans: List<ColoredTextSpan>,
)

/**
 * Segments lasso-selected handwritten strokes horizontally left-to-right into contiguous clusters
 * and classifies each cluster as [MixedSegmentKind.TEXT] (CJK / prose words) or
 * [MixedSegmentKind.MATH] (integrals `∫`, summations `∑`, radicals `√`, fraction bars,
 * superscripts/subscripts, equations, and adjacent math variables like `f(x) dx`).
 *
 * Consecutive clusters of the same kind on the same line are merged before OCR so holistic math
 * expressions such as `∫ f(x) dx` are recognized in one pass by [OnnxMathRecognizer] and CJK
 * words such as `積分` are recognized in one pass by [HandwrittenTextRecognizer].
 */
object MixedContentSegmenter {

    /**
     * Horizontal gap multiplier relative to `medianCharWidth` above which adjacent strokes split
     * into distinct clusters.
     */
    const val DEFAULT_GAP_RATIO: Float = 0.6f

    /**
     * Extracts non-highlighter [SegmentStrokeGeometry] entries from Jetpack Ink [selectedStrokes].
     * Each entry's [SegmentStrokeGeometry.strokeIndex] indexes directly into [selectedStrokes].
     */
    fun extractStrokeGeometries(selectedStrokes: List<Stroke>): List<SegmentStrokeGeometry> {
        if (selectedStrokes.isEmpty()) return emptyList()
        val indexedPen = selectedStrokes.mapIndexedNotNull { index, stroke ->
            if (InkEraserEngine.isHighlighterStroke(stroke)) null else index to stroke
        }
        val effective = indexedPen.ifEmpty {
            selectedStrokes.mapIndexed { index, stroke -> index to stroke }
        }

        val scratch = StrokeInput()
        return effective.mapNotNull { (idx, stroke) ->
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
                strokeIndex = idx,
                bounds = WorldBounds(box.xMin, box.yMin, box.xMax, box.yMax),
                colorArgb = InkColorPalette.toOpaqueArgb(stroke.brush.colorIntArgb),
                pointCount = count,
                arcLength = arcLength,
            )
        }
    }

    /**
     * Segments and classifies Jetpack Ink [selectedStrokes] into ordered [MixedStrokeCluster]s.
     */
    fun segmentAndClassify(selectedStrokes: List<Stroke>): List<MixedStrokeCluster> {
        val geometries = extractStrokeGeometries(selectedStrokes)
        return segmentAndClassifyGeometry(geometries)
    }

    /**
     * Pure-Kotlin horizontal segmentation + offline heuristic classification pipeline:
     * 1. Groups strokes into visual lines (top-to-bottom).
     * 2. Sorts strokes left-to-right by `minX` (`bounds.left`) and groups overlapping strokes into
     *    glyph atoms to estimate `medianCharWidth` and `medianCharHeight`.
     * 3. Groups strokes into horizontal clusters separated by `gap > medianCharWidth * 0.6f`
     *    (and splits tightly-written boundaries right beside tall/distinct math anchors).
     * 4. Classifies each cluster as `TEXT` or `MATH` using geometric features (tall `∫` / `∑`,
     *    fraction bars, radical enclosures, vertical sup/sub stacking, equals bars, and CJK
     *    stroke density per character slot) with neighbor propagation for math tails like `dx`.
     * 5. Merges adjacent same-kind clusters on the same line so `∫ f(x) dx` is recognized as one
     *    expression while keeping chronological stroke order inside each cluster.
     */
    fun segmentAndClassifyGeometry(
        items: List<SegmentStrokeGeometry>,
        gapRatio: Float = DEFAULT_GAP_RATIO,
    ): List<MixedStrokeCluster> {
        if (items.isEmpty()) return emptyList()

        val lines = groupIntoVisualLines(items)
        val allMergedClusters = mutableListOf<MixedStrokeCluster>()

        lines.forEachIndexed { lineIdx, lineStrokes ->
            val sortedByMinX = lineStrokes.sortedWith(
                compareBy<SegmentStrokeGeometry> { it.bounds.left }
                    .thenBy { it.centerX }
                    .thenBy { it.strokeIndex },
            )

            val lineBounds = unionAll(sortedByMinX.map { it.bounds })
            val lineHeight = lineBounds.height.coerceAtLeast(24f)

            // Build preliminary overlap-connected glyph atoms (strict X-overlap only so closely
            // spaced math glyphs like f, (, x, ) do not fuse into a single pseudo-CJK atom).
            val atoms = buildOverlapAtoms(sortedByMinX, overlapTolerance = 0f)
            val significantAtoms = atoms.filter {
                it.bounds.width >= lineHeight * 0.14f || it.bounds.height >= lineHeight * 0.22f
            }.ifEmpty { atoms }

            val medianAtomWidth = median(significantAtoms.map { it.bounds.width.coerceAtLeast(1f) })
                .coerceIn(lineHeight * 0.32f, lineHeight * 1.15f)
            val medianAtomHeight = median(significantAtoms.map { it.bounds.height.coerceAtLeast(1f) })
                .coerceIn(lineHeight * 0.35f, lineHeight)

            // Primary horizontal gap threshold proportional to median character width
            // (clamped against medianAtomHeight rather than lineHeight so a tall ∫ does not
            // over-inflate the gap threshold and swallow adjacent CJK words).
            val gapThreshold = (medianAtomWidth * gapRatio)
                .coerceIn(medianAtomHeight * 0.24f, medianAtomHeight * 0.90f)
            val mathAnchorSplitGap = (medianAtomWidth * 0.22f)
                .coerceIn(medianAtomHeight * 0.10f, gapThreshold)

            // Group atoms into raw horizontal clusters left-to-right
            val rawClusters = mutableListOf<RawCluster>()
            var currentAtoms = mutableListOf(atoms.first())
            var currentBounds = atoms.first().bounds
            var prevRight: Float? = null

            fun flushRawCluster() {
                val strokes = currentAtoms.flatMap { it.strokes }
                val gap = if (prevRight != null) (currentBounds.left - prevRight!!).coerceAtLeast(0f) else 0f
                rawClusters.add(
                    RawCluster(
                        strokes = strokes,
                        atoms = currentAtoms.toList(),
                        bounds = currentBounds,
                        gapBeforeWorld = gap,
                    ),
                )
                prevRight = currentBounds.right
            }

            for (i in 1 until atoms.size) {
                val prevAtom = currentAtoms.last()
                val nextAtom = atoms[i]
                val gap = (nextAtom.bounds.left - currentBounds.right).coerceAtLeast(0f)

                val shouldSplitByAnchor = gap >= mathAnchorSplitGap && (
                    (isDenseCjkAtom(prevAtom, medianAtomHeight) && isStrongTallMathAnchor(nextAtom, medianAtomHeight, lineHeight)) ||
                        (isStrongTallMathAnchor(prevAtom, medianAtomHeight, lineHeight) && isDenseCjkAtom(nextAtom, medianAtomHeight))
                    )

                if (gap > gapThreshold || shouldSplitByAnchor) {
                    flushRawCluster()
                    currentAtoms = mutableListOf(nextAtom)
                    currentBounds = nextAtom.bounds
                } else {
                    currentAtoms.add(nextAtom)
                    currentBounds = unionTwo(currentBounds, nextAtom.bounds)
                }
            }
            flushRawCluster()

            // Classify each raw cluster using geometric math vs. CJK/text heuristics
            val classified = rawClusters.map { cluster ->
                val score = scoreMathLikelihood(
                    cluster = cluster,
                    medianCharWidth = medianAtomWidth,
                    medianCharHeight = medianAtomHeight,
                    lineHeight = lineHeight,
                )
                val kind = if (score > 0f) MixedSegmentKind.MATH else MixedSegmentKind.TEXT
                ClassifiedRawCluster(cluster = cluster, kind = kind, score = score)
            }.toMutableList()

            // Contextual propagation: sparse math continuations (e.g. "dx" right after "∫ f(x)")
            // inherit MATH when adjacent to a strong math cluster and clearly non-CJK.
            propagateMathContext(
                classified = classified,
                medianCharWidth = medianAtomWidth,
                medianCharHeight = medianAtomHeight,
                lineHeight = lineHeight,
            )

            // Merge consecutive clusters of the same kind on the same line so multi-part math
            // expressions (e.g. "∫", "f(x)", "dx") are recognized holistically in one pass.
            val mergedLineClusters = mergeSameKindClusters(
                classified = classified,
                lineIndex = lineIdx,
                maxMergeGap = lineHeight * 2.4f,
            )
            allMergedClusters.addAll(mergedLineClusters)
        }

        return allMergedClusters
    }

    /**
     * Combines ordered recognized text/math pieces into a single inline markup string using
     * `$ ... $` delimiters around math segments (e.g., `"積分 $\\int f(x)\\,dx$"`), together
     * with exact per-segment [ColoredTextSpan] ranges.
     */
    fun assembleMixedContent(pieces: List<MixedRecognizedPiece>): MixedContentAssembly {
        val valid = pieces.mapNotNull { piece ->
            val trimmed = piece.value.trim()
            if (trimmed.isEmpty()) null else piece.copy(value = trimmed)
        }
        if (valid.isEmpty()) {
            return MixedContentAssembly(content = "", colorSpans = emptyList())
        }

        val sb = StringBuilder()
        val spans = mutableListOf<ColoredTextSpan>()

        valid.forEachIndexed { idx, piece ->
            if (idx > 0) {
                val prev = valid[idx - 1]
                val separator = when {
                    piece.lineIndex != prev.lineIndex -> "\n"
                    prev.kind == MixedSegmentKind.MATH || piece.kind == MixedSegmentKind.MATH -> " "
                    shouldSpaceBetweenTextPieces(prev.value, piece.value) -> " "
                    else -> ""
                }
                sb.append(separator)
            }

            val start = sb.length
            if (piece.kind == MixedSegmentKind.MATH) {
                val cleanLatex = stripOuterDollarDelimiters(piece.value)
                sb.append('$').append(cleanLatex).append('$')
            } else {
                sb.append(piece.value)
            }
            val end = sb.length

            if (end > start) {
                spans.add(
                    ColoredTextSpan(
                        start = start,
                        end = end,
                        colorArgb = InkColorPalette.toOpaqueArgb(piece.colorArgb),
                    ),
                )
            }
        }

        return MixedContentAssembly(
            content = sb.toString(),
            colorSpans = spans,
        )
    }

    private fun stripOuterDollarDelimiters(latex: String): String {
        var trimmed = latex.trim()
        if (trimmed.startsWith("$$") && trimmed.endsWith("$$") && trimmed.length >= 4) {
            trimmed = trimmed.substring(2, trimmed.length - 2).trim()
        } else if (trimmed.startsWith("$") && trimmed.endsWith("$") && trimmed.length >= 2) {
            trimmed = trimmed.substring(1, trimmed.length - 1).trim()
        }
        return trimmed
    }

    private fun shouldSpaceBetweenTextPieces(prevText: String, nextText: String): Boolean {
        val prevLast = prevText.lastOrNull() ?: return false
        val nextFirst = nextText.firstOrNull() ?: return false
        return isAsciiAlphaNum(prevLast) && isAsciiAlphaNum(nextFirst)
    }

    private fun isAsciiAlphaNum(ch: Char): Boolean =
        ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9'

    // --- Internal Geometry & Heuristic Helpers ---

    private data class GlyphAtom(
        val strokes: List<SegmentStrokeGeometry>,
        val bounds: WorldBounds,
    ) {
        val width: Float get() = bounds.width.coerceAtLeast(1f)
        val height: Float get() = bounds.height.coerceAtLeast(1f)
        val centerY: Float get() = (bounds.top + bounds.bottom) * 0.5f
    }

    private data class RawCluster(
        val strokes: List<SegmentStrokeGeometry>,
        val atoms: List<GlyphAtom>,
        val bounds: WorldBounds,
        val gapBeforeWorld: Float,
    )

    private data class ClassifiedRawCluster(
        val cluster: RawCluster,
        var kind: MixedSegmentKind,
        var score: Float,
    )

    private fun groupIntoVisualLines(items: List<SegmentStrokeGeometry>): List<List<SegmentStrokeGeometry>> {
        val heights = items.map { it.height }.sorted()
        val medianHeight = heights[heights.size / 2].coerceAtLeast(18f)

        class LineBucket(
            var minY: Float,
            var maxY: Float,
            val strokes: MutableList<SegmentStrokeGeometry>,
        ) {
            val centerY: Float get() = (minY + maxY) * 0.5f
        }

        val sortedByY = items.sortedBy { it.centerY }
        val lines = mutableListOf<LineBucket>()
        for (item in sortedByY) {
            val bestLine = lines.minByOrNull { line ->
                val verticalOverlap = min(line.maxY, item.bounds.bottom) - max(line.minY, item.bounds.top)
                val tolerance = max(medianHeight * 0.9f, (line.maxY - line.minY) * 0.65f)
                val centerDist = abs(item.centerY - line.centerY)
                if (verticalOverlap >= 0f || centerDist <= tolerance) centerDist else Float.POSITIVE_INFINITY
            }
            if (bestLine != null) {
                val verticalOverlap = min(bestLine.maxY, item.bounds.bottom) - max(bestLine.minY, item.bounds.top)
                val tolerance = max(medianHeight * 0.9f, (bestLine.maxY - bestLine.minY) * 0.65f)
                if (verticalOverlap >= 0f || abs(item.centerY - bestLine.centerY) <= tolerance) {
                    bestLine.strokes.add(item)
                    bestLine.minY = min(bestLine.minY, item.bounds.top)
                    bestLine.maxY = max(bestLine.maxY, item.bounds.bottom)
                    continue
                }
            }
            lines.add(LineBucket(item.bounds.top, item.bounds.bottom, mutableListOf(item)))
        }

        lines.sortBy { it.centerY }
        return lines.map { it.strokes }
    }

    private fun buildOverlapAtoms(
        sortedStrokes: List<SegmentStrokeGeometry>,
        overlapTolerance: Float,
    ): List<GlyphAtom> {
        if (sortedStrokes.isEmpty()) return emptyList()
        val atoms = mutableListOf<GlyphAtom>()
        var currentStrokes = mutableListOf(sortedStrokes.first())
        var currentBounds = sortedStrokes.first().bounds

        for (i in 1 until sortedStrokes.size) {
            val s = sortedStrokes[i]
            if (s.bounds.left <= currentBounds.right + overlapTolerance) {
                currentStrokes.add(s)
                currentBounds = unionTwo(currentBounds, s.bounds)
            } else {
                atoms.add(GlyphAtom(currentStrokes.toList(), currentBounds))
                currentStrokes = mutableListOf(s)
                currentBounds = s.bounds
            }
        }
        atoms.add(GlyphAtom(currentStrokes.toList(), currentBounds))
        return atoms
    }

    private fun isStrongTallMathAnchor(
        atom: GlyphAtom,
        medianCharHeight: Float,
        lineHeight: Float,
    ): Boolean {
        // Integrals (∫) and tall math delimiters are single slender strokes taller than body text;
        // requiring 1 stroke avoids false positives on 2-stroke narrow CJK radicals like 亻 or 刂.
        if (atom.strokes.size != 1) return false
        val aspect = atom.height / atom.width
        val isSignificantlyTallerThanText = atom.height >= medianCharHeight * 1.12f &&
            atom.height >= lineHeight * 0.72f
        val isStandaloneSlenderIntegral = aspect >= 2.2f && atom.height >= lineHeight * 0.85f
        return aspect >= 1.75f && (isSignificantlyTallerThanText || isStandaloneSlenderIntegral)
    }

    private fun isDenseCjkAtom(
        atom: GlyphAtom,
        medianCharHeight: Float,
    ): Boolean {
        val aspect = atom.height / atom.width
        return atom.strokes.size >= 4 &&
            aspect in 0.55f..1.65f &&
            atom.height >= medianCharHeight * 0.6f
    }

    /**
     * Computes a signed heuristic score: `> 0f` classifies the cluster as [MixedSegmentKind.MATH],
     * `<= 0f` classifies it as [MixedSegmentKind.TEXT].
     */
    private fun scoreMathLikelihood(
        cluster: RawCluster,
        medianCharWidth: Float,
        medianCharHeight: Float,
        lineHeight: Float,
    ): Float {
        val strokes = cluster.strokes
        val atoms = cluster.atoms
        if (strokes.isEmpty()) return 0f

        val slotWidth = max(medianCharWidth, medianCharHeight * 0.65f).coerceAtLeast(16f)
        val estimatedSlots = max(1f, cluster.bounds.width / slotWidth)
        val strokesPerSlot = strokes.size / estimatedSlots
        val avgStrokesPerAtom = strokes.size.toFloat() / atoms.size.coerceAtLeast(1)

        var score = 0f

        // 1. Tall slender integral / operator glyph (e.g., ∫, tall ∑, tall delimiters)
        val hasTallMathSymbol = atoms.any { isStrongTallMathAnchor(it, medianCharHeight, lineHeight) }
        if (hasTallMathSymbol) {
            score += 3.2f
        }

        // 2. Horizontal fraction bar with strokes stacked above AND below it (with CJK guards
        //    so characters like 積/責/言/高/三 never false-trigger fraction detection)
        val hasFractionBar = detectFractionBar(atoms, medianCharHeight)
        if (hasFractionBar) {
            score += 4.5f
        }

        // 3. Radical / square root enclosure (√ spanning horizontally above inner strokes)
        val hasRadical = detectRadicalEnclosure(atoms, medianCharHeight)
        if (hasRadical) {
            score += 3.5f
        }

        // 4. Equals sign (=) — two stacked short horizontal bars
        val hasEqualsSign = detectEqualsSign(atoms)
        if (hasEqualsSign) {
            score += 2.4f
        }

        // 5. Vertical superscript / subscript / integral-limit stacking (only when not dense CJK)
        val hasVerticalScripts = avgStrokesPerAtom < 3.6f &&
            detectVerticalScripts(atoms, cluster.bounds, medianCharHeight)
        if (hasVerticalScripts) {
            score += 2.2f
        }

        // 6. CJK stroke density vs. sparse mathematical variables/operators
        val cjkAtomCount = atoms.count { atom ->
            val aspect = atom.height / atom.width
            val emSlots = max(1f, atom.width / medianCharHeight.coerceAtLeast(16f))
            atom.strokes.size >= 4 &&
                atom.width <= medianCharHeight * 1.25f &&
                (atom.strokes.size / emSlots) >= 3.8f &&
                aspect in 0.45f..2.6f
        }
        val hasStrongMathStructure = hasFractionBar || hasRadical || hasTallMathSymbol
        when {
            !hasStrongMathStructure && cjkAtomCount > 0 && cjkAtomCount.toFloat() / atoms.size >= 0.45f -> {
                score -= 4.2f
            }
            !hasStrongMathStructure && (strokesPerSlot >= 4.2f || avgStrokesPerAtom >= 4.0f) -> {
                score -= 3.6f
            }
            !hasStrongMathStructure && (strokesPerSlot >= 3.0f || avgStrokesPerAtom >= 3.0f) -> {
                score -= 2.0f
            }
            strokesPerSlot <= 2.4f && avgStrokesPerAtom <= 2.2f -> {
                // Sparse single/short Latin/math glyphs like f(x), dx, x+y
                val hasSlenderGlyph = atoms.any { atom ->
                    atom.strokes.size <= 2 &&
                        (atom.height / atom.width) >= 1.55f &&
                        atom.height >= medianCharHeight * 0.72f
                }
                if (hasSlenderGlyph) {
                    score += 1.4f
                } else if (atoms.size <= 2 && strokes.size <= 4) {
                    score += 0.4f
                }
            }
        }

        return score
    }

    private fun detectFractionBar(
        atoms: List<GlyphAtom>,
        medianCharHeight: Float,
    ): Boolean {
        for (atom in atoms) {
            val strokes = atom.strokes
            if (strokes.size < 3) continue
            for (bar in strokes) {
                if (bar.width < bar.height * 2.8f) continue
                if (bar.width < medianCharHeight * 0.62f) continue
                // A genuine fraction bar spans almost the full width of its fraction atom,
                // unlike a horizontal stroke inside one radical/half of a CJK character (e.g. 責 in 積).
                if (bar.width < atom.width * 0.70f) continue

                val crossTol = max(bar.height * 0.5f, medianCharHeight * 0.06f)
                var hasCrossingStroke = false
                val aboveStrokes = mutableListOf<SegmentStrokeGeometry>()
                val belowStrokes = mutableListOf<SegmentStrokeGeometry>()

                for (other in strokes) {
                    if (other.strokeIndex == bar.strokeIndex) continue
                    val overlapX = min(bar.bounds.right, other.bounds.right) - max(bar.bounds.left, other.bounds.left)
                    if (overlapX <= 0f) continue

                    // Vertical stroke crossing straight through the horizontal bar (e.g. 王, 中, 重, 書)
                    if (other.bounds.top < bar.bounds.top - crossTol &&
                        other.bounds.bottom > bar.bounds.bottom + crossTol
                    ) {
                        hasCrossingStroke = true
                        break
                    }
                    if (other.bounds.bottom <= bar.centerY + bar.height * 0.8f && other.centerY < bar.bounds.top) {
                        aboveStrokes.add(other)
                    } else if (other.bounds.top >= bar.centerY - bar.height * 0.8f && other.centerY > bar.bounds.bottom) {
                        belowStrokes.add(other)
                    }
                }

                if (hasCrossingStroke || aboveStrokes.isEmpty() || belowStrokes.isEmpty()) continue

                val aboveBounds = unionAll(aboveStrokes.map { it.bounds })
                val belowBounds = unionAll(belowStrokes.map { it.bounds })
                // Reject stacked horizontal lines like 二 / 三 / ≡
                val minPartHeight = medianCharHeight * 0.22f
                if (aboveBounds.height < minPartHeight || belowBounds.height < minPartHeight) continue

                // Guard against dense top-bottom CJK characters (e.g. 責, 言, 高, 音, 意, 算):
                // a real fraction is either taller than normal body text or sparse (<= 7 strokes),
                // and does not cram >= 6 strokes into a narrow sub-character box.
                val isDenseNarrowSubComponent =
                    (aboveStrokes.size >= 6 && aboveBounds.width < medianCharHeight * 0.90f) ||
                        (belowStrokes.size >= 6 && belowBounds.width < medianCharHeight * 0.90f)
                if (isDenseNarrowSubComponent) continue

                val isTallFraction = atom.height >= medianCharHeight * 1.22f
                val isSparseSimpleFraction = strokes.size <= 5
                if (isTallFraction || isSparseSimpleFraction) {
                    return true
                }
            }
        }
        return false
    }

    private fun detectRadicalEnclosure(
        atoms: List<GlyphAtom>,
        medianCharHeight: Float,
    ): Boolean {
        for (atom in atoms) {
            val strokes = atom.strokes
            if (strokes.size < 2) continue
            // Dense square CJK characters with top/left enclosures (家, 廣, 問, 同) are not radicals
            if (strokes.size >= 8 && atom.width <= medianCharHeight * 1.15f) continue

            for (candidate in strokes) {
                if (candidate.width < medianCharHeight * 0.85f || candidate.height < medianCharHeight * 0.68f) continue
                if (candidate.arcLength > 0f && candidate.arcLength < candidate.width + candidate.height * 0.85f) continue

                val innerLeft = candidate.bounds.left + candidate.width * 0.18f
                val innerTop = candidate.bounds.top + candidate.height * 0.14f
                val hasEnclosedStroke = strokes.any { other ->
                    other.strokeIndex != candidate.strokeIndex &&
                        other.bounds.left >= innerLeft &&
                        other.bounds.right <= candidate.bounds.right + medianCharHeight * 0.15f &&
                        other.bounds.top >= innerTop &&
                        other.bounds.bottom <= candidate.bounds.bottom + medianCharHeight * 0.15f &&
                        other.width < candidate.width * 0.85f
                }
                if (hasEnclosedStroke) return true
            }
        }
        return false
    }

    private fun detectEqualsSign(atoms: List<GlyphAtom>): Boolean {
        for (atom in atoms) {
            if (atom.strokes.size != 2) continue
            val s0 = atom.strokes[0]
            val s1 = atom.strokes[1]
            val bothHorizontal = s0.width >= s0.height * 2.2f && s1.width >= s1.height * 2.2f
            if (!bothHorizontal) continue
            val overlapX = min(s0.bounds.right, s1.bounds.right) - max(s0.bounds.left, s1.bounds.left)
            val minW = min(s0.width, s1.width).coerceAtLeast(1f)
            val verticalSep = abs(s0.centerY - s1.centerY)
            if (overlapX >= minW * 0.5f && verticalSep >= max(s0.height, s1.height) * 0.6f) {
                return true
            }
        }
        return false
    }

    private fun detectVerticalScripts(
        atoms: List<GlyphAtom>,
        clusterBounds: WorldBounds,
        medianCharHeight: Float,
    ): Boolean {
        if (atoms.size < 2) return false
        val clusterH = clusterBounds.height.coerceAtLeast(1f)
        val clusterCenterY = (clusterBounds.top + clusterBounds.bottom) * 0.5f

        for (i in atoms.indices) {
            val atom = atoms[i]
            if (atom.strokes.size > 3) continue
            val isSmallScript = atom.height <= medianCharHeight * 0.62f && atom.height < clusterH * 0.55f
            if (!isSmallScript) continue
            val isElevated = atom.bounds.bottom < clusterCenterY + clusterH * 0.04f
            val isLowered = atom.bounds.top > clusterCenterY - clusterH * 0.04f
            if (!isElevated && !isLowered) continue

            val hasTallerNeighbor = (i > 0 && atoms[i - 1].height >= atom.height * 1.45f) ||
                (i + 1 < atoms.size && atoms[i + 1].height >= atom.height * 1.45f)
            if (hasTallerNeighbor) return true
        }
        return false
    }

    /**
     * Promotes sparse non-CJK clusters (such as `dx` or `x` following `∫ f(x)`) into [MixedSegmentKind.MATH]
     * when immediately adjacent to a confident math cluster on the same visual line.
     */
    private fun propagateMathContext(
        classified: MutableList<ClassifiedRawCluster>,
        medianCharWidth: Float,
        medianCharHeight: Float,
        lineHeight: Float,
    ) {
        if (classified.size < 2) return
        val slotWidth = max(medianCharWidth, medianCharHeight * 0.65f).coerceAtLeast(16f)
        val neighborMaxGap = lineHeight * 1.9f

        fun isSparseMathContinuation(item: ClassifiedRawCluster): Boolean {
            if (item.score <= -2.0f) return false // Definitely dense CJK text
            val strokes = item.cluster.strokes
            val atoms = item.cluster.atoms
            val slots = max(1f, item.cluster.bounds.width / slotWidth)
            val strokesPerSlot = strokes.size / slots
            val avgStrokesPerAtom = strokes.size.toFloat() / atoms.size.coerceAtLeast(1)
            return strokesPerSlot <= 2.6f && avgStrokesPerAtom <= 2.5f && atoms.size <= 4
        }

        // Forward pass (handles `∫` -> `f(x)` -> `dx`)
        for (i in 1 until classified.size) {
            val prev = classified[i - 1]
            val curr = classified[i]
            if (prev.kind == MixedSegmentKind.MATH &&
                curr.kind == MixedSegmentKind.TEXT &&
                curr.cluster.gapBeforeWorld <= neighborMaxGap &&
                isSparseMathContinuation(curr)
            ) {
                curr.kind = MixedSegmentKind.MATH
                curr.score = max(curr.score, 0.8f)
            }
        }

        // Backward pass (handles `y =` or `f(x) =` if leading variable was sparse before `=`)
        for (i in classified.size - 2 downTo 0) {
            val curr = classified[i]
            val next = classified[i + 1]
            if (next.kind == MixedSegmentKind.MATH &&
                curr.kind == MixedSegmentKind.TEXT &&
                next.cluster.gapBeforeWorld <= neighborMaxGap &&
                isSparseMathContinuation(curr) &&
                curr.cluster.atoms.size <= 2
            ) {
                curr.kind = MixedSegmentKind.MATH
                curr.score = max(curr.score, 0.8f)
            }
        }
    }

    private fun mergeSameKindClusters(
        classified: List<ClassifiedRawCluster>,
        lineIndex: Int,
        maxMergeGap: Float,
    ): List<MixedStrokeCluster> {
        if (classified.isEmpty()) return emptyList()

        val result = mutableListOf<MixedStrokeCluster>()
        var accStrokes = classified.first().cluster.strokes.toMutableList()
        var accKind = classified.first().kind
        var accBounds = classified.first().cluster.bounds
        var accGap = classified.first().cluster.gapBeforeWorld
        var accScore = classified.first().score

        fun flush() {
            val dominantColor = StrokeColorAnalyzer.analyzeWeightedSamples(
                accStrokes.map { WeightedColorSample(it.colorArgb, it.weight) },
            ).dominantColorArgb
            result.add(
                MixedStrokeCluster(
                    // Keep chronological drawing order inside each cluster for ML Kit Digital Ink
                    strokeIndices = accStrokes.map { it.strokeIndex }.sorted(),
                    kind = accKind,
                    bounds = accBounds,
                    colorArgb = dominantColor,
                    lineIndex = lineIndex,
                    gapBeforeWorld = accGap,
                    mathScore = accScore,
                ),
            )
        }

        for (i in 1 until classified.size) {
            val next = classified[i]
            val gap = next.cluster.gapBeforeWorld
            if (next.kind == accKind && gap <= maxMergeGap) {
                accStrokes.addAll(next.cluster.strokes)
                accBounds = unionTwo(accBounds, next.cluster.bounds)
                accScore = max(accScore, next.score)
            } else {
                flush()
                accStrokes = next.cluster.strokes.toMutableList()
                accKind = next.kind
                accBounds = next.cluster.bounds
                accGap = gap
                accScore = next.score
            }
        }
        flush()
        return result
    }

    private fun median(values: List<Float>): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) * 0.5f
    }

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
