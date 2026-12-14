package com.example.mynotes.ui.editor

import android.content.Context
import android.graphics.Matrix
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.StrokeWidthPreset
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import kotlin.math.floor
import kotlin.math.hypot

/**
 * 3-Layer Low-Latency Ink Canvas:
 * - Layer 1 (Background): Finger-only 2D pan & pinch-to-zoom container (`0.5x` .. `4.0x`) +
 *   vector page template (`BLANK`, `RULED`, `GRID`).
 * - Layer 2 (Dry Ink): [FinishedStrokesView] using `CanvasStrokeRenderer` synced to the zoom/pan matrix,
 *   plus dashed Lasso loop and selection bounding box highlight.
 * - Layer 3 (Wet Ink): `InProgressStrokesView` receiving ONLY `TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER`
 *   events (strict palm rejection) and supporting `BUTTON_STYLUS_PRIMARY` hold-to-erase.
 */
@Composable
fun InkCanvasContainer(
    pageId: String,
    pageTemplate: PageTemplate,
    strokes: List<Stroke>,
    selectedStrokeIndices: Set<Int>,
    selectionBoundsWorld: WorldBounds?,
    activeTool: ToolType,
    activeBrush: Brush,
    viewport: CanvasViewportTransform,
    onTransformGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onStrokesFinished: (List<Stroke>) -> Unit,
    onEraseDragStarted: () -> Unit,
    onEraseSegment: (startX: Float, startY: Float, endX: Float, endY: Float, radiusWorld: Float) -> Unit,
    onEraseDragEnded: () -> Unit,
    onTempEraserChanged: (Boolean) -> Unit,
    onLassoCompleted: (List<WorldPoint>) -> Unit,
    onClearSelection: () -> Unit,
    onMoveSelectedStrokes: (dxWorld: Float, dyWorld: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnTransform by rememberUpdatedState(onTransformGesture)
    val latestOnStrokesFinished by rememberUpdatedState(onStrokesFinished)
    val latestOnEraseStarted by rememberUpdatedState(onEraseDragStarted)
    val latestOnEraseSegment by rememberUpdatedState(onEraseSegment)
    val latestOnEraseEnded by rememberUpdatedState(onEraseDragEnded)
    val latestOnTempEraser by rememberUpdatedState(onTempEraserChanged)
    val latestOnLassoCompleted by rememberUpdatedState(onLassoCompleted)
    val latestOnClearSelection by rememberUpdatedState(onClearSelection)
    val latestOnMoveSelected by rememberUpdatedState(onMoveSelectedStrokes)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFFAF9F5))
            // Layer 1 Gesture Handler: strictly processes PointerType.Touch (finger) for 2D pan/zoom.
            .pointerInput(Unit) {
                awaitEachGesture {
                    while (true) {
                        val event = awaitPointerEvent()
                        val touchChanges = event.changes.filter { it.type == PointerType.Touch }
                        if (touchChanges.isEmpty()) {
                            if (event.changes.none { it.pressed }) break
                            continue
                        }

                        val hasStylus = event.changes.any {
                            it.type == PointerType.Stylus || it.type == PointerType.Eraser
                        }
                        if (hasStylus) {
                            continue
                        }

                        val pressedTouches = touchChanges.filter { it.pressed }
                        if (pressedTouches.isEmpty()) break

                        val zoom = if (pressedTouches.size >= 2) event.calculateZoom() else 1f
                        val pan = event.calculatePan()
                        val centroid = if (pressedTouches.size >= 2) {
                            event.calculateCentroid(useCurrent = true)
                        } else {
                            Offset.Zero
                        }

                        if (zoom != 1f || pan != Offset.Zero) {
                            latestOnTransform(centroid, pan, zoom)
                            touchChanges.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        PageTemplateBackground(
            template = pageTemplate,
            viewport = viewport,
            modifier = Modifier.fillMaxSize(),
        )

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                InkCanvasHostView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    onStrokesFinishedCallback = { newlyFinished ->
                        latestOnStrokesFinished(newlyFinished)
                    }
                    onEraseStartCallback = { latestOnEraseStarted() }
                    onEraseSegmentCallback = { sx, sy, ex, ey, r ->
                        latestOnEraseSegment(sx, sy, ex, ey, r)
                    }
                    onEraseEndCallback = { latestOnEraseEnded() }
                    onTempEraserChangedCallback = { active -> latestOnTempEraser(active) }
                    onLassoCompletedCallback = { polygon -> latestOnLassoCompleted(polygon) }
                    onClearSelectionCallback = { latestOnClearSelection() }
                    onMoveSelectedStrokesCallback = { dx, dy -> latestOnMoveSelected(dx, dy) }
                }
            },
            update = { hostView ->
                hostView.updateState(
                    pageId = pageId,
                    strokes = strokes,
                    selectedStrokeIndices = selectedStrokeIndices,
                    selectionBoundsWorld = selectionBoundsWorld,
                    selectedTool = activeTool,
                    brush = activeBrush,
                    viewport = viewport,
                )
            },
        )
    }
}

