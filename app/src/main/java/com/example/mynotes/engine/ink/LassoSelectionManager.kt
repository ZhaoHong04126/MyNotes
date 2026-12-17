package com.example.mynotes.engine.ink

import androidx.ink.brush.Brush
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin 2D world coordinate point used for lasso selection polygons.
 */
data class WorldPoint(
    val x: Float,
    val y: Float,
)

/**
 * Axis-aligned bounding box in canvas world coordinates.
 */
data class WorldBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun contains(x: Float, y: Float, padding: Float = 0f): Boolean =
        x >= left - padding && x <= right + padding && y >= top - padding && y <= bottom + padding

    fun offset(dx: Float, dy: Float): WorldBounds =
        WorldBounds(left + dx, top + dy, right + dx, bottom + dy)
}

/**
 * Geometry engine for freehand Lasso selection, point-in-polygon hit-testing against
 * `androidx.ink.strokes.Stroke` objects, union bounding box computation, and stroke translation.
 */
object LassoSelectionManager {
    private const val MAX_SAMPLES_PER_STROKE = 28

    /**
     * Returns the indices of [strokes] enclosed by the closed [polygon] in world coordinates.
     * Uses `stroke.shape.computeBoundingBox()` for fast AABB rejection followed by ray-casting
     * point-in-polygon checks on sampled `stroke.inputs` points.
     */
    fun findSelectedStrokeIndices(
        strokes: List<Stroke>,
        polygon: List<WorldPoint>,
    ): Set<Int> {
        if (strokes.isEmpty() || polygon.size < 3) return emptySet()

        var polyMinX = Float.POSITIVE_INFINITY
        var polyMinY = Float.POSITIVE_INFINITY
        var polyMaxX = Float.NEGATIVE_INFINITY
        var polyMaxY = Float.NEGATIVE_INFINITY
        for (p in polygon) {
            polyMinX = min(polyMinX, p.x)
            polyMinY = min(polyMinY, p.y)
            polyMaxX = max(polyMaxX, p.x)
            polyMaxY = max(polyMaxY, p.y)
        }

        val selected = LinkedHashSet<Int>()
        val scratchInput = StrokeInput()

        for (index in strokes.indices) {
            val stroke = strokes[index]
            val box = stroke.shape.computeBoundingBox() ?: continue

            // Fast AABB broad-phase rejection
            if (box.xMax < polyMinX || box.xMin > polyMaxX || box.yMax < polyMinY || box.yMin > polyMaxY) {
                continue
            }

            val inputs = stroke.inputs
            val count = inputs.size
            if (count <= 0) continue

            val step = max(1, count / MAX_SAMPLES_PER_STROKE)
            var checked = 0
            var inside = 0
            var i = 0
            while (i < count) {
                inputs.populate(i, scratchInput)
                checked++
                if (isPointInPolygon(scratchInput.x, scratchInput.y, polygon)) {
                    inside++
                }
                i += step
            }
            // Always include the final sample point
            if ((count - 1) % step != 0) {
                inputs.populate(count - 1, scratchInput)
                checked++
                if (isPointInPolygon(scratchInput.x, scratchInput.y, polygon)) {
                    inside++
                }
            }

            val isSmallGlyph = (box.xMax - box.xMin) <= 24f && (box.yMax - box.yMin) <= 24f
            if (inside * 2 >= checked || (isSmallGlyph && inside > 0)) {
                selected.add(index)
            }
        }
        return selected
    }

    /**
     * Computes the tight world-space union bounding box of the strokes at [selectedIndices].
     */
    fun computeUnionBounds(
        strokes: List<Stroke>,
        selectedIndices: Set<Int>,
    ): WorldBounds? {
        if (selectedIndices.isEmpty()) return null
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var foundAny = false

        for (idx in selectedIndices) {
            val stroke = strokes.getOrNull(idx) ?: continue
            val box = stroke.shape.computeBoundingBox() ?: continue
            minX = min(minX, box.xMin)
            minY = min(minY, box.yMin)
            maxX = max(maxX, box.xMax)
            maxY = max(maxY, box.yMax)
            foundAny = true
        }
        return if (foundAny) WorldBounds(minX, minY, maxX, maxY) else null
    }

