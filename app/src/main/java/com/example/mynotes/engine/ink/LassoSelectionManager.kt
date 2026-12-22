package com.example.mynotes.engine.ink

import androidx.ink.brush.Brush
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.TextBlock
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
        for ([x, y] in polygon) {
            polyMinX = min(polyMinX, x)
            polyMinY = min(polyMinY, y)
            polyMaxX = max(polyMaxX, x)
            polyMaxY = max(polyMaxY, y)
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
     * Returns the IDs of [mathBlocks] touched or enclosed by the closed [polygon] in page-local coordinates.
     */
    fun findSelectedMathBlockIds(
        mathBlocks: List<MathBlock>,
        polygon: List<WorldPoint>,
    ): Set<String> {
        if (mathBlocks.isEmpty() || polygon.size < 3) return emptySet()
        val selected = LinkedHashSet<String>()
        for ([id, _, _, x, y, width, height] in mathBlocks) {
            val bounds = WorldBounds(
                left = x,
                top = y,
                right = x + width.coerceAtLeast(1f),
                bottom = y + height.coerceAtLeast(1f),
            )
            if (isBoundsInLasso(bounds, polygon)) {
                selected.add(id)
            }
        }
        return selected
    }

    /**
     * Returns the IDs of [textBlocks] touched or enclosed by the closed [polygon] in page-local coordinates.
     * Insets each block's visual horizontal/vertical padding so tightly packed individual CJK characters
     * and English words do not accidentally select their immediate neighbors.
     */
    fun findSelectedTextBlockIds(
        textBlocks: List<TextBlock>,
        polygon: List<WorldPoint>,
    ): Set<String> {
        if (textBlocks.isEmpty() || polygon.size < 3) return emptySet()
        val selected = LinkedHashSet<String>()
        for ([id, _, _, x, y, width, height] in textBlocks) {
            val w = width.coerceAtLeast(1f)
            val h = height.coerceAtLeast(1f)
            val insetH = min(8f, w * 0.28f)
            val insetV = min(4f, h * 0.22f)
            val bounds = WorldBounds(
                left = x + insetH,
                top = y + insetV,
                right = (x + w - insetH).coerceAtLeast(x + insetH + 1f),
                bottom = (y + h - insetV).coerceAtLeast(y + insetV + 1f),
            )
            if (isBoundsInLasso(bounds, polygon)) {
                selected.add(id)
            }
        }
        return selected
    }

    /**
     * Computes the tight union [WorldBounds] covering all selected strokes, math blocks, and text blocks.
     */
    fun computeCombinedUnionBounds(
        strokes: List<Stroke>,
        selectedStrokeIndices: Set<Int>,
        mathBlocks: List<MathBlock>,
        selectedMathBlockIds: Set<String>,
        textBlocks: List<TextBlock>,
        selectedTextBlockIds: Set<String>,
    ): WorldBounds? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var foundAny = false

        val strokeBounds = computeUnionBounds(strokes, selectedStrokeIndices)
        if (strokeBounds != null) {
            minX = min(minX, strokeBounds.left)
            minY = min(minY, strokeBounds.top)
            maxX = max(maxX, strokeBounds.right)
            maxY = max(maxY, strokeBounds.bottom)
            foundAny = true
        }

        if (selectedMathBlockIds.isNotEmpty()) {
            for ([id, _, _, x, y, width, height] in mathBlocks) {
                if (id !in selectedMathBlockIds) continue
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x + width.coerceAtLeast(1f))
                maxY = max(maxY, y + height.coerceAtLeast(1f))
                foundAny = true
            }
        }

        if (selectedTextBlockIds.isNotEmpty()) {
            for ([id, _, _, x, y, width, height] in textBlocks) {
                if (id !in selectedTextBlockIds) continue
                minX = min(minX, x)
                minY = min(minY, y)
                maxX = max(maxX, x + width.coerceAtLeast(1f))
                maxY = max(maxY, y + height.coerceAtLeast(1f))
                foundAny = true
            }
        }

        return if (foundAny) WorldBounds(minX, minY, maxX, maxY) else null
    }

    /**
     * Returns true if [bounds] overlaps or is enclosed by the closed [polygon]:
     * - Center, any corner, or any edge midpoint of [bounds] lies inside [polygon], OR
     * - Any vertex of [polygon] lies inside [bounds], OR
     * - Any edge of [polygon] intersects an edge of [bounds].
     */
    fun isBoundsInLasso(bounds: WorldBounds, polygon: List<WorldPoint>): Boolean {
        if (polygon.size < 3) return false

        var polyMinX = Float.POSITIVE_INFINITY
        var polyMinY = Float.POSITIVE_INFINITY
        var polyMaxX = Float.NEGATIVE_INFINITY
        var polyMaxY = Float.NEGATIVE_INFINITY
        for ([x, y] in polygon) {
            polyMinX = min(polyMinX, x)
            polyMinY = min(polyMinY, y)
            polyMaxX = max(polyMaxX, x)
            polyMaxY = max(polyMaxY, y)
        }
        if (bounds.right < polyMinX || bounds.left > polyMaxX || bounds.bottom < polyMinY || bounds.top > polyMaxY) {
            return false
        }

        val cx = (bounds.left + bounds.right) * 0.5f
        val cy = (bounds.top + bounds.bottom) * 0.5f
        if (
            isPointInPolygon(cx, cy, polygon) ||
            isPointInPolygon(bounds.left, bounds.top, polygon) ||
            isPointInPolygon(bounds.right, bounds.top, polygon) ||
            isPointInPolygon(bounds.left, bounds.bottom, polygon) ||
            isPointInPolygon(bounds.right, bounds.bottom, polygon) ||
            isPointInPolygon(cx, bounds.top, polygon) ||
            isPointInPolygon(cx, bounds.bottom, polygon) ||
            isPointInPolygon(bounds.left, cy, polygon) ||
            isPointInPolygon(bounds.right, cy, polygon)
        ) {
            return true
        }

        for ([x, y] in polygon) {
            if (bounds.contains(x, y)) return true
        }

        var prev = polygon.last()
        for (curr in polygon) {
            if (segmentIntersectsRect(prev.x, prev.y, curr.x, curr.y, bounds)) {
                return true
            }
            prev = curr
        }
        return false
    }

    private fun segmentIntersectsRect(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        rect: WorldBounds,
    ): Boolean {
        // Parametric segment-AABB clipping test
        val dx = x2 - x1
        val dy = y2 - y1
        var tMin = 0f
        var tMax = 1f

        val p = floatArrayOf(-dx, dx, -dy, dy)
        val q = floatArrayOf(
            x1 - rect.left,
            rect.right - x1,
            y1 - rect.top,
            rect.bottom - y1,
        )
        for (i in 0 until 4) {
            val pi = p[i]
            val qi = q[i]
            if (pi == 0f) {
                if (qi < 0f) return false
            } else {
                val t = qi / pi
                if (pi < 0f) {
                    if (t > tMax) return false
                    if (t > tMin) tMin = t
                } else {
                    if (t < tMin) return false
                    if (t < tMax) tMax = t
                }
            }
        }
        return tMin <= tMax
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
        return Stroke(brush = stroke.brush, inputs = mutable)
    }

    /**
     * Scales all input coordinates of [stroke] uniformly around `(anchorX, anchorY)` by [scale],
     * also scaling `brush.size` proportionally while preserving brush family, color, pressure,
     * tilt, orientation, and timestamps.
     */
    fun scaleStroke(
        stroke: Stroke,
        anchorX: Float,
        anchorY: Float,
        scale: Float,
    ): Stroke {
        if (scale == 1f) return stroke
        val source = stroke.inputs
        val mutable = MutableStrokeInputBatch()
        val scratch = StrokeInput()

        for (i in 0 until source.size) {
            source.populate(i, scratch)
            mutable.add(
                type = scratch.toolType,
                x = anchorX + (scratch.x - anchorX) * scale,
                y = anchorY + (scratch.y - anchorY) * scale,
                elapsedTimeMillis = scratch.elapsedTimeMillis,
                strokeUnitLengthCm = scratch.strokeUnitLengthCm,
                pressure = scratch.pressure,
                tiltRadians = scratch.tiltRadians,
                orientationRadians = scratch.orientationRadians,
            )
        }
        val originalBrush = stroke.brush
        val scaledSize = (originalBrush.size * scale).coerceIn(
            StrokeThicknessSlots.PEN_MIN_THICKNESS,
            StrokeThicknessSlots.HIGHLIGHTER_MAX_THICKNESS,
        )
        val scaledBrush = Brush.createWithColorIntArgb(
            family = originalBrush.family,
            colorIntArgb = originalBrush.colorIntArgb,
            size = scaledSize,
            epsilon = originalBrush.epsilon.coerceAtLeast(0.01f),
        )
        return Stroke(brush = scaledBrush, inputs = mutable)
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
        val targetSize = sizeWorld?.coerceIn(
            StrokeThicknessSlots.PEN_MIN_THICKNESS,
            StrokeThicknessSlots.HIGHLIGHTER_MAX_THICKNESS,
        ) ?: originalBrush.size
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
