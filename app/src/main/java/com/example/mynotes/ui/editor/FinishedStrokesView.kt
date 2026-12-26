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
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.ResizePreviewTransform
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint

/**
 * Layer 2 View rendering committed ("dry") [Stroke] objects for all visible pages in the
 * continuous vertical multipage document canvas via [CanvasStrokeRenderer], synchronized with
 * the single [CanvasViewportTransform], plus live eraser cursor, dashed Lasso loop, and
 * selection bounding box highlight.
 */
class FinishedStrokesView(context: Context) : View(context) {
    private val strokeRenderer: CanvasStrokeRenderer = CanvasStrokeRenderer.create()
    private val pageToViewMatrix = Matrix()
    private val translatedMatrix = Matrix()

    private var viewport: CanvasViewportTransform = CanvasViewportTransform()
    private var pages: List<NotePage> = emptyList()
    private var strokesByPageId: Map<String, List<Stroke>> = emptyMap()

    // Single-frame bridge between wet ink removal and ViewModel state update
    private var pendingPageId: String? = null
    private val pendingJustFinished = mutableListOf<Stroke>()

    // Live straight-line highlighter preview stroke (page-local coordinates)
    private var straightPreviewPageIndex: Int = -1
    private var straightPreviewStroke: Stroke? = null

    // Lasso polygon & selection highlight state (in page-local coordinates)
    private var activeLassoPageIndex: Int = -1
    private var activeLassoPolygonLocal: List<WorldPoint> = emptyList()
    private var selectionPageId: String? = null
    private var selectedStrokeIndices: Set<Int> = emptySet()
    private var selectionBoundsLocal: WorldBounds? = null
    private var selectionDragOffsetLocalX: Float = 0f
    private var selectionDragOffsetLocalY: Float = 0f
    private var selectionResizePreview: ResizePreviewTransform? = null

    // Attached ink transform state while dragging/resizing a selected ElementBlock (sticky note / diagram)
    private var movingElementPageId: String? = null
    private var movingElementStrokeIndices: Set<Int> = emptySet()
    private var movingElementDragOffsetLocalX: Float = 0f
    private var movingElementDragOffsetLocalY: Float = 0f
    private var movingElementResizePreview: ResizePreviewTransform? = null

    // AI Tutor "Show on page" transient red highlight box (page-local coordinates)
    private var highlightPageId: String? = null
    private var highlightBoundsLocal: WorldBounds? = null
    private var highlightAlpha: Float = 0f

    private val lassoPath = Path()
    private val selectionRectF = RectF()
    private val tempPoint = FloatArray(2)

    private var showEraserCursor = false
    private var eraserCursorX = 0f
    private var eraserCursorY = 0f
    private var eraserCursorRadiusPx = 18f

