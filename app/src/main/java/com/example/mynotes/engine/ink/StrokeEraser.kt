package com.example.mynotes.engine.ink

import androidx.ink.geometry.AffineTransform
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.geometry.MutableParallelogram
import androidx.ink.geometry.MutableVec
import androidx.ink.strokes.Stroke
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * Geometry-based stroke eraser powered by `androidx.ink.geometry.Intersection`.
 *
 * Sweeps a padded parallelogram along the stylus eraser path in world coordinates and queries
 * each committed [Stroke]'s `PartitionedMesh` (`stroke.shape`) for intersection.
 */
object StrokeEraser {
    private const val MIN_SEGMENT_LENGTH = 0.5f

    /**
     * Returns a new list with all strokes intersecting the world-space segment
     * `(startX, startY) -> (endX, endY)` (padded by [eraserRadiusWorld]) removed.
     */
    fun eraseIntersectingStrokes(
        strokes: List<Stroke>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        eraserRadiusWorld: Float,
    ): List<Stroke> {
        if (strokes.isEmpty()) return strokes
        val radius = max(eraserRadiusWorld, 1f)
        val eraserShape = buildSweptParallelogram(
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            radius = radius,
        )

        var anyRemoved = false
        val remaining = ArrayList<Stroke>(strokes.size)
        for (stroke in strokes) {
            val hit = stroke.shape.intersects(eraserShape, AffineTransform.IDENTITY)
            if (hit) {
                anyRemoved = true
            } else {
                remaining.add(stroke)
            }
        }
        return if (anyRemoved) remaining else strokes
    }

    /**
     * Builds an axis-aligned or rotated [MutableParallelogram] covering the swept path of a
     * circular/square eraser nib from `(startX, startY)` to `(endX, endY)`.
     */
    internal fun buildSweptParallelogram(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        radius: Float,
    ): MutableParallelogram {
        val dx = endX - startX
        val dy = endY - startY
        val dist = hypot(dx, dy)
        val centerX = (startX + endX) * 0.5f
        val centerY = (startY + endY) * 0.5f
        val diameter = radius * 2f

        return if (dist < MIN_SEGMENT_LENGTH) {
            MutableParallelogram().populateFromCenterAndDimensions(
                center = MutableVec(centerX, centerY),
                width = diameter,
                height = diameter,
            )
        } else {
            val angleRad = atan2(dy, dx)
            MutableParallelogram().populateFromCenterDimensionsAndRotationInDegrees(
                center = MutableVec(centerX, centerY),
                width = dist + diameter,
                height = diameter,
                rotationDegrees = Math.toDegrees(angleRad.toDouble()).toFloat(),
            )
        }
    }

    /**
     * Pure-Kotlin bounding-box + segment distance helper for fast unit-testable hit-testing.
     */
    fun segmentIntersectsAabb(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        radius: Float,
        minX: Float,
        minY: Float,
        maxX: Float,
        maxY: Float,
    ): Boolean {
        val expandedMinX = minX - radius
        val expandedMinY = minY - radius
        val expandedMaxX = maxX + radius
        val expandedMaxY = maxY + radius

        val segMinX = minOf(startX, endX)
        val segMaxX = maxOf(startX, endX)
        val segMinY = minOf(startY, endY)
        val segMaxY = maxOf(startY, endY)

        return segMaxX >= expandedMinX &&
            segMinX <= expandedMaxX &&
            segMaxY >= expandedMinY &&
            segMinY <= expandedMaxY
    }
}