    /**
     * Creates a new [Stroke] with all input coordinates shifted by `(dx, dy)` in world space,
     * preserving brush style, pressure, tilt, orientation, and timestamps.
     */
    fun translateStroke(stroke: Stroke, dx: Float, dy: Float): Stroke {
        if (dx == 0f && dy == 0f) return stroke
        val source = stroke.inputs
        val mutable = MutableStrokeInputBatch()
        val scratch = StrokeInput()

        for (i in 0 until source.size) {
            source.populate(i, scratch)
            mutable.add(
                type = scratch.toolType,
                x = scratch.x + dx,
                y = scratch.y + dy,
                elapsedTimeMillis = scratch.elapsedTimeMillis,
                strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                pressure = scratch.pressure,
                tiltRadians = scratch.tiltRadians,
                orientationRadians = scratch.orientationRadians,
            )
        }
        return Stroke(brush = stroke.brush, inputs = mutable.toImmutable())
    }

    /**
     * Translates all strokes whose indices are in [selectedIndices] by `(dx, dy)`.
     */
    fun translateSelectedStrokes(
        strokes: List<Stroke>,
        selectedIndices: Set<Int>,
        dx: Float,
        dy: Float,
    ): List<Stroke> {
        if (selectedIndices.isEmpty() || (dx == 0f && dy == 0f)) return strokes
        return strokes.mapIndexed { idx, stroke ->
            if (idx in selectedIndices) translateStroke(stroke, dx, dy) else stroke
        }
    }

    /**
     * Computes a replacement ARGB color integer that applies the RGB channels of [newColorArgb]
     * while preserving the original alpha channel of [existingColorArgb] (e.g., keeping
     * Highlighter translucency and Pencil softness intact).
     */
    fun mergeColorPreservingAlpha(existingColorArgb: Int, newColorArgb: Int): Int {
        val preservedAlpha = existingColorArgb and (0xFF shl 24)
        return preservedAlpha or (newColorArgb and 0x00FFFFFF)
    }

    /**
     * Creates a new [Stroke] with an updated brush color and/or thickness while preserving the
     * original [Brush.family], alpha translucency, epsilon, and immutable input batch
     * (pressure, tilt, orientation, timestamps).
     */
    fun restyleStroke(
        stroke: Stroke,
        colorArgb: Int? = null,
        sizeWorld: Float? = null,
    ): Stroke {
        if (colorArgb == null && sizeWorld == null) return stroke
        val originalBrush = stroke.brush
        val targetColor = if (colorArgb != null) {
            mergeColorPreservingAlpha(originalBrush.colorIntArgb, colorArgb)
        } else {
            originalBrush.colorIntArgb
        }
        val targetSize = if (sizeWorld != null) {
            sizeWorld.coerceIn(
                StrokeThicknessSlots.PEN_MIN_THICKNESS,
                StrokeThicknessSlots.HIGHLIGHTER_MAX_THICKNESS,
            )
        } else {
            originalBrush.size
        }
        if (targetColor == originalBrush.colorIntArgb && targetSize == originalBrush.size) {
            return stroke
        }
        val updatedBrush = Brush.createWithColorIntArgb(
            family = originalBrush.family,
            colorIntArgb = targetColor,
            size = targetSize,
            epsilon = originalBrush.epsilon.coerceAtLeast(0.01f),
        )
        return Stroke(brush = updatedBrush, inputs = stroke.inputs)
    }

    /**
     * Restyles all strokes whose indices are in [selectedIndices] with the given optional
     * [colorArgb] and/or [sizeWorld].
     */
    fun restyleSelectedStrokes(
        strokes: List<Stroke>,
        selectedIndices: Set<Int>,
        colorArgb: Int? = null,
        sizeWorld: Float? = null,
    ): List<Stroke> {
        if (selectedIndices.isEmpty() || (colorArgb == null && sizeWorld == null)) return strokes
        return strokes.mapIndexed { idx, stroke ->
            if (idx in selectedIndices) {
                restyleStroke(stroke, colorArgb = colorArgb, sizeWorld = sizeWorld)
            } else {
                stroke
            }
        }
    }

    /**
     * Standard even-odd ray-casting point-in-polygon test.
     */
    fun isPointInPolygon(px: Float, py: Float, polygon: List<WorldPoint>): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val xi = polygon[i].x
            val yi = polygon[i].y
            val xj = polygon[j].x
            val yj = polygon[j].y

            val crossesY = (yi > py) != (yj > py)
            if (crossesY) {
                val intersectX = (xj - xi) * (py - yi) / (yj - yi) + xi
                if (px < intersectX) {
                    inside = !inside
                }
            }
            j = i
        }
        return inside
    }
}
