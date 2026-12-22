package com.example.mynotes.engine.ink

import androidx.ink.brush.StockBrushes
import androidx.ink.geometry.AffineTransform
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Supported erasing behaviors for the stylus Eraser tool.
 */
enum class EraserMode {
    /** Removes any entire [Stroke] touched by the eraser path. */
    WHOLE_STROKE,

    /** Splits and trims strokes along the eraser circle radius so only the erased segment is removed. */
    PRECISION,
}

/**
 * Calibrated eraser nib radii in Page World Units (relative to `DocumentLayout.PAGE_WIDTH_WORLD = 1000f`).
 */
enum class EraserSizePreset(
    val displayNameZh: String,
    val radiusWorld: Float,
) {
    SMALL("小", 12f),
    MEDIUM("中", 24f),
    LARGE("大", 44f),
}

/**
 * Immutable user configuration for the multimode Eraser tool.
 */
data class EraserSettings(
    val mode: EraserMode = EraserMode.WHOLE_STROKE,
    val sizePreset: EraserSizePreset = EraserSizePreset.MEDIUM,
    val eraseHighlighterOnly: Boolean = false,
) {
    val radiusWorld: Float
        get() = sizePreset.radiusWorld
}

/**
 * Multimode vector ink eraser engine supporting:
 * - **Whole-Stroke Mode**: `androidx.ink.geometry.Intersection` swept parallelogram queries.
 * - **Precision Partial Mode**: Swept-capsule distance partitioning with adaptive local segment
 *   subdivision so sparse strokes never tunnel, reconstructing valid `Stroke`s (`>= 2` points)
 *   with original `Brush`, pressure, tilt, orientation, and timestamps preserved.
 * - **Highlighter-Only Filter**: Optional filter skipping all non-highlighter strokes.
 */
object InkEraserEngine {

    /**
     * Returns `true` if [stroke] was authored with the Highlighter brush family.
     */
    fun isHighlighterStroke(stroke: Stroke): Boolean =
        stroke.brush.family == StockBrushes.highlighter()

    /**
     * Applies one eraser drag segment `(startX, startY) -> (endX, endY)` in page-local world
     * coordinates using [settings].
     *
     * Returns the exact same [strokes] instance if nothing changed (zero unnecessary state updates).
     */
    fun eraseSegment(
        strokes: List<Stroke>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        settings: EraserSettings,
        radiusOverrideWorld: Float = settings.radiusWorld,
    ): List<Stroke> {
        if (strokes.isEmpty()) return strokes
        val radius = max(radiusOverrideWorld, 1f)
        return when (settings.mode) {
            EraserMode.WHOLE_STROKE -> eraseWholeStrokes(
                strokes = strokes,
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                radiusWorld = radius,
                highlighterOnly = settings.eraseHighlighterOnly,
            )
            EraserMode.PRECISION -> erasePartialStrokes(
                strokes = strokes,
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                radiusWorld = radius,
                highlighterOnly = settings.eraseHighlighterOnly,
            )
        }
    }

    private fun eraseWholeStrokes(
        strokes: List<Stroke>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        radiusWorld: Float,
        highlighterOnly: Boolean,
    ): List<Stroke> {
        val eraserShape = StrokeEraser.buildSweptParallelogram(
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            radius = radiusWorld,
        )

        var anyChanged = false
        val remaining = ArrayList<Stroke>(strokes.size)
        for (stroke in strokes) {
            if (highlighterOnly && !isHighlighterStroke(stroke)) {
                remaining.add(stroke)
                continue
            }
            val hit = stroke.shape.intersects(eraserShape, AffineTransform.IDENTITY)
            if (hit) {
                anyChanged = true
            } else {
                remaining.add(stroke)
            }
        }
        return if (anyChanged) remaining else strokes
    }