    private val eraserFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x1F5F6368
        style = Paint.Style.FILL
    }
    private val eraserRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x995F6368.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.25f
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

    private val tutorHighlightFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x38E53935
        style = Paint.Style.FILL
    }
    private val tutorHighlightBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xDDE53935.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    fun setDocumentState(
        pages: List<NotePage>,
        strokesByPageId: Map<String, List<Stroke>>,
        viewport: CanvasViewportTransform,
        selectionPageId: String?,
        selectedIndices: Set<Int>,
        selectionBoundsLocal: WorldBounds?,
    ) {
        this.pages = pages
        this.strokesByPageId = strokesByPageId
        this.viewport = viewport
        this.selectionPageId = selectionPageId
        this.selectedStrokeIndices = selectedIndices
        this.selectionBoundsLocal = selectionBoundsLocal
        pendingJustFinished.clear()
        pendingPageId = null
        invalidate()
    }

    fun addPendingFinishedStrokes(pageId: String, strokes: List<Stroke>) {
        if (strokes.isEmpty()) return
        if (pendingPageId != pageId) {
            pendingJustFinished.clear()
            pendingPageId = pageId
        }
        pendingJustFinished.addAll(strokes)
        invalidate()
    }

    fun updateActiveLassoPolygon(pageIndex: Int, pointsLocal: List<WorldPoint>) {
        activeLassoPageIndex = pageIndex
        activeLassoPolygonLocal = pointsLocal
        invalidate()
    }

    fun updateSelectionDragOffset(dxLocal: Float, dyLocal: Float) {
        selectionDragOffsetLocalX = dxLocal
        selectionDragOffsetLocalY = dyLocal
        invalidate()
    }

    fun updateSelectionResizePreview(preview: ResizePreviewTransform?) {
        if (selectionResizePreview != preview) {
            selectionResizePreview = preview
            invalidate()
        }
    }

    fun updateMovingElementTransform(
        pageId: String?,
        strokeIndices: Set<Int>,
        dragOffsetLocalX: Float,
        dragOffsetLocalY: Float,
        resizePreview: ResizePreviewTransform?,
    ) {
        if (movingElementPageId != pageId ||
            movingElementStrokeIndices != strokeIndices ||
            movingElementDragOffsetLocalX != dragOffsetLocalX ||
            movingElementDragOffsetLocalY != dragOffsetLocalY ||
            movingElementResizePreview != resizePreview
        ) {
            movingElementPageId = pageId
            movingElementStrokeIndices = strokeIndices
            movingElementDragOffsetLocalX = dragOffsetLocalX
            movingElementDragOffsetLocalY = dragOffsetLocalY
            movingElementResizePreview = resizePreview
            invalidate()
        }
    }

    fun updateEraserCursor(visible: Boolean, viewX: Float = 0f, viewY: Float = 0f, radiusViewPx: Float = 18f) {
        showEraserCursor = visible
        eraserCursorX = viewX
        eraserCursorY = viewY
        eraserCursorRadiusPx = radiusViewPx
        invalidate()
    }

    fun updateStraightLinePreview(pageIndex: Int, previewStroke: Stroke?) {
        straightPreviewPageIndex = pageIndex
        straightPreviewStroke = previewStroke
        invalidate()
    }

    fun updateTutorHighlight(pageId: String?, boundsLocal: WorldBounds?, alpha: Float) {
        val clamped = alpha.coerceIn(0f, 1f)
        if (highlightPageId != pageId || highlightBoundsLocal != boundsLocal || highlightAlpha != clamped) {
            highlightPageId = pageId
            highlightBoundsLocal = boundsLocal
            highlightAlpha = clamped
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (pages.isEmpty()) return

        val visibleRange = DocumentLayout.visiblePageRange(
            viewport = viewport,
            viewportHeightPx = height.toFloat(),
            pageCount = pages.size,
            prefetchMarginPages = 0,
        )

        val hasSelectionDrag = selectionDragOffsetLocalX != 0f || selectionDragOffsetLocalY != 0f

        for (pageIndex in visibleRange) {
            val page = pages.getOrNull(pageIndex) ?: continue
            val pageTopLeft = viewport.worldToScreen(0f, DocumentLayout.pageTopWorld(pageIndex))

            pageToViewMatrix.reset()
            pageToViewMatrix.setScale(viewport.scale, viewport.scale)
            pageToViewMatrix.postTranslate(pageTopLeft.x, pageTopLeft.y)

            val pageStrokes = strokesByPageId[page.id].orEmpty()
            val isSelectedPage = page.id == selectionPageId
            val activeResize = if (isSelectedPage) selectionResizePreview else null
            val hasSelectionTransform = hasSelectionDrag || activeResize != null

            val isMovingElementPage = page.id == movingElementPageId && movingElementStrokeIndices.isNotEmpty()
            val hasElementDrag = movingElementDragOffsetLocalX != 0f || movingElementDragOffsetLocalY != 0f
            val activeElementResize = if (isMovingElementPage) movingElementResizePreview else null
            val hasElementTransform = isMovingElementPage && (hasElementDrag || activeElementResize != null)

            // Draw non-dragged strokes strictly clipped to this page sheet's world bounds
            canvas.withMatrix(pageToViewMatrix) {
                clipRect(0f, 0f, DocumentLayout.PAGE_WIDTH_WORLD, DocumentLayout.PAGE_HEIGHT_WORLD)
                for (index in pageStrokes.indices) {
                    if (isSelectedPage && hasSelectionTransform && index in selectedStrokeIndices) continue
                    if (hasElementTransform && index in movingElementStrokeIndices) continue
                    strokeRenderer.draw(this, pageStrokes[index], pageToViewMatrix)
                }
                if (pendingPageId == page.id) {
                    for (stroke in pendingJustFinished) {
                        strokeRenderer.draw(this, stroke, pageToViewMatrix)
                    }
                }
                if (pageIndex == straightPreviewPageIndex) {
                    straightPreviewStroke?.let { preview ->
                        strokeRenderer.draw(this, preview, pageToViewMatrix)
                    }
                }
            }

            // Draw dragged or corner-resized selected strokes smoothly transformed, still clipped to this page sheet
            if (isSelectedPage && hasSelectionTransform && selectedStrokeIndices.isNotEmpty()) {
                translatedMatrix.set(pageToViewMatrix)
                if (activeResize != null) {
                    translatedMatrix.preScale(
                        activeResize.scale,
                        activeResize.scale,
                        activeResize.anchorX,
                        activeResize.anchorY,
                    )
                } else {
                    translatedMatrix.preTranslate(selectionDragOffsetLocalX, selectionDragOffsetLocalY)
                }
                canvas.withMatrix(pageToViewMatrix) {
                    clipRect(0f, 0f, DocumentLayout.PAGE_WIDTH_WORLD, DocumentLayout.PAGE_HEIGHT_WORLD)
                    if (activeResize != null) {
                        scale(
                            activeResize.scale,
                            activeResize.scale,
                            activeResize.anchorX,
                            activeResize.anchorY,
                        )
                    } else {
                        translate(selectionDragOffsetLocalX, selectionDragOffsetLocalY)
                    }
                    for (index in selectedStrokeIndices) {
                        val stroke = pageStrokes.getOrNull(index) ?: continue
                        strokeRenderer.draw(this, stroke, translatedMatrix)
                    }
                }
            }

            // Draw strokes attached to a moving/resizing sticky note or math diagram in lockstep
            if (hasElementTransform) {
                translatedMatrix.set(pageToViewMatrix)
                if (activeElementResize != null) {
                    translatedMatrix.preScale(
                        activeElementResize.scale,
                        activeElementResize.scale,
                        activeElementResize.anchorX,
                        activeElementResize.anchorY,
                    )
                } else {
                    translatedMatrix.preTranslate(movingElementDragOffsetLocalX, movingElementDragOffsetLocalY)
                }
                canvas.withMatrix(pageToViewMatrix) {
                    clipRect(0f, 0f, DocumentLayout.PAGE_WIDTH_WORLD, DocumentLayout.PAGE_HEIGHT_WORLD)
                    if (activeElementResize != null) {
                        scale(
                            activeElementResize.scale,
                            activeElementResize.scale,
                            activeElementResize.anchorX,
                            activeElementResize.anchorY,
                        )
                    } else {
                        translate(movingElementDragOffsetLocalX, movingElementDragOffsetLocalY)
                    }
                    for (index in movingElementStrokeIndices) {
                        val stroke = pageStrokes.getOrNull(index) ?: continue
                        strokeRenderer.draw(this, stroke, translatedMatrix)
                    }
                }
            }

            // Draw selection bounding box highlight for this page
            if (isSelectedPage) {
                selectionBoundsLocal?.let { bounds ->
                    val shifted = when {
                        activeResize != null -> activeResize.resizedBounds
                        hasSelectionDrag -> bounds.offset(selectionDragOffsetLocalX, selectionDragOffsetLocalY)
                        else -> bounds
                    }
                    selectionRectF.set(shifted.left, shifted.top, shifted.right, shifted.bottom)
                    pageToViewMatrix.mapRect(selectionRectF)
                    val padPx = 8f
                    selectionRectF.inset(-padPx, -padPx)
                    canvas.drawRoundRect(selectionRectF, 12f, 12f, selectionBoxFillPaint)
                    canvas.drawRoundRect(selectionRectF, 12f, 12f, selectionBoxBorderPaint)
                }
            }

            // Draw transient red AI Tutor "Show on page" highlight box with smooth fade-out
            if (page.id == highlightPageId && highlightAlpha > 0.01f) {
                highlightBoundsLocal?.let { bounds ->
                    selectionRectF.set(bounds.left, bounds.top, bounds.right, bounds.bottom)
                    pageToViewMatrix.mapRect(selectionRectF)
                    val padPx = 8f
                    selectionRectF.inset(-padPx, -padPx)
                    tutorHighlightFillPaint.alpha = (0x38 * highlightAlpha).toInt().coerceIn(0, 255)
                    tutorHighlightBorderPaint.alpha = (0xDD * highlightAlpha).toInt().coerceIn(0, 255)
                    canvas.drawRoundRect(selectionRectF, 12f, 12f, tutorHighlightFillPaint)
                    canvas.drawRoundRect(selectionRectF, 12f, 12f, tutorHighlightBorderPaint)
                }
            }

            // Draw active freehand dashed cyan lasso loop if on this page
            if (pageIndex == activeLassoPageIndex && activeLassoPolygonLocal.size >= 2) {
                lassoPath.reset()
                for (i in activeLassoPolygonLocal.indices) {
                    val p = activeLassoPolygonLocal[i]
                    tempPoint[0] = p.x
                    tempPoint[1] = p.y
                    pageToViewMatrix.mapPoints(tempPoint)
                    if (i == 0) {
                        lassoPath.moveTo(tempPoint[0], tempPoint[1])
                    } else {
                        lassoPath.lineTo(tempPoint[0], tempPoint[1])
                    }
                }
                canvas.drawPath(lassoPath, lassoFillPaint)
                canvas.drawPath(lassoPath, lassoStrokePaint)
            }
        }

        if (showEraserCursor) {
            canvas.drawCircle(eraserCursorX, eraserCursorY, eraserCursorRadiusPx, eraserFillPaint)
            canvas.drawCircle(eraserCursorX, eraserCursorY, eraserCursorRadiusPx, eraserRingPaint)
        }
    }
}
