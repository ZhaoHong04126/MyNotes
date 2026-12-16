package com.example.mynotes.engine.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Independent persisted configuration for the Highlighter tool.
 */
data class HighlighterSettings(
    val widthWorld: Float = DEFAULT_WIDTH_WORLD,
    val opacity: Float = DEFAULT_OPACITY,
    val straightLine: Boolean = true,
) {
    companion object {
        const val MIN_WIDTH_WORLD = StrokeThicknessSlots.HIGHLIGHTER_MIN_THICKNESS
        const val MAX_WIDTH_WORLD = StrokeThicknessSlots.HIGHLIGHTER_MAX_THICKNESS
        const val DEFAULT_WIDTH_WORLD = 22f

        const val MIN_OPACITY = 0.15f
        const val MAX_OPACITY = 0.75f
        const val DEFAULT_OPACITY = 0.38f

        fun clampWidth(width: Float): Float = width.coerceIn(MIN_WIDTH_WORLD, MAX_WIDTH_WORLD)
        fun clampOpacity(opacity: Float): Float = opacity.coerceIn(MIN_OPACITY, MAX_OPACITY)
    }
}

/**
 * Smart straight-line helper for the Highlighter tool:
 * - Constrains a drag gesture from [start] to [rawEnd] into a clean straight segment.
 * - Snaps to exact horizontal (`0°`) or vertical (`90°`) when within `±5°` for neat underlining
 *   of formulas, headings, and definitions.
 * - Constructs a valid Jetpack Ink [Stroke] with evenly interpolated inputs so it renders with
 *   `CanvasStrokeRenderer`, serializes natively via `InkFileStorage`, and supports precision erasing.
 */
object StraightLineHighlighter {
    const val AXIS_SNAP_TOLERANCE_DEGREES = 5f
    private const val SAMPLE_STEP_WORLD = 20f
    private const val MAX_INTERPOLATED_SEGMENTS = 32
    private const val MIN_STROKE_LENGTH_WORLD = 1.5f

    /**
     * Returns the straight-line endpoint snapped to horizontal (`0°`) or vertical (`90°`) when
     * the segment angle is within [snapToleranceDegrees] of an axis.
     */
    fun snapEndpoint(
        start: WorldPoint,
        rawEnd: WorldPoint,
        snapToleranceDegrees: Float = AXIS_SNAP_TOLERANCE_DEGREES,
    ): WorldPoint {
        val dx = rawEnd.x - start.x
        val dy = rawEnd.y - start.y
        val dist = hypot(dx, dy)
        if (dist < 1f) return rawEnd

        val angleFromHorizontalDeg = Math.toDegrees(atan2(abs(dy).toDouble(), abs(dx).toDouble())).toFloat()
        return when {
            angleFromHorizontalDeg <= snapToleranceDegrees -> WorldPoint(rawEnd.x, start.y)
            angleFromHorizontalDeg >= 90f - snapToleranceDegrees -> WorldPoint(start.x, rawEnd.y)
            else -> rawEnd
        }
    }

    /**
     * Clamps a world point to the valid A4 page sheet bounds.
     */
    fun clampToPageBounds(point: WorldPoint): WorldPoint = WorldPoint(
        x = point.x.coerceIn(0f, DocumentLayout.PAGE_WIDTH_WORLD),
        y = point.y.coerceIn(0f, DocumentLayout.PAGE_HEIGHT_WORLD),
    )

    /**
     * Builds a Jetpack Ink [Stroke] along the straight line from [start] to [end] using [brush].
     * Returns `null` if the line length is negligibly short (unless [allowShortTap] is true).
     */
    fun buildStraightLineStroke(
        start: WorldPoint,
        end: WorldPoint,
        brush: Brush,
        allowShortTap: Boolean = false,
    ): Stroke? {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dist = hypot(dx, dy)
        if (dist < MIN_STROKE_LENGTH_WORLD && !allowShortTap) {
            return null
        }

        val effectiveEnd = if (dist < 0.5f) {
            WorldPoint((start.x + 1f).coerceAtMost(DocumentLayout.PAGE_WIDTH_WORLD), start.y)
        } else {
            end
        }

        val segmentCount = ceil(dist / SAMPLE_STEP_WORLD)
            .toInt()
            .coerceIn(2, MAX_INTERPOLATED_SEGMENTS)

        val batch = MutableStrokeInputBatch()
        for (i in 0..segmentCount) {
            val t = i.toFloat() / segmentCount
            val x = start.x + (effectiveEnd.x - start.x) * t
            val y = start.y + (effectiveEnd.y - start.y) * t
            batch.add(
                type = InputToolType.STYLUS,
                x = x,
                y = y,
                elapsedTimeMillis = i * 8L,
                pressure = 0.5f,
            )
        }
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }
}
