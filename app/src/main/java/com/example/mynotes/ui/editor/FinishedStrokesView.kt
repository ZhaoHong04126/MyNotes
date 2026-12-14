package com.example.mynotes.ui.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint

/**
 * Layer 2 View rendering committed ("dry") [Stroke] objects via Jetpack Ink's
 * [CanvasStrokeRenderer], synchronized to the active 2D zoom/pan [worldToViewMatrix],
 * plus live eraser cursor, dashed Lasso polygon path, and selection bounding box highlight.
 */
class FinishedStrokesView(context: Context) : View(context) {
    private val strokeRenderer: CanvasStrokeRenderer = CanvasStrokeRenderer.create()
    private val worldToViewMatrix = Matrix()
    private val translatedMatrix = Matrix()

    private var committedStrokes: List<Stroke> = emptyList()
    private val pendingJustFinished = mutableListOf<Stroke>()

    // Lasso polygon & selection highlight state
    private var activeLassoPolygonWorld: List<WorldPoint> = emptyList()
    private var selectedStrokeIndices: Set<Int> = emptySet()
    private var selectionBoundsWorld: WorldBounds? = null
    private var selectionDragOffsetWorldX: Float = 0f
    private var selectionDragOffsetWorldY: Float = 0f

    private val lassoPath = Path()
    private val selectionRectF = RectF()
    private val tempPoint = FloatArray(2)

    private var showEraserCursor = false
    private var eraserCursorX = 0f
    private var eraserCursorY = 0f
    private var eraserCursorRadiusPx = 18f

    private val eraserFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x26D32F2F
        style = Paint.Style.FILL
    }
    private val eraserRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xBBD32F2F.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }

    private val lassoStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0288D1.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val lassoFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1A00ACC1
        style = Paint.Style.FILL
    }

    private val selectionBoxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x160288D1
        style = Paint.Style.FILL
    }
    private val selectionBoxBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF0288D1.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
    }

    fun setStrokes(strokes: List<Stroke>) {
        committedStrokes = strokes
        pendingJustFinished.clear()
        invalidate()
    }

    fun addPendingFinishedStrokes(strokes: List<Stroke>) {
        if (strokes.isEmpty()) return
        pendingJustFinished.addAll(strokes)
        invalidate()
    }

    fun setWorldToViewTransform(viewport: CanvasViewportTransform) {
        viewport.populateWorldToViewMatrix(worldToViewMatrix)
        invalidate()
    }

    fun updateSelectionState(
        selectedIndices: Set<Int>,
        selectionBounds: WorldBounds?,
    ) {
        selectedStrokeIndices = selectedIndices
        selectionBoundsWorld = selectionBounds
        invalidate()
    }

    fun updateActiveLassoPolygon(pointsWorld: List<WorldPoint>) {
        activeLassoPolygonWorld = pointsWorld
        invalidate()
    }

    fun updateSelectionDragOffset(dxWorld: Float, dyWorld: Float) {
        selectionDragOffsetWorldX = dxWorld
        selectionDragOffsetWorldY = dyWorld
        invalidate()
    }

    fun updateEraserCursor(visible: Boolean, viewX: Float = 0f, viewY: Float = 0f, radiusViewPx: Float = 18f) {
        showEraserCursor = visible
        eraserCursorX = viewX
        eraserCursorY = viewY
        eraserCursorRadiusPx = radiusViewPx
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val hasSelectionDrag = selectionDragOffsetWorldX != 0f || selectionDragOffsetWorldY != 0f

        // CanvasStrokeRenderer.draw() expects the Canvas itself to already have the
        // world-to-view transform concatenated, while passing the same matrix as
        // strokeToScreenTransform for anti-aliasing / tessellation LOD.
        canvas.withMatrix(worldToViewMatrix) {
            for (index in committedStrokes.indices) {
                if (hasSelectionDrag && index in selectedStrokeIndices) continue
                strokeRenderer.draw(this, committedStrokes[index], worldToViewMatrix)
            }
            for (stroke in pendingJustFinished) {
                strokeRenderer.draw(this, stroke, worldToViewMatrix)
            }
        }

        if (hasSelectionDrag && selectedStrokeIndices.isNotEmpty()) {
            translatedMatrix.set(worldToViewMatrix)
            translatedMatrix.preTranslate(selectionDragOffsetWorldX, selectionDragOffsetWorldY)
            canvas.withMatrix(translatedMatrix) {
                for (index in selectedStrokeIndices) {
                    val stroke = committedStrokes.getOrNull(index) ?: continue
                    strokeRenderer.draw(this, stroke, translatedMatrix)
                }
            }
        }

        // Draw selection bounding box highlight if strokes are selected
        selectionBoundsWorld?.let { bounds ->
            val shifted = if (hasSelectionDrag) {
                bounds.offset(selectionDragOffsetWorldX, selectionDragOffsetWorldY)
            } else {
                bounds
            }
            selectionRectF.set(shifted.left, shifted.top, shifted.right, shifted.bottom)
            worldToViewMatrix.mapRect(selectionRectF)
            val padPx = 8f
            selectionRectF.inset(-padPx, -padPx)
            canvas.drawRoundRect(selectionRectF, 12f, 12f, selectionBoxFillPaint)
            canvas.drawRoundRect(selectionRectF, 12f, 12f, selectionBoxBorderPaint)
        }

        // Draw active freehand dashed cyan lasso loop
        if (activeLassoPolygonWorld.size >= 2) {
            lassoPath.reset()
            for (i in activeLassoPolygonWorld.indices) {
                val p = activeLassoPolygonWorld[i]
                tempPoint[0] = p.x
                tempPoint[1] = p.y
                worldToViewMatrix.mapPoints(tempPoint)
                if (i == 0) {
                    lassoPath.moveTo(tempPoint[0], tempPoint[1])
                } else {
                    lassoPath.lineTo(tempPoint[0], tempPoint[1])
                }
            }
            canvas.drawPath(lassoPath, lassoFillPaint)
            canvas.drawPath(lassoPath, lassoStrokePaint)
        }

        if (showEraserCursor) {
            canvas.drawCircle(eraserCursorX, eraserCursorY, eraserCursorRadiusPx, eraserFillPaint)
            canvas.drawCircle(eraserCursorX, eraserCursorY, eraserCursorRadiusPx, eraserRingPaint)
        }
    }
}
