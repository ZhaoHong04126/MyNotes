package com.example.mynotes.engine.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import androidx.core.graphics.withMatrix
import androidx.ink.brush.Brush
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Normalized output dimensions and scale transform computed for OCR bitmap rasterization.
 */
data class RasterizedBitmapLayout(
    val bitmapWidth: Int,
    val bitmapHeight: Int,
    val scale: Float,
    val paddingPx: Float,
)

/**
 * Renders selected vector `androidx.ink.strokes.Stroke` objects onto a clean, high-contrast
 * black-on-white off-screen [Bitmap] tailored for offline Pix2Text Math OCR inference.
 */
object StrokeBitmapRenderer {
    const val DEFAULT_PADDING_PX = 24f
    const val MIN_OUTPUT_HEIGHT_PX = 128
    const val MAX_OUTPUT_HEIGHT_PX = 256
    const val TARGET_OUTPUT_HEIGHT_PX = 192
    const val MAX_OUTPUT_WIDTH_PX = 1024

    /**
     * Renders ONLY [selectedStrokes] onto an `ARGB_8888` [Bitmap]:
     * - Computes the tight union [RectF] bounding box of [selectedStrokes]
     * - Adds a generous `24px` white margin on all sides
     * - Scales proportionally so output height falls cleanly within `[128px, 256px]`
     * - Forces all strokes to solid `Color.BLACK` over solid `Color.WHITE` regardless of ink color
     *
     * Returns `null` if [selectedStrokes] is empty or has no measurable bounds.
     */
    fun renderToOcrBitmap(
        selectedStrokes: List<Stroke>,
        paddingPx: Float = DEFAULT_PADDING_PX,
    ): Bitmap? {
        if (selectedStrokes.isEmpty()) return null

        val bounds = computeUnionRectF(selectedStrokes) ?: return null
        val contentWidth = bounds.width().coerceAtLeast(1f)
        val contentHeight = bounds.height().coerceAtLeast(1f)

        val layout = computeOutputLayout(
            contentWidth = contentWidth,
            contentHeight = contentHeight,
            paddingPx = paddingPx,
        )

        val bitmap = Bitmap.createBitmap(
            layout.bitmapWidth,
            layout.bitmapHeight,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val strokeToBitmapMatrix = Matrix().apply {
            setTranslate(-bounds.left, -bounds.top)
            postScale(layout.scale, layout.scale)
            postTranslate(layout.paddingPx, layout.paddingPx)
        }

        val renderer = CanvasStrokeRenderer.create()
        canvas.withMatrix(strokeToBitmapMatrix) {
            for (stroke in selectedStrokes) {
                val highContrastBrush = Brush.createWithColorIntArgb(
                    family = stroke.brush.family,
                    colorIntArgb = Color.BLACK,
                    size = stroke.brush.size,
                    epsilon = stroke.brush.epsilon,
                )
                val blackStroke = Stroke(brush = highContrastBrush, inputs = stroke.inputs)
                renderer.draw(this, blackStroke, strokeToBitmapMatrix)
            }
        }

        return bitmap
    }

    /**
     * Computes the tight union [RectF] of [strokes] in world coordinates.
     */
    fun computeUnionRectF(strokes: List<Stroke>): RectF? {
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var any = false

        for (stroke in strokes) {
            val box = stroke.shape.computeBoundingBox() ?: continue
            minX = min(minX, box.xMin)
            minY = min(minY, box.yMin)
            maxX = max(maxX, box.xMax)
            maxY = max(maxY, box.yMax)
            any = true
        }
        return if (any) RectF(minX, minY, maxX, maxY) else null
    }

    /**
     * Pure-Kotlin aspect-ratio-preserving layout calculation normalizing height into `[128, 256]`.
     */
    fun computeOutputLayout(
        contentWidth: Float,
        contentHeight: Float,
        paddingPx: Float = DEFAULT_PADDING_PX,
    ): RasterizedBitmapLayout {
        val safeW = contentWidth.coerceAtLeast(1f)
        val safeH = contentHeight.coerceAtLeast(1f)
        val totalPad = paddingPx * 2f

        // Normalize target inner content height so final bitmap height sits comfortably in [128, 256]
        val desiredHeight = (safeH + totalPad)
            .coerceIn(MIN_OUTPUT_HEIGHT_PX.toFloat(), MAX_OUTPUT_HEIGHT_PX.toFloat())
        val targetInnerHeight = (desiredHeight - totalPad).coerceAtLeast(32f)
        var scale = targetInnerHeight / safeH

        // Prevent excessively wide expressions from creating huge bitmaps
        val maxInnerWidth = (MAX_OUTPUT_WIDTH_PX - totalPad).coerceAtLeast(64f)
        if (safeW * scale > maxInnerWidth) {
            scale = maxInnerWidth / safeW
        }

        val finalWidth = (safeW * scale + totalPad).roundToInt().coerceAtLeast(MIN_OUTPUT_HEIGHT_PX / 2)
        val finalHeight = (safeH * scale + totalPad).roundToInt().coerceIn(MIN_OUTPUT_HEIGHT_PX, MAX_OUTPUT_HEIGHT_PX)

        return RasterizedBitmapLayout(
            bitmapWidth = finalWidth,
            bitmapHeight = finalHeight,
            scale = scale,
            paddingPx = paddingPx,
        )
    }
}
