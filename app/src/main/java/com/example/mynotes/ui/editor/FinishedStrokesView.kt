package com.example.mynotes.ui.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.view.View
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke

/**
 * Layer 2 View rendering committed ("dry") [Stroke] objects via Jetpack Ink's
 * [CanvasStrokeRenderer], synchronized to the active 2D zoom/pan [worldToViewMatrix].
 */
class FinishedStrokesView(context: Context) : View(context) {
    private val strokeRenderer: CanvasStrokeRenderer = CanvasStrokeRenderer.create()
    private val worldToViewMatrix = Matrix()

    private var committedStrokes: List<Stroke> = emptyList()
    private val pendingJustFinished = mutableListOf<Stroke>()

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

    fun setStrokes(strokes: List<Stroke>) {
        committedStrokes = strokes
        pendingJustFinished.clear()
        invalidate()
    }

    /**
     * Bridges the single frame between `InProgressStrokesView.removeFinishedStrokes` and
     * ViewModel state emission so completed strokes never flicker.
     */
    fun addPendingFinishedStrokes(strokes: List<Stroke>) {
        if (strokes.isEmpty()) return
        pendingJustFinished.addAll(strokes)
        invalidate()
    }

    fun setWorldToViewTransform(scale: Float, offsetX: Float, offsetY: Float) {
        worldToViewMatrix.reset()
        worldToViewMatrix.setScale(scale, scale)
        worldToViewMatrix.postTranslate(offsetX, offsetY)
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
        for (stroke in committedStrokes) {
            strokeRenderer.draw(canvas, stroke, worldToViewMatrix)
        }
        for (stroke in pendingJustFinished) {
            strokeRenderer.draw(canvas, stroke, worldToViewMatrix)
        }
        if (showEraserCursor) {
            canvas.drawCircle(eraserCursorX, eraserCursorY, eraserCursorRadiusPx, eraserFillPaint)
            canvas.drawCircle(eraserCursorX, eraserCursorY, eraserCursorRadiusPx, eraserRingPaint)
        }
    }
}