    private fun erasePartialStrokes(
        strokes: List<Stroke>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        radiusWorld: Float,
        highlighterOnly: Boolean,
    ): List<Stroke> {
        var anyChanged = false
        val result = ArrayList<Stroke>(strokes.size)
        val scratch = StrokeInput()

        for (stroke in strokes) {
            if (highlighterOnly && !isHighlighterStroke(stroke)) {
                result.add(stroke)
                continue
            }

            // Fast AABB rejection before extracting sample points
            val box = stroke.shape.computeBoundingBox()
            val effectiveRadius = radiusWorld + stroke.brush.size * 0.25f
            if (box != null && !StrokeEraser.segmentIntersectsAabb(
                    startX = startX,
                    startY = startY,
                    endX = endX,
                    endY = endY,
                    radius = effectiveRadius + stroke.brush.size * 0.5f,
                    minX = box.xMin,
                    minY = box.yMin,
                    maxX = box.xMax,
                    maxY = box.yMax,
                )
            ) {
                result.add(stroke)
                continue
            }

            val inputs = stroke.inputs
            if (inputs.size == 0) {
                anyChanged = true
                continue
            }

            val points = ArrayList<TrimmablePoint>(inputs.size)
            for (i in 0 until inputs.size) {
                inputs.populate(i, scratch)
                points.add(
                    TrimmablePoint(
                        x = scratch.x,
                        y = scratch.y,
                        elapsedTimeMillis = scratch.elapsedTimeMillis,
                        toolType = scratch.toolType,
                        strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                        pressure = scratch.pressure,
                        tiltRadians = scratch.tiltRadians,
                        orientationRadians = scratch.orientationRadians,
                    ),
                )
            }

            val splitResult = erasePolylinePartial(
                points = points,
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                eraserRadius = radiusWorld,
            )

            if (!splitResult.modified) {
                result.add(stroke)
            } else {
                anyChanged = true
                for (subPoints in splitResult.remainingSubPolylines) {
                    buildStrokeFromPoints(stroke, subPoints)?.let(result::add)
                }
            }
        }

        return if (anyChanged) result else strokes
    }

    /**
     * Result of pure-Kotlin partial polyline erasing.
     */
    data class PartialEraseResult(
        val modified: Boolean,
        val remainingSubPolylines: List<List<TrimmablePoint>>,
    )

    /**
     * Pure-Kotlin precision eraser over a sampled polyline [points] against the swept eraser capsule
     * from `(startX, startY)` to `(endX, endY)` with radius [eraserRadius].
     *
     * - Locally subdivides any segment whose bounding box nears the eraser capsule so sparse
     *   straight segments are cleanly cut right at the circle boundary instead of tunneling.
     * - Partitions points into contiguous runs strictly outside the eraser capsule (`dist > eraserRadius`).
     * - Drops fragments with fewer than 2 points so every reconstructed Jetpack Ink [Stroke] is valid.
     */
    fun erasePolylinePartial(
        points: List<TrimmablePoint>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        eraserRadius: Float,
    ): PartialEraseResult {
        if (points.isEmpty()) {
            return PartialEraseResult(modified = false, remainingSubPolylines = emptyList())
        }

        val radius = max(eraserRadius, 1f)
        val radiusSq = radius * radius

        if (points.size == 1) {
            val pt = points[0]
            val inside = distanceSquaredPointToSegment(pt.x, pt.y, startX, startY, endX, endY) <= radiusSq
            return if (inside) {
                PartialEraseResult(modified = true, remainingSubPolylines = emptyList())
            } else {
                PartialEraseResult(modified = false, remainingSubPolylines = listOf(points))
            }
        }

        // Locally densify only segments that pass near the eraser capsule so long sparse segments
        // split smoothly at the eraser circle boundary without inflating untouched parts of the stroke.
        val maxStep = max(radius * 0.25f, 2f)
        val densePoints = ArrayList<TrimmablePoint>(points.size + 16)
        densePoints.add(points[0])

        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val nearCapsule = StrokeEraser.segmentIntersectsAabb(
                startX = startX,
                startY = startY,
                endX = endX,
                endY = endY,
                radius = radius,
                minX = minOf(a.x, b.x),
                minY = minOf(a.y, b.y),
                maxX = maxOf(a.x, b.x),
                maxY = maxOf(a.y, b.y),
            )
            if (nearCapsule) {
                val segLen = hypot(b.x - a.x, b.y - a.y)
                if (segLen > maxStep) {
                    val steps = ceil(segLen / maxStep).toInt().coerceAtMost(64)
                    for (s in 1 until steps) {
                        densePoints.add(interpolatePoint(a, b, s.toFloat() / steps))
                    }
                }
            }
            densePoints.add(b)
        }

