package com.example.mynotes.engine.ink

import android.graphics.Matrix
import androidx.compose.ui.geometry.Offset

/**
 * Single Source of Truth for converting between **Page World Coordinates** and **Screen/View Coordinates**.
 *
 * Transform definition (`TransformOrigin(0, 0)`):
 * - World -> Screen: `screen = world * scale + offset`  (`scale` then `translate(offset)`)
 * - Screen -> World: `world = (screen - offset) / scale` (`translate(-offset)` then `scale(1 / scale)`)
 */
data class CanvasViewportTransform(
    val scale: Float = 1f,
    val offset: Offset = Offset.Zero,
) {
    val isIdentity: Boolean
        get() = scale == 1f && offset == Offset.Zero

    fun worldToScreen(worldX: Float, worldY: Float): Offset = Offset(
        x = worldX * scale + offset.x,
        y = worldY * scale + offset.y,
    )

    fun screenToWorld(screenX: Float, screenY: Float): WorldPoint = WorldPoint(
        x = (screenX - offset.x) / scale,
        y = (screenY - offset.y) / scale,
    )

    /**
     * Populates [outMatrix] with `world -> view`: `scale(s, s)` followed by `postTranslate(ox, oy)`.
     */
    fun populateWorldToViewMatrix(outMatrix: Matrix) {
        outMatrix.reset()
        outMatrix.setScale(scale, scale)
        outMatrix.postTranslate(offset.x, offset.y)
    }

    /**
     * Populates [outMatrix] with `view -> world`: `translate(-ox, -oy)` followed by `postScale(1/s, 1/s)`.
     */
    fun populateViewToWorldMatrix(outMatrix: Matrix) {
        outMatrix.reset()
        outMatrix.setTranslate(-offset.x, -offset.y)
        outMatrix.postScale(1f / scale, 1f / scale)
    }

    /**
     * Applies a finger pinch-to-zoom + pan gesture anchored at [centroid] in screen coordinates.
     */
    fun applyGesture(
        centroid: Offset,
        pan: Offset,
        zoom: Float,
        minScale: Float = MIN_SCALE,
        maxScale: Float = MAX_SCALE,
    ): CanvasViewportTransform {
        val newScale = (scale * zoom).coerceIn(minScale, maxScale)
        val scaleRatio = newScale / scale
        val newOffset = if (centroid != Offset.Zero && zoom != 1f) {
            Offset(
                x = centroid.x - (centroid.x - offset.x) * scaleRatio + pan.x,
                y = centroid.y - (centroid.y - offset.y) * scaleRatio + pan.y,
            )
        } else {
            offset + pan
        }
        return CanvasViewportTransform(scale = newScale, offset = newOffset)
    }

    companion object {
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 4.0f
    }
}