@Composable
private fun PageTemplateBackground(
    template: PageTemplate,
    viewport: CanvasViewportTransform,
    modifier: Modifier = Modifier,
) {
    val zoomScale = viewport.scale
    val panOffset = viewport.offset

    Canvas(modifier = modifier) {
        when (template) {
            PageTemplate.BLANK, PageTemplate.PDF -> Unit

            PageTemplate.RULED -> {
                val lineSpacingWorld = 56f
                val spacingPx = lineSpacingWorld * zoomScale
                if (spacingPx >= 8f) {
                    val lineStroke = (1.25f * zoomScale).coerceIn(1f, 3f)
                    val ruledLineColor = Color(0xFFD0DCEB)

                    val firstRow = floor(-panOffset.y / spacingPx).toInt()
                    val lastRow = floor((size.height - panOffset.y) / spacingPx).toInt()
                    for (row in firstRow..lastRow) {
                        val y = row * spacingPx + panOffset.y
                        drawLine(
                            color = ruledLineColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = lineStroke,
                        )
                    }

                    val marginX = viewport.worldToScreen(128f, 0f).x
                    if (marginX in 0f..size.width) {
                        drawLine(
                            color = Color(0xFFE7B9B9),
                            start = Offset(marginX, 0f),
                            end = Offset(marginX, size.height),
                            strokeWidth = (1.6f * zoomScale).coerceIn(1f, 3.5f),
                        )
                    }
                }
            }

            PageTemplate.GRID -> {
                val cellWorld = 40f
                val spacingPx = cellWorld * zoomScale
                if (spacingPx >= 8f) {
                    val minorStroke = (1.0f * zoomScale).coerceIn(0.8f, 2.2f)
                    val majorStroke = (1.5f * zoomScale).coerceIn(1.2f, 3.0f)
                    val minorColor = Color(0xFFE1DFD6)
                    val majorColor = Color(0xFFCBC8BC)

                    val firstWorldCol = floor(-panOffset.x / spacingPx).toInt()
                    val lastWorldCol = floor((size.width - panOffset.x) / spacingPx).toInt()
                    for (col in firstWorldCol..lastWorldCol) {
                        val x = col * spacingPx + panOffset.x
                        val isMajor = col % 5 == 0
                        drawLine(
                            color = if (isMajor) majorColor else minorColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = if (isMajor) majorStroke else minorStroke,
                        )
                    }

                    val firstWorldRow = floor(-panOffset.y / spacingPx).toInt()
                    val lastWorldRow = floor((size.height - panOffset.y) / spacingPx).toInt()
                    for (row in firstWorldRow..lastWorldRow) {
                        val y = row * spacingPx + panOffset.y
                        val isMajor = row % 5 == 0
                        drawLine(
                            color = if (isMajor) majorColor else minorColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = if (isMajor) majorStroke else minorStroke,
                        )
                    }
                }
            }
        }
    }
}

private enum class ActiveStylusGesture {
    NONE,
    DRAWING,
    ERASING,
    LASSO_DRAWING,
    SELECTION_DRAGGING,
}

