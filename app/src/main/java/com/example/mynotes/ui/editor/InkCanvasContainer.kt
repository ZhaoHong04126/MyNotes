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
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkToolManager

/**
 * 3-Layer Low-Latency Ink Canvas:
 * - Layer 1 (Background): Finger-only 2D pan & pinch-to-zoom container (`0.5x` .. `4.0x`) + paper dot grid.
 * - Layer 2 (Dry Ink): [FinishedStrokesView] using `CanvasStrokeRenderer` synced to the zoom/pan matrix.
 * - Layer 3 (Wet Ink): `InProgressStrokesView` receiving ONLY `TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER`
 *   events (strict palm rejection) and supporting `BUTTON_STYLUS_PRIMARY` hold-to-erase.
 */
@Composable
fun InkCanvasContainer(
    strokes: List<Stroke>,
    activeTool: ToolType,
    activeBrush: Brush,
    zoomScale: Float,
    panOffset: Offset,
    onTransformGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onStrokesFinished: (List<Stroke>) -> Unit,
    onEraseDragStarted: () -> Unit,
    onEraseSegment: (startX: Float, startY: Float, endX: Float, endY: Float, radiusWorld: Float) -> Unit,
    onEraseDragEnded: () -> Unit,
    onTempEraserChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnTransform by rememberUpdatedState(onTransformGesture)
    val latestOnStrokesFinished by rememberUpdatedState(onStrokesFinished)
    val latestOnEraseStarted by rememberUpdatedState(onEraseDragStarted)
    val latestOnEraseSegment by rememberUpdatedState(onEraseSegment)
    val latestOnEraseEnded by rememberUpdatedState(onEraseDragEnded)
    val latestOnTempEraser by rememberUpdatedState(onTempEraserChanged)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFFAF9F5))
            // Layer 1 Gesture Handler: strictly processes PointerType.Touch (finger) for 2D pan/zoom.
            // Stylus and Eraser events are never consumed here.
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
                            // Palm rejection: ignore finger/palm touches whenever stylus is active.
                            continue
                        }

                        val pressedTouches = touchChanges.filter { it.pressed }
                        if (pressedTouches.isEmpty()) break

                        val zoom = event.calculateZoom()
                        val pan = event.calculatePan()
                        val centroid = event.calculateCentroid(useCurrent = true)

                        if (zoom != 1f || pan != Offset.Zero) {
                            latestOnTransform(centroid, pan, zoom)
                            touchChanges.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        // Layer 1 Visuals: Subtle paper dot grid synchronized with zoomScale & panOffset.
        PaperGridBackground(
            zoomScale = zoomScale,
            panOffset = panOffset,
            modifier = Modifier.fillMaxSize(),
        )

        // Layers 2 & 3: FinishedStrokesView (Dry Ink) + InProgressStrokesView (Wet Ink)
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
                }
            },
            update = { hostView ->
                hostView.updateState(
                    strokes = strokes,
                    selectedTool = activeTool,
                    brush = activeBrush,
                    zoomScale = zoomScale,
                    panOffsetX = panOffset.x,
                    panOffsetY = panOffset.y,
                )
            },
        )
    }
}

/**
 * Draws a crisp, world-aligned dot grid that moves and scales seamlessly with finger pan/zoom.
 */
@Composable
private fun PaperGridBackground(
    zoomScale: Float,
    panOffset: Offset,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val baseSpacingWorld = 48f
        val spacingPx = baseSpacingWorld * zoomScale
        if (spacingPx < 10f) return@Canvas

        val dotRadius = (1.6f * zoomScale).coerceIn(1f, 3.5f)
        val dotColor = Color(0xFFD5D3CC)

        val startX = ((panOffset.x % spacingPx) + spacingPx) % spacingPx
        val startY = ((panOffset.y % spacingPx) + spacingPx) % spacingPx

        var x = startX
        while (x < size.width) {
            var y = startY
            while (y < size.height) {
                drawCircle(
                    color = dotColor,
                    radius = dotRadius,
                    center = Offset(x, y),
                )
                y += spacingPx
            }
            x += spacingPx
        }
    }
}

/**
 * Native View host stacking [FinishedStrokesView] (Layer 2) directly beneath
 * [InProgressStrokesView] (Layer 3), enforcing strict S Pen palm rejection and side-button erasing.
 */
internal class InkCanvasHostView(context: Context) : FrameLayout(context) {
    private val finishedStrokesView = FinishedStrokesView(context)
    private val inProgressStrokesView = InProgressStrokesView(context)

    private val identityMatrix = Matrix()
    private val viewToWorldMatrix = Matrix()
    private val tempPoint = FloatArray(2)

