package com.example.mynotes.engine.ink

import kotlin.math.max
import kotlin.math.min

/**
 * Corner drag handles placed on the four corners of a selected block or lasso bounding box.
 */
enum class ResizeCorner {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

/**
 * Live uniform scale preview around a fixed opposite-corner anchor in page-local coordinates.
 */
data class ResizePreviewTransform(
    val anchorX: Float,
    val anchorY: Float,
    val scale: Float,
    val resizedBounds: WorldBounds,
) {
    fun mapX(x: Float): Float = anchorX + (x - anchorX) * scale
    fun mapY(y: Float): Float = anchorY + (y - anchorY) * scale
}

/**
 * Pure-Kotlin proportional corner-resize geometry so dragging any of the 4 corner handles
 * scales formulas, text blocks, and lasso selections smoothly around the opposite corner while
 * keeping them cleanly inside the A4 page bounds.
 */
object SelectionResizeTransform {
    const val MIN_SCALE: Float = 0.25f
    const val MAX_SCALE: Float = 4.0f
    const val DEFAULT_MIN_WIDTH: Float = 48f
    const val DEFAULT_MIN_HEIGHT: Float = 28f

    fun computeResize(
        initialBounds: WorldBounds,
        corner: ResizeCorner,
        dragDeltaLocalX: Float,
        dragDeltaLocalY: Float,
        minWidth: Float = DEFAULT_MIN_WIDTH,
        minHeight: Float = DEFAULT_MIN_HEIGHT,
        pageWidth: Float = DocumentLayout.PAGE_WIDTH_WORLD,
        pageHeight: Float = DocumentLayout.PAGE_HEIGHT_WORLD,
    ): ResizePreviewTransform {
        val w = initialBounds.width.coerceAtLeast(1f)
        val h = initialBounds.height.coerceAtLeast(1f)

        val anchorX: Float
        val anchorY: Float
        val initCornerX: Float
        val initCornerY: Float
        when (corner) {
            ResizeCorner.TOP_LEFT -> {
                anchorX = initialBounds.right
                anchorY = initialBounds.bottom
                initCornerX = initialBounds.left
                initCornerY = initialBounds.top
            }
            ResizeCorner.TOP_RIGHT -> {
                anchorX = initialBounds.left
                anchorY = initialBounds.bottom
                initCornerX = initialBounds.right
                initCornerY = initialBounds.top
            }
            ResizeCorner.BOTTOM_LEFT -> {
                anchorX = initialBounds.right
                anchorY = initialBounds.top
                initCornerX = initialBounds.left
                initCornerY = initialBounds.bottom
            }
            ResizeCorner.BOTTOM_RIGHT -> {
                anchorX = initialBounds.left
                anchorY = initialBounds.top
                initCornerX = initialBounds.right
                initCornerY = initialBounds.bottom
            }
        }

        val origVecX = initCornerX - anchorX
        val origVecY = initCornerY - anchorY
        val curVecX = (initCornerX + dragDeltaLocalX) - anchorX
        val curVecY = (initCornerY + dragDeltaLocalY) - anchorY

        val diagonalLengthSquared = origVecX * origVecX + origVecY * origVecY
        val rawScale = if (diagonalLengthSquared > 1e-4f) {
            (curVecX * origVecX + curVecY * origVecY) / diagonalLengthSquared
        } else {
            1f
        }

        // Compute minimum scale that respects both MIN_SCALE and minimum box dimensions
        val minScaleForSize = max(minWidth / w, minHeight / h)
        val effectiveMinScale = min(1f, max(MIN_SCALE, minScaleForSize))

        // Compute maximum scale so resized box stays within the page sheet
        val maxScaleX = if (origVecX < 0f) {
            anchorX / w
        } else {
            (pageWidth - anchorX) / w
        }
        val maxScaleY = if (origVecY < 0f) {
            anchorY / h
        } else {
            (pageHeight - anchorY) / h
        }
        val pageMaxScale = max(1f, min(maxScaleX, maxScaleY))
        val effectiveMaxScale = min(MAX_SCALE, pageMaxScale).coerceAtLeast(effectiveMinScale)

        val scale = rawScale.coerceIn(effectiveMinScale, effectiveMaxScale)
        val resizedBounds = WorldBounds(
            left = anchorX + (initialBounds.left - anchorX) * scale,
            top = anchorY + (initialBounds.top - anchorY) * scale,
            right = anchorX + (initialBounds.right - anchorX) * scale,
            bottom = anchorY + (initialBounds.bottom - anchorY) * scale,
        )
        return ResizePreviewTransform(
            anchorX = anchorX,
            anchorY = anchorY,
            scale = scale,
            resizedBounds = resizedBounds,
        )
    }
}
