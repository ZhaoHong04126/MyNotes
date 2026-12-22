package com.example.mynotes.engine.ink

import androidx.ink.geometry.MutableParallelogram
import androidx.ink.geometry.MutableVec
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Geometry-based stroke eraser powered by `androidx.ink.geometry.Intersection`.
 *
 * Sweeps a padded parallelogram along the stylus eraser path in world coordinates and queries
 * each committed `Stroke`'s `PartitionedMesh` (`stroke.shape`) for intersection.
 */
object StrokeEraser {
    private const val MIN_SEGMENT_LENGTH = 0.5f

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