/**
 * Native View host stacking [FinishedStrokesView] (Layer 2) directly beneath
 * [InProgressStrokesView] (Layer 3), enforcing strict S Pen palm rejection, side-button erasing,
 * and Lasso polygon selection + drag-to-move.
 */
internal class InkCanvasHostView(context: Context) : FrameLayout(context) {
    private val finishedStrokesView = FinishedStrokesView(context)
    private val inProgressStrokesView = InProgressStrokesView(context)

    private val identityMatrix = Matrix()
    private val viewToWorldMatrix = Matrix()

    private var boundPageId: String = ""
    private var currentViewport: CanvasViewportTransform = CanvasViewportTransform()
    private val currentZoomScale: Float get() = currentViewport.scale
    private var currentSelectedTool: ToolType = ToolType.PEN
    private var currentSelectionBoundsWorld: WorldBounds? = null
    private var currentBrush: Brush = InkToolManager.createBrush(
        toolType = ToolType.PEN,
        colorPreset = InkColorPreset.BLACK,
        widthPreset = StrokeWidthPreset.MEDIUM,
    )

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var activeStrokeId: InProgressStrokeId? = null
    private var activeGesture: ActiveStylusGesture = ActiveStylusGesture.NONE

    private var lastEraseWorldX: Float = 0f
    private var lastEraseWorldY: Float = 0f
    private var lastReportedTempEraser: Boolean = false

    private val lassoPointsWorld = ArrayList<WorldPoint>(64)
    private var selectionDragStartWorldX: Float = 0f
    private var selectionDragStartWorldY: Float = 0f
    private var selectionDragDeltaWorldX: Float = 0f
    private var selectionDragDeltaWorldY: Float = 0f

    var onStrokesFinishedCallback: ((List<Stroke>) -> Unit)? = null
    var onEraseStartCallback: (() -> Unit)? = null
    var onEraseSegmentCallback: ((Float, Float, Float, Float, Float) -> Unit)? = null
    var onEraseEndCallback: (() -> Unit)? = null
    var onTempEraserChangedCallback: ((Boolean) -> Unit)? = null
    var onLassoCompletedCallback: ((List<WorldPoint>) -> Unit)? = null
    var onClearSelectionCallback: (() -> Unit)? = null
    var onMoveSelectedStrokesCallback: ((Float, Float) -> Unit)? = null

