package com.example.mynotes.engine.shape

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import com.example.mynotes.engine.ink.DocumentLayout
import kotlin.math.ceil
import kotlin.math.hypot

/**
 * Converts a [RecognizedShape] into a genuine Jetpack Ink [Stroke] using the active [Brush],
 * preserving exact color, thickness, opacity, and brush family so recognized shapes work natively
 * with Undo/Redo, Whole & Precision Eraser, Lasso select/move/recolor, InkFileStorage, and thumbnails.
 */
object ShapeStrokeBuilder {

    private const val EDGE_SAMPLE_STEP_WORLD = 12f
    private const val MIN_EDGE_SEGMENTS = 2
    private const val MAX_EDGE_SEGMENTS = 48
    private const val TIME_STEP_MILLIS = 8L
    private const val DEFAULT_PRESSURE = 0.5f
    private const val PAGE_MARGIN_EPSILON = 1f

    /**
     * Resamples [shape]'s geometric outline into a dense, evenly spaced list of page-local [Offset]s.
     * Kept pure-Kotlin so unit tests can validate point generation without loading Jetpack Ink JNI.
     */
    fun resampleOutlineForStroke(
        shape: RecognizedShape,
        clampToPageBounds: Boolean = true,
    ): List<Offset> {
        val rawOutline = shape.outlinePoints
        if (rawOutline.size < 2) return emptyList()

        val outline = if (clampToPageBounds) {
            rawOutline.map(::clampToPage)
        } else {
            rawOutline
        }

        // Circle/Ellipse outline is already smoothly sampled around 360° (73 points)
        if (shape is RecognizedShape.CircleOrEllipse) {
            return outline
        }

        val sampled = ArrayList<Offset>(outline.size * 8)
        sampled.add(outline.first())

        for (i in 0 until outline.lastIndex) {
            val a = outline[i]
            val b = outline[i + 1]
            val edgeLen = hypot(b.x - a.x, b.y - a.y)
            if (edgeLen < 0.5f) continue

            val segments = ceil(edgeLen / EDGE_SAMPLE_STEP_WORLD)
                .toInt()
                .coerceIn(MIN_EDGE_SEGMENTS, MAX_EDGE_SEGMENTS)

            for (s in 1..segments) {
                val t = s.toFloat() / segments
                sampled.add(
                    Offset(
                        x = a.x + (b.x - a.x) * t,
                        y = a.y + (b.y - a.y) * t,
                    ),
                )
            }
        }
        return sampled
    }

    /**
     * Builds a Jetpack Ink [Stroke] from [shape] using the active [brush].
     * Returns `null` if the resampled outline has fewer than 2 points.
     */
    fun buildStroke(
        shape: RecognizedShape,
        brush: Brush,
        clampToPageBounds: Boolean = true,
    ): Stroke? {
        val points = resampleOutlineForStroke(shape, clampToPageBounds = clampToPageBounds)
        if (points.size < 2) return null

        val batch = MutableStrokeInputBatch()
        var elapsedMs = 0L
        var prevX = Float.NaN
        var prevY = Float.NaN

        for (i in points.indices) {
            val pt = points[i]
            val isClosingEnd = i == points.lastIndex
            if (!isClosingEnd && !prevX.isNaN() && hypot(pt.x - prevX, pt.y - prevY) < 0.25f) {
                continue
            }
            batch.add(
                type = InputToolType.STYLUS,
                x = pt.x,
                y = pt.y,
                elapsedTimeMillis = elapsedMs,
                pressure = DEFAULT_PRESSURE,
            )
            prevX = pt.x
            prevY = pt.y
            elapsedMs += TIME_STEP_MILLIS
        }

        if (batch.isEmpty()) return null
        return Stroke(brush = brush, inputs = batch.toImmutable())
    }

    private fun clampToPage(pt: Offset): Offset = Offset(
        x = pt.x.coerceIn(PAGE_MARGIN_EPSILON, DocumentLayout.PAGE_WIDTH_WORLD - PAGE_MARGIN_EPSILON),
        y = pt.y.coerceIn(PAGE_MARGIN_EPSILON, DocumentLayout.PAGE_HEIGHT_WORLD - PAGE_MARGIN_EPSILON),
    )
}