    private var currentZoomScale: Float = 1f
    private var currentSelectedTool: ToolType = ToolType.PEN
    private var currentBrush: Brush = InkToolManager.createBrush(
        toolType = ToolType.PEN,
        colorPreset = com.example.mynotes.engine.ink.InkColorPreset.BLACK,
        widthPreset = com.example.mynotes.engine.ink.StrokeWidthPreset.MEDIUM,
    )

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var activeStrokeId: InProgressStrokeId? = null
    private var isErasingGesture: Boolean = false
    private var lastEraseWorldX: Float = 0f
    private var lastEraseWorldY: Float = 0f
    private var lastReportedTempEraser: Boolean = false

    var onStrokesFinishedCallback: ((List<Stroke>) -> Unit)? = null
    var onEraseStartCallback: (() -> Unit)? = null
    var onEraseSegmentCallback: ((Float, Float, Float, Float, Float) -> Unit)? = null
    var onEraseEndCallback: (() -> Unit)? = null
    var onTempEraserChangedCallback: ((Boolean) -> Unit)? = null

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
        strokes: List<Stroke>,
        selectedTool: ToolType,
        brush: Brush,
        zoomScale: Float,
        panOffsetX: Float,
        panOffsetY: Float,
    ) {
        currentSelectedTool = selectedTool
        currentBrush = brush
        currentZoomScale = zoomScale

        viewToWorldMatrix.reset()
        viewToWorldMatrix.setTranslate(-panOffsetX, -panOffsetY)
        viewToWorldMatrix.postScale(1f / zoomScale, 1f / zoomScale)

        finishedStrokesView.setWorldToViewTransform(zoomScale, panOffsetX, panOffsetY)
        finishedStrokesView.setStrokes(strokes)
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
                // Strict Palm Rejection: only stylus or hardware eraser may draw or erase.
                // Finger events return false so they pass cleanly to Compose's 2D pan/zoom layer.
                if (!isStylusOrEraser(event, pointerIndex)) {
                    return false
                }

                parent?.requestDisallowInterceptTouchEvent(true)
                requestUnbufferedDispatch(event)

                activePointerId = event.getPointerId(pointerIndex)
                val hwEraser = isHardwareEraserActive(event, pointerIndex)
                reportTempEraser(hwEraser)

                val shouldErase = hwEraser || currentSelectedTool == ToolType.ERASER
                if (shouldErase) {
                    beginErasingAt(event.getX(pointerIndex), event.getY(pointerIndex))
                } else {
                    isErasingGesture = false
                    finishedStrokesView.updateEraserCursor(visible = false)
                    activeStrokeId = inProgressStrokesView.startStroke(
                        event = event,
                        pointerId = activePointerId,
                        brush = currentBrush,
                        motionEventToWorldTransform = viewToWorldMatrix,
                        strokeToWorldTransform = identityMatrix,
                    )
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // If a stylus stroke is already active, swallow secondary palm/finger touches
                // so resting the palm never interrupts drawing or triggers panning.
                return activePointerId != MotionEvent.INVALID_POINTER_ID
            }

            MotionEvent.ACTION_MOVE -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                val pointerIndex = event.findPointerIndex(activePointerId)
                if (pointerIndex < 0) return false

                val hwEraser = isHardwareEraserActive(event, pointerIndex)
                reportTempEraser(hwEraser)

                // Support pressing S Pen side button mid-stroke to switch seamlessly to eraser.
                if (!isErasingGesture && hwEraser) {
                    activeStrokeId?.let { id ->
                        inProgressStrokesView.cancelStroke(id, event)
                    }
                    activeStrokeId = null
                    beginErasingAt(event.getX(pointerIndex), event.getY(pointerIndex))
                    return true
                }

                if (isErasingGesture) {
                    processEraserMove(event, pointerIndex)
                } else {
                    activeStrokeId?.let { id ->
                        inProgressStrokesView.addToStroke(
                            event = event,
                            pointerId = activePointerId,
                            strokeId = id,
                            prediction = null,
                        )
                    }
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

                if (isErasingGesture) {
                    processEraserMove(event, pointerIndex)
                    endErasing()
                } else {
                    activeStrokeId?.let { id ->
                        inProgressStrokesView.finishStroke(
                            event = event,
                            pointerId = activePointerId,
                            strokeId = id,
                        )
                    }
                    activeStrokeId = null
                }

                activePointerId = MotionEvent.INVALID_POINTER_ID
                reportTempEraser(isHardwareEraserActive(event, pointerIndex))
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                if (isErasingGesture) {
                    endErasing()
                } else {
                    activeStrokeId?.let { id ->
                        inProgressStrokesView.cancelStroke(id, event)
                    }
                    activeStrokeId = null
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID
                reportTempEraser(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return false
    }

    private fun beginErasingAt(viewX: Float, viewY: Float) {
        isErasingGesture = true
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
        isErasingGesture = false
        finishedStrokesView.updateEraserCursor(visible = false)
        onEraseEndCallback?.invoke()
    }

    private fun mapViewToWorld(viewX: Float, viewY: Float): Pair<Float, Float> {
        tempPoint[0] = viewX
        tempPoint[1] = viewY
        viewToWorldMatrix.mapPoints(tempPoint)
        return tempPoint[0] to tempPoint[1]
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