    private val strokesFinishedListener = object : InProgressStrokesFinishedListener {
        override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
            if (strokes.isNotEmpty()) {
                val newlyFinished = strokes.values.toList()
                finishedStrokesView.addPendingFinishedStrokes(newlyFinished)
                onStrokesFinishedCallback?.invoke(newlyFinished)
                inProgressStrokesView.removeFinishedStrokes(strokes.keys)
            }
        }
    }

    init {
        addView(
            finishedStrokesView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            inProgressStrokesView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        inProgressStrokesView.addFinishedStrokesListener(strokesFinishedListener)
        inProgressStrokesView.eagerInit()
    }

    fun updateState(
        pageId: String,
        strokes: List<Stroke>,
        selectedStrokeIndices: Set<Int>,
        selectionBoundsWorld: WorldBounds?,
        selectedTool: ToolType,
        brush: Brush,
        viewport: CanvasViewportTransform,
    ) {
        if (boundPageId != pageId) {
            boundPageId = pageId
            resetGestureState()
            inProgressStrokesView.cancelUnfinishedStrokes()
            finishedStrokesView.updateEraserCursor(visible = false)
            finishedStrokesView.updateActiveLassoPolygon(emptyList())
            finishedStrokesView.updateSelectionDragOffset(0f, 0f)
        }

        currentSelectedTool = selectedTool
        currentBrush = brush
        currentViewport = viewport
        currentSelectionBoundsWorld = selectionBoundsWorld

        viewport.populateViewToWorldMatrix(viewToWorldMatrix)
        finishedStrokesView.setWorldToViewTransform(viewport)
        finishedStrokesView.setStrokes(strokes)
        finishedStrokesView.updateSelectionState(selectedStrokeIndices, selectionBoundsWorld)
    }

    override fun onDetachedFromWindow() {
        inProgressStrokesView.removeFinishedStrokesListener(strokesFinishedListener)
        super.onDetachedFromWindow()
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (!isStylusOrEraser(event, 0)) {
            return super.onHoverEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER,
            MotionEvent.ACTION_HOVER_MOVE,
            -> {
                val hwEraser = isHardwareEraserActive(event, 0)
                reportTempEraser(hwEraser)
                val eraserVisible = hwEraser || currentSelectedTool == ToolType.ERASER
                finishedStrokesView.updateEraserCursor(
                    visible = eraserVisible,
                    viewX = event.x,
                    viewY = event.y,
                    radiusViewPx = InkToolManager.DEFAULT_ERASER_RADIUS_PX,
                )
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) {
                    reportTempEraser(false)
                    finishedStrokesView.updateEraserCursor(visible = false)
                }
            }
        }
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pointerIndex = event.actionIndex
                if (!isStylusOrEraser(event, pointerIndex)) {
                    return false
                }

                parent?.requestDisallowInterceptTouchEvent(true)
                requestUnbufferedDispatch(event)

                activePointerId = event.getPointerId(pointerIndex)
                val hwEraser = isHardwareEraserActive(event, pointerIndex)
                reportTempEraser(hwEraser)

                val viewX = event.getX(pointerIndex)
                val viewY = event.getY(pointerIndex)

                when {
                    hwEraser || currentSelectedTool == ToolType.ERASER -> {
                        if (currentSelectionBoundsWorld != null) {
                            onClearSelectionCallback?.invoke()
                        }
                        beginErasingAt(viewX, viewY)
                    }

                    currentSelectedTool == ToolType.LASSO -> {
                        val (worldX, worldY) = mapViewToWorld(viewX, viewY)
                        val bounds = currentSelectionBoundsWorld
                        val hitPaddingWorld = 18f / currentZoomScale
                        if (bounds != null && bounds.contains(worldX, worldY, padding = hitPaddingWorld)) {
                            activeGesture = ActiveStylusGesture.SELECTION_DRAGGING
                            selectionDragStartWorldX = worldX
                            selectionDragStartWorldY = worldY
                            selectionDragDeltaWorldX = 0f
                            selectionDragDeltaWorldY = 0f
                            finishedStrokesView.updateSelectionDragOffset(0f, 0f)
                        } else {
                            if (bounds != null) {
                                onClearSelectionCallback?.invoke()
                            }
                            activeGesture = ActiveStylusGesture.LASSO_DRAWING
                            lassoPointsWorld.clear()
                            lassoPointsWorld.add(WorldPoint(worldX, worldY))
                            finishedStrokesView.updateActiveLassoPolygon(lassoPointsWorld.toList())
                        }
                    }

                    else -> {
                        if (currentSelectionBoundsWorld != null) {
                            onClearSelectionCallback?.invoke()
                        }
                        activeGesture = ActiveStylusGesture.DRAWING
                        finishedStrokesView.updateEraserCursor(visible = false)
                        // Snapshot the view->world transform for this stroke so wet ink aligns 1:1
                        // with the S Pen tip and commits directly in Page World Coordinates.
                        val strokeMotionToWorld = Matrix(viewToWorldMatrix)
                        activeStrokeId = inProgressStrokesView.startStroke(
                            event = event,
                            pointerId = activePointerId,
                            brush = currentBrush,
                            motionEventToWorldTransform = strokeMotionToWorld,
                            strokeToWorldTransform = identityMatrix,
                        )
                    }
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                return activePointerId != MotionEvent.INVALID_POINTER_ID
            }

            MotionEvent.ACTION_MOVE -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                val pointerIndex = event.findPointerIndex(activePointerId)
                if (pointerIndex < 0) return false

                val hwEraser = isHardwareEraserActive(event, pointerIndex)
                reportTempEraser(hwEraser)

                // Support pressing S Pen side button mid-stroke to switch seamlessly to eraser
                if (activeGesture == ActiveStylusGesture.DRAWING && hwEraser) {
                    activeStrokeId?.let { id ->
                        inProgressStrokesView.cancelStroke(id, event)
                    }
                    activeStrokeId = null
                    beginErasingAt(event.getX(pointerIndex), event.getY(pointerIndex))
                    return true
                }

                when (activeGesture) {
                    ActiveStylusGesture.ERASING -> processEraserMove(event, pointerIndex)

                    ActiveStylusGesture.DRAWING -> {
                        activeStrokeId?.let { id ->
                            inProgressStrokesView.addToStroke(
                                event = event,
                                pointerId = activePointerId,
                                strokeId = id,
                                prediction = null,
                            )
                        }
                    }

                    ActiveStylusGesture.LASSO_DRAWING -> {
                        val minDistWorld = 4f / currentZoomScale
                        for (h in 0 until event.historySize) {
                            appendLassoPoint(
                                event.getHistoricalX(pointerIndex, h),
                                event.getHistoricalY(pointerIndex, h),
                                minDistWorld,
                            )
                        }
                        appendLassoPoint(
                            event.getX(pointerIndex),
                            event.getY(pointerIndex),
                            minDistWorld,
                        )
                        finishedStrokesView.updateActiveLassoPolygon(lassoPointsWorld.toList())
                    }

                    ActiveStylusGesture.SELECTION_DRAGGING -> {
                        val (worldX, worldY) = mapViewToWorld(
                            event.getX(pointerIndex),
                            event.getY(pointerIndex),
                        )
                        selectionDragDeltaWorldX = worldX - selectionDragStartWorldX
                        selectionDragDeltaWorldY = worldY - selectionDragStartWorldY
                        finishedStrokesView.updateSelectionDragOffset(
                            selectionDragDeltaWorldX,
                            selectionDragDeltaWorldY,
                        )
                    }

                    ActiveStylusGesture.NONE -> Unit
                }
                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_UP,
            -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                val pointerIndex = event.actionIndex
                if (event.getPointerId(pointerIndex) != activePointerId) {
                    return true
                }

                when (activeGesture) {
                    ActiveStylusGesture.ERASING -> {
                        processEraserMove(event, pointerIndex)
                        endErasing()
                    }

                    ActiveStylusGesture.DRAWING -> {
                        activeStrokeId?.let { id ->
                            inProgressStrokesView.finishStroke(
                                event = event,
                                pointerId = activePointerId,
                                strokeId = id,
                            )
                        }
                        activeStrokeId = null
                    }

                    ActiveStylusGesture.LASSO_DRAWING -> {
                        val polygon = lassoPointsWorld.toList()
                        lassoPointsWorld.clear()
                        finishedStrokesView.updateActiveLassoPolygon(emptyList())
                        if (polygon.size >= 3) {
                            onLassoCompletedCallback?.invoke(polygon)
                        } else {
                            onClearSelectionCallback?.invoke()
                        }
                    }

                    ActiveStylusGesture.SELECTION_DRAGGING -> {
                        val dx = selectionDragDeltaWorldX
                        val dy = selectionDragDeltaWorldY
                        selectionDragDeltaWorldX = 0f
                        selectionDragDeltaWorldY = 0f
                        finishedStrokesView.updateSelectionDragOffset(0f, 0f)
                        if (hypot(dx, dy) > 1.5f) {
                            onMoveSelectedStrokesCallback?.invoke(dx, dy)
                        }
                    }

                    ActiveStylusGesture.NONE -> Unit
                }

                activeGesture = ActiveStylusGesture.NONE
                activePointerId = MotionEvent.INVALID_POINTER_ID
                reportTempEraser(isHardwareEraserActive(event, pointerIndex))
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                when (activeGesture) {
                    ActiveStylusGesture.ERASING -> endErasing()
                    ActiveStylusGesture.DRAWING -> {
                        activeStrokeId?.let { id ->
                            inProgressStrokesView.cancelStroke(id, event)
                        }
                        activeStrokeId = null
                    }
                    ActiveStylusGesture.LASSO_DRAWING -> {
                        lassoPointsWorld.clear()
                        finishedStrokesView.updateActiveLassoPolygon(emptyList())
                    }
                    ActiveStylusGesture.SELECTION_DRAGGING -> {
                        selectionDragDeltaWorldX = 0f
                        selectionDragDeltaWorldY = 0f
                        finishedStrokesView.updateSelectionDragOffset(0f, 0f)
                    }
                    ActiveStylusGesture.NONE -> Unit
                }
                resetGestureState()
                reportTempEraser(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return false
    }

    private fun resetGestureState() {
        activeGesture = ActiveStylusGesture.NONE
        activeStrokeId = null
        activePointerId = MotionEvent.INVALID_POINTER_ID
        lassoPointsWorld.clear()
        selectionDragDeltaWorldX = 0f
        selectionDragDeltaWorldY = 0f
    }

    private fun appendLassoPoint(viewX: Float, viewY: Float, minDistWorld: Float) {
        val (worldX, worldY) = mapViewToWorld(viewX, viewY)
        val last = lassoPointsWorld.lastOrNull()
        if (last == null || hypot(worldX - last.x, worldY - last.y) >= minDistWorld) {
            lassoPointsWorld.add(WorldPoint(worldX, worldY))
        }
    }

    private fun beginErasingAt(viewX: Float, viewY: Float) {
        activeGesture = ActiveStylusGesture.ERASING
        onEraseStartCallback?.invoke()
        val (worldX, worldY) = mapViewToWorld(viewX, viewY)
        lastEraseWorldX = worldX
        lastEraseWorldY = worldY
        val radiusWorld = InkToolManager.DEFAULT_ERASER_RADIUS_PX / currentZoomScale
        onEraseSegmentCallback?.invoke(worldX, worldY, worldX, worldY, radiusWorld)
        finishedStrokesView.updateEraserCursor(
            visible = true,
            viewX = viewX,
            viewY = viewY,
            radiusViewPx = InkToolManager.DEFAULT_ERASER_RADIUS_PX,
        )
    }

    private fun processEraserMove(event: MotionEvent, pointerIndex: Int) {
        val radiusWorld = InkToolManager.DEFAULT_ERASER_RADIUS_PX / currentZoomScale
        for (h in 0 until event.historySize) {
            val (hx, hy) = mapViewToWorld(
                event.getHistoricalX(pointerIndex, h),
                event.getHistoricalY(pointerIndex, h),
            )
            onEraseSegmentCallback?.invoke(lastEraseWorldX, lastEraseWorldY, hx, hy, radiusWorld)
            lastEraseWorldX = hx
            lastEraseWorldY = hy
        }
        val currViewX = event.getX(pointerIndex)
        val currViewY = event.getY(pointerIndex)
        val (worldX, worldY) = mapViewToWorld(currViewX, currViewY)
        onEraseSegmentCallback?.invoke(lastEraseWorldX, lastEraseWorldY, worldX, worldY, radiusWorld)
        lastEraseWorldX = worldX
        lastEraseWorldY = worldY

        finishedStrokesView.updateEraserCursor(
            visible = true,
            viewX = currViewX,
            viewY = currViewY,
            radiusViewPx = InkToolManager.DEFAULT_ERASER_RADIUS_PX,
        )
    }

    private fun endErasing() {
        finishedStrokesView.updateEraserCursor(visible = false)
        onEraseEndCallback?.invoke()
    }

    private fun mapViewToWorld(viewX: Float, viewY: Float): Pair<Float, Float> {
        val worldPoint = currentViewport.screenToWorld(viewX, viewY)
        return worldPoint.x to worldPoint.y
    }

    private fun reportTempEraser(active: Boolean) {
        if (lastReportedTempEraser != active) {
            lastReportedTempEraser = active
            onTempEraserChangedCallback?.invoke(active)
        }
    }

    companion object {
        internal fun isStylusOrEraser(event: MotionEvent, pointerIndex: Int): Boolean {
            if (pointerIndex < 0 || pointerIndex >= event.pointerCount) return false
            val toolType = event.getToolType(pointerIndex)
            return toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER
        }

        internal fun isHardwareEraserActive(event: MotionEvent, pointerIndex: Int): Boolean {
            if (pointerIndex < 0 || pointerIndex >= event.pointerCount) return false
            val toolType = event.getToolType(pointerIndex)
            return toolType == MotionEvent.TOOL_TYPE_ERASER ||
                (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        }
    }
}