        var anyErased = false
        val subPolylines = ArrayList<List<TrimmablePoint>>()
        var currentRun = ArrayList<TrimmablePoint>()

        for (pt in densePoints) {
            val distSq = distanceSquaredPointToSegment(pt.x, pt.y, startX, startY, endX, endY)
            if (distSq <= radiusSq) {
                anyErased = true
                if (currentRun.size >= 2) {
                    subPolylines.add(currentRun)
                }
                if (currentRun.isNotEmpty()) {
                    currentRun = ArrayList()
                }
            } else {
                currentRun.add(pt)
            }
        }

        if (currentRun.size >= 2) {
            subPolylines.add(currentRun)
        }

        if (!anyErased) {
            return PartialEraseResult(modified = false, remainingSubPolylines = listOf(points))
        }
        return PartialEraseResult(modified = true, remainingSubPolylines = subPolylines)
    }

    /**
     * Returns the squared Euclidean distance from point `(px, py)` to segment `(ax, ay)-(bx, by)`.
     */
    internal fun distanceSquaredPointToSegment(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float,
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val abLenSq = abx * abx + aby * aby
        if (abLenSq <= 1e-6f) {
            val dx = px - ax
            val dy = py - ay
            return dx * dx + dy * dy
        }
        val t = (((px - ax) * abx + (py - ay) * aby) / abLenSq).coerceIn(0f, 1f)
        val projX = ax + t * abx
        val projY = ay + t * aby
        val dx = px - projX
        val dy = py - projY
        return dx * dx + dy * dy
    }

    private fun interpolatePoint(a: TrimmablePoint, b: TrimmablePoint, t: Float): TrimmablePoint {
        val clampedT = t.coerceIn(0f, 1f)
        val elapsed = a.elapsedTimeMillis + ((b.elapsedTimeMillis - a.elapsedTimeMillis) * clampedT).roundToLong()
        return TrimmablePoint(
            x = a.x + (b.x - a.x) * clampedT,
            y = a.y + (b.y - a.y) * clampedT,
            elapsedTimeMillis = elapsed.coerceAtLeast(a.elapsedTimeMillis),
            toolType = a.toolType,
            strokeUnitLengthCm = a.strokeUnitLengthCm,
            pressure = interpolateOptional(a.pressure, b.pressure, clampedT, StrokeInput.NO_PRESSURE),
            tiltRadians = interpolateOptional(a.tiltRadians, b.tiltRadians, clampedT, StrokeInput.NO_TILT),
            orientationRadians = interpolateOptional(a.orientationRadians, b.orientationRadians, clampedT, StrokeInput.NO_ORIENTATION),
        )
    }

    private fun interpolateOptional(a: Float, b: Float, t: Float, sentinel: Float): Float {
        if (a == sentinel || b == sentinel) return a
        return a + (b - a) * t
    }

    private fun buildStrokeFromPoints(original: Stroke, points: List<TrimmablePoint>): Stroke? {
        if (points.size < 2) return null
        val batch = MutableStrokeInputBatch()
        val baseTime = points.first().elapsedTimeMillis
        var lastTime = -1L

        for ([x, y, elapsedTimeMillis, toolType, strokeUnitLengthCm, pressure, tiltRadians, orientationRadians] in points) {
            val normalizedTime = (elapsedTimeMillis - baseTime).coerceAtLeast(0L)
            val monotonicTime = if (normalizedTime < lastTime) lastTime else normalizedTime
            lastTime = monotonicTime
            batch.add(
                type = toolType,
                x = x,
                y = y,
                elapsedTimeMillis = monotonicTime,
                strokeUnitLengthCm = strokeUnitLengthCm,
                pressure = pressure,
                tiltRadians = tiltRadians,
                orientationRadians = orientationRadians,
            )
        }
        return if (batch.size >= 2) {
            Stroke(brush = original.brush, inputs = batch)
        } else {
            null
        }
    }
}
