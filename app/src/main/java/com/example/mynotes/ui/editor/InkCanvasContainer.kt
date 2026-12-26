package com.example.mynotes.ui.editor

import android.content.Context
import android.graphics.Matrix
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.EraserSizePreset
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.PageStrokeClipper
import com.example.mynotes.engine.ink.StraightLineHighlighter
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import com.example.mynotes.engine.ink.PageTemplateRenderer.drawPageTemplate
import com.example.mynotes.engine.ink.ResizePreviewTransform
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import com.example.mynotes.engine.shape.RecognizedShape
import com.example.mynotes.engine.shape.ShapeRecognizer
import com.example.mynotes.engine.shape.ShapeStrokeBuilder
import kotlin.math.hypot

/**
 * 3-Layer Continuous Vertical Multi-Page Ink Canvas:
 * - Layer 1 (Background): Finger-only 2D pan & pinch-to-zoom (`0.5x`..`4.0x`) over vertically
 *   stacked A4 paper pages (`1000 x 1414` world units with gap), rendering each page's vector
 *   template (`BLANK`, `RULED`, `GRID`).
 * - Layer 2 (Dry Ink): [FinishedStrokesView] using `CanvasStrokeRenderer` synced to [viewport].
 * - Layer 3 (Wet Ink): `InProgressStrokesView` receiving ONLY `TOOL_TYPE_STYLUS` / `TOOL_TYPE_ERASER`
 *   events, mapping raw screen points into the touched page's local coordinate space.
 */
@Composable
fun InkCanvasContainer(
    pages: List<NotePage>,
    strokesByPageId: Map<String, List<Stroke>>,
    selectionPageId: String?,
    selectedStrokeIndices: Set<Int>,
    selectionBoundsLocal: WorldBounds?,
    activeTool: ToolType,
    activeBrush: Brush,
    eraserRadiusWorld: Float,
    penStraightLine: Boolean,
    highlighterStraightLine: Boolean,
    viewport: CanvasViewportTransform,
    onTransformGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
    onActivePageTouched: (pageIndex: Int) -> Unit,
    onStrokesFinished: (pageId: String, List<Stroke>) -> Unit,
    onEraseDragStarted: (pageId: String) -> Unit,
    onEraseSegment: (pageId: String, startX: Float, startY: Float, endX: Float, endY: Float, radiusWorld: Float) -> Unit,
    onEraseDragEnded: (pageId: String) -> Unit,
    onTempEraserChanged: (Boolean) -> Unit,
    onLassoCompleted: (pageId: String, List<WorldPoint>) -> Unit,
    onLassoEmptyTap: (pageId: String, WorldPoint) -> Unit,
    onClearSelection: () -> Unit,
    onSelectionDragPreview: (dxLocal: Float, dyLocal: Float) -> Unit,
    onMoveSelectedStrokes: (dxLocal: Float, dyLocal: Float) -> Unit,
    modifier: Modifier = Modifier,
    selectionResizePreview: ResizePreviewTransform? = null,
    isReadingMode: Boolean = false,
    onFingerTapPage: (pageId: String, WorldPoint) -> Unit = { _, _ -> },
    onTextToolTap: (pageId: String, WorldPoint) -> Unit = { _, _ -> },
    movingElementPageId: String? = null,
    movingElementStrokeIndices: Set<Int> = emptySet(),
    movingElementDragOffsetLocal: Offset = Offset.Zero,
    movingElementResizePreview: ResizePreviewTransform? = null,
    highlightedPageId: String? = null,
    highlightedWorldBounds: WorldBounds? = null,
    highlightTriggerId: Long = 0L,
    elementOverlayContent: @Composable () -> Unit = {},
) {
    val latestPages by rememberUpdatedState(pages)
    val latestViewport by rememberUpdatedState(viewport)
    val latestIsReadingMode by rememberUpdatedState(isReadingMode)
    val latestSelectionPageId by rememberUpdatedState(selectionPageId)
    val latestSelectionBounds by rememberUpdatedState(selectionBoundsLocal)
    val latestOnTransform by rememberUpdatedState(onTransformGesture)
    val latestOnActivePageTouched by rememberUpdatedState(onActivePageTouched)
    val latestOnStrokesFinished by rememberUpdatedState(onStrokesFinished)
    val latestOnEraseStarted by rememberUpdatedState(onEraseDragStarted)
    val latestOnEraseSegment by rememberUpdatedState(onEraseSegment)
    val latestOnEraseEnded by rememberUpdatedState(onEraseDragEnded)
    val latestOnTempEraser by rememberUpdatedState(onTempEraserChanged)
    val latestOnLassoCompleted by rememberUpdatedState(onLassoCompleted)
    val latestOnLassoEmptyTap by rememberUpdatedState(onLassoEmptyTap)
    val latestOnClearSelection by rememberUpdatedState(onClearSelection)
    val latestOnFingerTapPage by rememberUpdatedState(onFingerTapPage)
    val latestOnTextToolTap by rememberUpdatedState(onTextToolTap)
    val latestOnSelectionDragPreview by rememberUpdatedState(onSelectionDragPreview)
    val latestOnMoveSelected by rememberUpdatedState(onMoveSelectedStrokes)
    val hostViewRef = remember { arrayOfNulls<InkCanvasHostView>(1) }
    val highlightAlphaAnim = remember { Animatable(0f) }

    LaunchedEffect(highlightTriggerId, highlightedPageId, highlightedWorldBounds) {
        if (highlightedPageId != null && highlightedWorldBounds != null) {
            highlightAlphaAnim.snapTo(1f)
            highlightAlphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            )
        } else {
            highlightAlphaAnim.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(Color(0xFFE8EAED))
            // Layer 1 Gesture Handler: processes PointerType.Touch (finger) for 2D pan/zoom,
            // tap-outside-to-deselect, and smooth single-finger drag inside an active Lasso box.
            .pointerInput(Unit) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    var downPos: Offset? = null
                    var sawMultiTouch = false
                    var sawStylus = false
                    var totalDragDist = 0f
                    var draggingSelection = false
                    var dragStartedInsideSelection = false
                    var downWasInsideSelection = false
                    var currentDragDeltaLocal = Offset.Zero

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val readingMode = latestIsReadingMode
                            val hasStylus = !readingMode && event.changes.any {
                                it.type == PointerType.Stylus || it.type == PointerType.Eraser
                            }
                            if (hasStylus) {
                                sawStylus = true
                                if (draggingSelection) {
                                    draggingSelection = false
                                    currentDragDeltaLocal = Offset.Zero
                                    hostViewRef[0]?.updateExternalSelectionDragOffset(0f, 0f)
                                    latestOnSelectionDragPreview(0f, 0f)
                                }
                                continue
                            }

                            val touchChanges = if (readingMode) {
                                event.changes
                            } else {
                                event.changes.filter { it.type == PointerType.Touch }
                            }
                            if (touchChanges.isEmpty()) {
                                if (event.changes.none { it.pressed }) break
                                continue
                            }

                            val pressedTouches = touchChanges.filter { it.pressed }

                            if (downPos == null && pressedTouches.isNotEmpty()) {
                                val first = pressedTouches.first()
                                downPos = first.position
                                val selPageId = latestSelectionPageId
                                val selBounds = latestSelectionBounds
                                if (selPageId != null && selBounds != null) {
                                    val selPageIndex = latestPages.indexOfFirst { it.id == selPageId }
                                    if (selPageIndex >= 0) {
                                        val vp = latestViewport
                                        val worldPt = vp.screenToWorld(first.position.x, first.position.y)
                                        val localPt = DocumentLayout.worldToPageLocal(
                                            worldPt.x,
                                            worldPt.y,
                                            selPageIndex,
                                        )
                                        val hitPaddingWorld = 18f / vp.scale
                                        downWasInsideSelection = selBounds.contains(
                                            localPt.x,
                                            localPt.y,
                                            padding = hitPaddingWorld,
                                        )
                                        dragStartedInsideSelection = downWasInsideSelection
                                    }
                                }
                            }

                            if (pressedTouches.isEmpty()) {
                                if (!sawStylus) {
                                    if (draggingSelection) {
                                        val dx = currentDragDeltaLocal.x
                                        val dy = currentDragDeltaLocal.y
                                        draggingSelection = false
                                        hostViewRef[0]?.updateExternalSelectionDragOffset(0f, 0f)
                                        if (hypot(dx, dy) > 1.5f) {
                                            latestOnMoveSelected(dx, dy)
                                        }
                                        latestOnSelectionDragPreview(0f, 0f)
                                    } else if (!sawMultiTouch && totalDragDist < touchSlop && downPos != null) {
                                        if (!downWasInsideSelection) {
                                            val vp = latestViewport
                                            val worldTap = vp.screenToWorld(downPos.x, downPos.y)
                                            val hitPageIdx = DocumentLayout.pageIndexForWorldY(
                                                worldY = worldTap.y,
                                                pageCount = latestPages.size,
                                            )
                                            val hitPage = latestPages.getOrNull(hitPageIdx)
                                            if (hitPage != null) {
                                                val localTap = DocumentLayout.worldToPageLocal(
                                                    worldX = worldTap.x,
                                                    worldY = worldTap.y,
                                                    pageIndex = hitPageIdx,
                                                )
                                                latestOnFingerTapPage(hitPage.id, localTap)
                                            } else {
                                                latestOnClearSelection()
                                            }
                                        }
                                    }
                                }
                                break
                            }

                            if (pressedTouches.size >= 2) {
                                sawMultiTouch = true
                                if (draggingSelection) {
                                    draggingSelection = false
                                    currentDragDeltaLocal = Offset.Zero
                                    hostViewRef[0]?.updateExternalSelectionDragOffset(0f, 0f)
                                    latestOnSelectionDragPreview(0f, 0f)
                                }
                            }

                            val pan = event.calculatePan()
                            totalDragDist += pan.getDistance()

                            if (!sawMultiTouch && dragStartedInsideSelection && latestSelectionBounds != null) {
                                val start = downPos
                                val current = pressedTouches.first().position
                                if (
                                    start != null &&
                                    (draggingSelection || (current - start).getDistance() >= touchSlop)
                                ) {
                                    draggingSelection = true
                                    val scale = latestViewport.scale.coerceAtLeast(0.01f)
                                    val dxLocal = (current.x - start.x) / scale
                                    val dyLocal = (current.y - start.y) / scale
                                    currentDragDeltaLocal = Offset(dxLocal, dyLocal)
                                    hostViewRef[0]?.updateExternalSelectionDragOffset(dxLocal, dyLocal)
                                    latestOnSelectionDragPreview(dxLocal, dyLocal)
                                    touchChanges.forEach { it.consume() }
                                }
                            } else {
                                val zoom = if (pressedTouches.size >= 2) event.calculateZoom() else 1f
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
                    } finally {
                        if (draggingSelection) {
                            hostViewRef[0]?.updateExternalSelectionDragOffset(0f, 0f)
                            latestOnSelectionDragPreview(0f, 0f)
                        }
                    }
                }
            },
    ) {
        // Layer 1 Visuals: Continuous vertical A4 pages with crisp vector templates
        ContinuousPagesBackground(
            pages = pages,
            viewport = viewport,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 1b Visuals: Placed Elements (stickers & math diagrams) above template, below ink
        elementOverlayContent()

        // Layers 2 & 3: FinishedStrokesView (Dry Ink) + InProgressStrokesView (Wet Ink)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                InkCanvasHostView(context).apply {
                    hostViewRef[0] = this
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    onActivePageTouchedCallback = { idx -> latestOnActivePageTouched(idx) }
                    onStrokesFinishedCallback = { pageId, newlyFinished ->
                        latestOnStrokesFinished(pageId, newlyFinished)
                    }
                    onEraseStartCallback = { pageId -> latestOnEraseStarted(pageId) }
                    onEraseSegmentCallback = { pageId, sx, sy, ex, ey, r ->
                        latestOnEraseSegment(pageId, sx, sy, ex, ey, r)
                    }
                    onEraseEndCallback = { pageId -> latestOnEraseEnded(pageId) }
                    onTempEraserChangedCallback = { active -> latestOnTempEraser(active) }
                    onLassoCompletedCallback = { pageId, polygon ->
                        latestOnLassoCompleted(pageId, polygon)
                    }
                    onLassoEmptyTapCallback = { pageId, point ->
                        latestOnLassoEmptyTap(pageId, point)
                    }
                    onClearSelectionCallback = { latestOnClearSelection() }
                    onTextToolTapCallback = { pageId, point ->
                        latestOnTextToolTap(pageId, point)
                    }
                    onSelectionDragPreviewCallback = { dx, dy ->
                        latestOnSelectionDragPreview(dx, dy)
                    }
                    onMoveSelectedStrokesCallback = { dx, dy -> latestOnMoveSelected(dx, dy) }
                }
            },
            update = { hostView ->
                hostView.updateState(
                    pages = pages,
                    strokesByPageId = strokesByPageId,
                    selectionPageId = selectionPageId,
                    selectedStrokeIndices = selectedStrokeIndices,
                    selectionBoundsLocal = selectionBoundsLocal,
                    selectionResizePreview = selectionResizePreview,
                    selectedTool = activeTool,
                    brush = activeBrush,
                    eraserRadiusWorld = eraserRadiusWorld,
                    penStraightLine = penStraightLine,
                    highlighterStraightLine = highlighterStraightLine,
                    isReadingMode = isReadingMode,
                    viewport = viewport,
                    movingElementPageId = movingElementPageId,
                    movingElementStrokeIndices = movingElementStrokeIndices,
                    movingElementDragOffsetLocal = movingElementDragOffsetLocal,
                    movingElementResizePreview = movingElementResizePreview,
                    highlightedPageId = highlightedPageId,
                    highlightedWorldBounds = highlightedWorldBounds,
                    highlightAlpha = highlightAlphaAnim.value,
                )
            },
        )
    }
}

/**
 * Renders the vertically stacked white A4 paper sheets and their individual vector templates
 * (`BLANK`, `RULED`, `GRID`), clipped cleanly to each page's world bounds.
 */
@Composable
private fun ContinuousPagesBackground(
    pages: List<NotePage>,
    viewport: CanvasViewportTransform,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.clipToBounds()) {
        if (pages.isEmpty()) return@Canvas
        val scale = viewport.scale
        val visibleRange = DocumentLayout.visiblePageRange(
            viewport = viewport,
            viewportHeightPx = size.height,
            pageCount = pages.size,
            prefetchMarginPages = 0,
        )

        val pageWidthPx = DocumentLayout.PAGE_WIDTH_WORLD * scale
        val pageHeightPx = DocumentLayout.PAGE_HEIGHT_WORLD * scale
        val cornerPx = (6f * scale).coerceIn(3f, 10f)

        for (pageIndex in visibleRange) {
            val page = pages.getOrNull(pageIndex) ?: continue
            val topLeft = viewport.worldToScreen(0f, DocumentLayout.pageTopWorld(pageIndex))

            // Layered soft elevation shadow (~4dp) so each white page sheet pops off #E8EAED
            drawRoundRect(
                color = Color(0x0D000000),
                topLeft = Offset(topLeft.x - 2f, topLeft.y + 4f),
                size = Size(pageWidthPx + 4f, pageHeightPx + 4f),
                cornerRadius = CornerRadius(cornerPx + 2f, cornerPx + 2f),
            )
            drawRoundRect(
                color = Color(0x16000000),
                topLeft = Offset(topLeft.x, topLeft.y + 3f),
                size = Size(pageWidthPx, pageHeightPx + 1f),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
            )

            // Crisp white paper sheet
            drawRoundRect(
                color = Color(0xFFFFFFFF),
                topLeft = topLeft,
                size = Size(pageWidthPx, pageHeightPx),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
            )

            // Clip template lines strictly inside this page sheet
            clipRect(
                left = topLeft.x,
                top = topLeft.y,
                right = topLeft.x + pageWidthPx,
                bottom = topLeft.y + pageHeightPx,
            ) {
                drawPageTemplate(
                    template = page.templateType,
                    topLeft = topLeft,
                    pageWidthPx = pageWidthPx,
                    pageHeightPx = pageHeightPx,
                )
            }

            // Hairline page edge border
            drawRoundRect(
                color = Color(0x24000000),
                topLeft = topLeft,
                size = Size(pageWidthPx, pageHeightPx),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
                style = ComposeStroke(width = 1f),
            )
        }
    }
}

private enum class ActiveStylusGesture {
    NONE,
    DRAWING,
    SHAPE_HOLD_SNAPPED,
    STRAIGHT_HIGHLIGHTER_DRAWING,
    ERASING,
    LASSO_DRAWING,
    SELECTION_DRAGGING,
}

/**
 * Native View host stacking [FinishedStrokesView] (Layer 2) directly beneath
 * [InProgressStrokesView] (Layer 3), routing S Pen strokes, erasing, and Lasso selection into the
 * exact touched page's local coordinate system.
 */
internal class InkCanvasHostView(context: Context) : FrameLayout(context) {
    private val finishedStrokesView = FinishedStrokesView(context)
    private val inProgressStrokesView = InProgressStrokesView(context)

    private val identityMatrix = Matrix()

    private var pages: List<NotePage> = emptyList()
    private var currentViewport: CanvasViewportTransform = CanvasViewportTransform()
    private val currentZoomScale: Float get() = currentViewport.scale
    private var currentSelectedTool: ToolType = ToolType.PEN
    private var currentEraserRadiusWorld: Float = EraserSizePreset.MEDIUM.radiusWorld
    private var currentPenStraightLine: Boolean = false
    private var currentHighlighterStraightLine: Boolean = true
    private var isReadingMode: Boolean = false
    private var currentSelectionPageId: String? = null
    private var currentSelectionBoundsLocal: WorldBounds? = null
    private var currentBrush: Brush = InkToolManager.createBrush(
        toolType = ToolType.PEN,
        colorArgb = InkColorPalette.BLACK_ARGB,
        sizePx = StrokeThicknessSlots.DEFAULT_PEN[0],
    )

    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var activeStrokeId: InProgressStrokeId? = null
    private var activeGesture: ActiveStylusGesture = ActiveStylusGesture.NONE
    private var activeGesturePageId: String = ""
    private var activeGesturePageIndex: Int = 0
    private val strokeIdToPageId = HashMap<InProgressStrokeId, String>()

    private var lastEraseLocalX: Float = 0f
    private var lastEraseLocalY: Float = 0f
    private var lastReportedTempEraser: Boolean = false

    private val lassoPointsLocal = ArrayList<WorldPoint>(64)
    private var lassoStartedWithActiveSelection: Boolean = false
    private var straightStartLocal: WorldPoint = WorldPoint(0f, 0f)
    private var straightEndLocal: WorldPoint = WorldPoint(0f, 0f)
    private var selectionDragStartLocalX: Float = 0f
    private var selectionDragStartLocalY: Float = 0f
    private var selectionDragDeltaLocalX: Float = 0f
    private var selectionDragDeltaLocalY: Float = 0f

    // Geometric shape recognition (SHAPE tool + PEN draw-and-hold snapping)
    private val activeStrokePointsLocal = ArrayList<Offset>(128)
    private var activeDrawingToolAtStart: ToolType = ToolType.PEN
    private var holdAnchorLocal: Offset? = null
    private var snappedHoldShape: RecognizedShape? = null
    private var snappedHoldStroke: Stroke? = null
    private val holdSnapRunnable = Runnable { onDrawAndHoldTimerFired() }

    var onActivePageTouchedCallback: ((Int) -> Unit)? = null
    var onStrokesFinishedCallback: ((String, List<Stroke>) -> Unit)? = null
    var onEraseStartCallback: ((String) -> Unit)? = null
    var onEraseSegmentCallback: ((String, Float, Float, Float, Float, Float) -> Unit)? = null
    var onEraseEndCallback: ((String) -> Unit)? = null
    var onTempEraserChangedCallback: ((Boolean) -> Unit)? = null
    var onLassoCompletedCallback: ((String, List<WorldPoint>) -> Unit)? = null
    var onLassoEmptyTapCallback: ((String, WorldPoint) -> Unit)? = null
    var onClearSelectionCallback: (() -> Unit)? = null
    var onTextToolTapCallback: ((String, WorldPoint) -> Unit)? = null
    var onSelectionDragPreviewCallback: ((Float, Float) -> Unit)? = null
    var onMoveSelectedStrokesCallback: ((Float, Float) -> Unit)? = null

    fun updateExternalSelectionDragOffset(dxLocal: Float, dyLocal: Float) {
        finishedStrokesView.updateSelectionDragOffset(dxLocal, dyLocal)
    }

    private val strokesFinishedListener = object : InProgressStrokesFinishedListener {
        override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
            if (strokes.isEmpty()) return
            val groupedByPage = LinkedHashMap<String, MutableList<Stroke>>()
            for ([strokeId, stroke] in strokes) {
                val pageId = strokeIdToPageId.remove(strokeId) ?: activeGesturePageId
                if (pageId.isNotEmpty()) {
                    groupedByPage.getOrPut(pageId) { mutableListOf() }.add(stroke)
                }
            }
            for ([pageId, newlyFinished] in groupedByPage) {
                val trimmed = newlyFinished.flatMap { PageStrokeClipper.trimStrokeToPage(it) }
                if (trimmed.isNotEmpty()) {
                    finishedStrokesView.addPendingFinishedStrokes(pageId, trimmed)
                    onStrokesFinishedCallback?.invoke(pageId, trimmed)
                }
            }
            inProgressStrokesView.removeFinishedStrokes(strokes.keys)
        }
    }

    init {
        clipChildren = true
        clipToPadding = true
        addView(
            finishedStrokesView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        addView(
            inProgressStrokesView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        inProgressStrokesView.motionEventToViewTransform = identityMatrix
        inProgressStrokesView.addFinishedStrokesListener(strokesFinishedListener)
        inProgressStrokesView.eagerInit()
    }

    fun updateState(
        pages: List<NotePage>,
        strokesByPageId: Map<String, List<Stroke>>,
        selectionPageId: String?,
        selectedStrokeIndices: Set<Int>,
        selectionBoundsLocal: WorldBounds?,
        selectionResizePreview: ResizePreviewTransform?,
        selectedTool: ToolType,
        brush: Brush,
        eraserRadiusWorld: Float,
        penStraightLine: Boolean,
        highlighterStraightLine: Boolean,
        isReadingMode: Boolean,
        viewport: CanvasViewportTransform,
        movingElementPageId: String? = null,
        movingElementStrokeIndices: Set<Int> = emptySet(),
        movingElementDragOffsetLocal: Offset = Offset.Zero,
        movingElementResizePreview: ResizePreviewTransform? = null,
        highlightedPageId: String? = null,
        highlightedWorldBounds: WorldBounds? = null,
        highlightAlpha: Float = 0f,
    ) {
        this.pages = pages
        currentSelectedTool = selectedTool
        currentBrush = brush
        currentEraserRadiusWorld = eraserRadiusWorld
        currentPenStraightLine = penStraightLine
        currentHighlighterStraightLine = highlighterStraightLine
        if (this.isReadingMode != isReadingMode) {
            this.isReadingMode = isReadingMode
            if (isReadingMode) {
                finishedStrokesView.updateEraserCursor(visible = false)
                reportTempEraser(false)
            }
        }
        currentViewport = viewport
        currentSelectionPageId = selectionPageId
        currentSelectionBoundsLocal = selectionBoundsLocal
        finishedStrokesView.updateSelectionResizePreview(selectionResizePreview)
        finishedStrokesView.updateMovingElementTransform(
            pageId = movingElementPageId,
            strokeIndices = movingElementStrokeIndices,
            dragOffsetLocalX = movingElementDragOffsetLocal.x,
            dragOffsetLocalY = movingElementDragOffsetLocal.y,
            resizePreview = movingElementResizePreview,
        )
        finishedStrokesView.updateTutorHighlight(
            pageId = highlightedPageId,
            boundsLocal = highlightedWorldBounds,
            alpha = highlightAlpha,
        )

        finishedStrokesView.setDocumentState(
            pages = pages,
            strokesByPageId = strokesByPageId,
            viewport = viewport,
            selectionPageId = selectionPageId,
            selectedIndices = selectedStrokeIndices,
            selectionBoundsLocal = selectionBoundsLocal,
        )
    }

    override fun onDetachedFromWindow() {
        resetShapeTracking()
        inProgressStrokesView.removeFinishedStrokesListener(strokesFinishedListener)
        super.onDetachedFromWindow()
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (isReadingMode) {
            finishedStrokesView.updateEraserCursor(visible = false)
            reportTempEraser(false)
            return false
        }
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
                    radiusViewPx = (currentEraserRadiusWorld * currentZoomScale).coerceAtLeast(6f),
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

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isReadingMode || pages.isEmpty()) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pointerIndex = event.actionIndex
                if (!isStylusOrEraser(event, pointerIndex)) {
                    return false
                }

                val viewX = event.getX(pointerIndex)
                val viewY = event.getY(pointerIndex)
                val worldPoint = currentViewport.screenToWorld(viewX, viewY)
                val hitPageIndex = DocumentLayout.pageIndexForWorldY(worldPoint.y, pages.size)
                val hitPage = pages.getOrNull(hitPageIndex) ?: return false

                val localPoint = DocumentLayout.worldToPageLocal(worldPoint.x, worldPoint.y, hitPageIndex)
                // Stylus tap outside the white page sheet clears any active selection and ignores drawing
                if (
                    localPoint.x < 0f || localPoint.x > DocumentLayout.PAGE_WIDTH_WORLD ||
                    localPoint.y < 0f || localPoint.y > DocumentLayout.PAGE_HEIGHT_WORLD
                ) {
                    if (currentSelectionBoundsLocal != null) {
                        onClearSelectionCallback?.invoke()
                    }
                    return false
                }

                parent?.requestDisallowInterceptTouchEvent(true)
                requestUnbufferedDispatch(event)

                activePointerId = event.getPointerId(pointerIndex)
                val hwEraser = isHardwareEraserActive(event, pointerIndex)
                reportTempEraser(hwEraser)

                activeGesturePageIndex = hitPageIndex
                activeGesturePageId = hitPage.id
                onActivePageTouchedCallback?.invoke(hitPageIndex)

                when {
                    hwEraser || currentSelectedTool == ToolType.ERASER -> {
                        if (currentSelectionBoundsLocal != null) {
                            onClearSelectionCallback?.invoke()
                        }
                        beginErasingAt(viewX, viewY, localPoint.x, localPoint.y)
                    }

                    currentSelectedTool == ToolType.TEXT -> {
                        activeGesture = ActiveStylusGesture.NONE
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                        finishedStrokesView.updateEraserCursor(visible = false)
                        onTextToolTapCallback?.invoke(hitPage.id, localPoint)
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }

                    currentSelectedTool == ToolType.LASSO -> {
                        val bounds = currentSelectionBoundsLocal
                        val hitPaddingWorld = 18f / currentZoomScale
                        if (
                            bounds != null &&
                            currentSelectionPageId == hitPage.id &&
                            bounds.contains(localPoint.x, localPoint.y, padding = hitPaddingWorld)
                        ) {
                            activeGesture = ActiveStylusGesture.SELECTION_DRAGGING
                            selectionDragStartLocalX = localPoint.x
                            selectionDragStartLocalY = localPoint.y
                            selectionDragDeltaLocalX = 0f
                            selectionDragDeltaLocalY = 0f
                            finishedStrokesView.updateSelectionDragOffset(0f, 0f)
                            onSelectionDragPreviewCallback?.invoke(0f, 0f)
                        } else {
                            lassoStartedWithActiveSelection = bounds != null
                            if (bounds != null) {
                                onClearSelectionCallback?.invoke()
                            }
                            activeGesture = ActiveStylusGesture.LASSO_DRAWING
                            lassoPointsLocal.clear()
                            lassoPointsLocal.add(localPoint)
                            finishedStrokesView.updateActiveLassoPolygon(
                                hitPageIndex,
                                lassoPointsLocal.toList(),
                            )
                        }
                    }

                    (currentSelectedTool == ToolType.HIGHLIGHTER && currentHighlighterStraightLine) ||
                        (currentSelectedTool == ToolType.PEN && currentPenStraightLine) -> {
                        if (currentSelectionBoundsLocal != null) {
                            onClearSelectionCallback?.invoke()
                        }
                        activeGesture = ActiveStylusGesture.STRAIGHT_HIGHLIGHTER_DRAWING
                        finishedStrokesView.updateEraserCursor(visible = false)
                        straightStartLocal = localPoint
                        straightEndLocal = localPoint
                        val preview = StraightLineHighlighter.buildStraightLineStroke(
                            start = straightStartLocal,
                            end = straightEndLocal,
                            brush = currentBrush,
                            allowShortTap = true,
                        )
                        finishedStrokesView.updateStraightLinePreview(hitPageIndex, preview)
                    }

                    else -> {
                        if (currentSelectionBoundsLocal != null) {
                            onClearSelectionCallback?.invoke()
                        }
                        resetShapeTracking()
                        activeGesture = ActiveStylusGesture.DRAWING
                        activeDrawingToolAtStart = currentSelectedTool
                        finishedStrokesView.updateEraserCursor(visible = false)

                        val startOffset = Offset(localPoint.x, localPoint.y)
                        activeStrokePointsLocal.add(startOffset)
                        if (isShapeSnapEligibleTool(currentSelectedTool)) {
                            holdAnchorLocal = startOffset
                            postDelayed(holdSnapRunnable, HOLD_SNAP_DELAY_MS)
                        }

                        val viewToPageMatrix = buildViewToPageMatrix(hitPageIndex)
                        val strokeId = inProgressStrokesView.startStroke(
                            event = event,
                            pointerId = activePointerId,
                            brush = currentBrush,
                            motionEventToWorldTransform = viewToPageMatrix,
                            strokeToWorldTransform = identityMatrix,
                        )
                        activeStrokeId = strokeId
                        strokeIdToPageId[strokeId] = hitPage.id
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

                if ((activeGesture == ActiveStylusGesture.DRAWING ||
                        activeGesture == ActiveStylusGesture.SHAPE_HOLD_SNAPPED ||
                        activeGesture == ActiveStylusGesture.STRAIGHT_HIGHLIGHTER_DRAWING) && hwEraser
                ) {
                    resetShapeTracking()
                    activeStrokeId?.let { id ->
                        strokeIdToPageId.remove(id)
                        inProgressStrokesView.cancelStroke(id, event)
                    }
                    activeStrokeId = null
                    finishedStrokesView.updateStraightLinePreview(-1, null)
                    val vx = event.getX(pointerIndex)
                    val vy = event.getY(pointerIndex)
                    val lp = mapViewToPageLocal(vx, vy, activeGesturePageIndex)
                    beginErasingAt(vx, vy, lp.x, lp.y)
                    return true
                }

                when (activeGesture) {
                    ActiveStylusGesture.ERASING -> processEraserMove(event, pointerIndex)

                    ActiveStylusGesture.STRAIGHT_HIGHLIGHTER_DRAWING -> {
                        val rawEnd = mapViewToPageLocal(
                            event.getX(pointerIndex),
                            event.getY(pointerIndex),
                            activeGesturePageIndex,
                        )
                        straightEndLocal = StraightLineHighlighter.clampToPageBounds(
                            StraightLineHighlighter.snapEndpoint(straightStartLocal, rawEnd),
                        )
                        val preview = StraightLineHighlighter.buildStraightLineStroke(
                            start = straightStartLocal,
                            end = straightEndLocal,
                            brush = currentBrush,
                            allowShortTap = true,
                        )
                        finishedStrokesView.updateStraightLinePreview(activeGesturePageIndex, preview)
                    }

                    ActiveStylusGesture.DRAWING -> {
                        activeStrokeId?.let { id ->
                            inProgressStrokesView.addToStroke(
                                event = event,
                                pointerId = activePointerId,
                                strokeId = id,
                                prediction = null,
                            )
                        }
                        if (isShapeSnapEligibleTool(activeDrawingToolAtStart)) {
                            for (h in 0 until event.historySize) {
                                val hp = mapViewToPageLocal(
                                    event.getHistoricalX(pointerIndex, h),
                                    event.getHistoricalY(pointerIndex, h),
                                    activeGesturePageIndex,
                                )
                                appendShapeTrackingPoint(Offset(hp.x, hp.y))
                            }
                            val currLp = mapViewToPageLocal(
                                event.getX(pointerIndex),
                                event.getY(pointerIndex),
                                activeGesturePageIndex,
                            )
                            val currOffset = Offset(currLp.x, currLp.y)
                            appendShapeTrackingPoint(currOffset)
                            updateHoldAnchorAndResetTimerIfMoved(currOffset)
                        }
                    }

                    ActiveStylusGesture.SHAPE_HOLD_SNAPPED -> {
                        val line = snappedHoldShape as? RecognizedShape.StraightLine
                        if (line != null) {
                            val currLp = mapViewToPageLocal(
                                event.getX(pointerIndex),
                                event.getY(pointerIndex),
                                activeGesturePageIndex,
                            )
                            if (hypot(currLp.x - line.end.x, currLp.y - line.end.y) >= 10f) {
                                val snappedEnd = StraightLineHighlighter.clampToPageBounds(
                                    StraightLineHighlighter.snapEndpoint(
                                        start = WorldPoint(line.start.x, line.start.y),
                                        rawEnd = currLp,
                                    ),
                                )
                                val updatedLine = line.copy(
                                    end = Offset(snappedEnd.x, snappedEnd.y),
                                    outlinePoints = listOf(line.start, Offset(snappedEnd.x, snappedEnd.y)),
                                )
                                ShapeStrokeBuilder.buildStroke(updatedLine, currentBrush)?.let { preview ->
                                    snappedHoldShape = updatedLine
                                    snappedHoldStroke = preview
                                    finishedStrokesView.updateStraightLinePreview(activeGesturePageIndex, preview)
                                }
                            }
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
                        finishedStrokesView.updateActiveLassoPolygon(
                            activeGesturePageIndex,
                            lassoPointsLocal.toList(),
                        )
                    }

                    ActiveStylusGesture.SELECTION_DRAGGING -> {
                        val lp = mapViewToPageLocal(
                            event.getX(pointerIndex),
                            event.getY(pointerIndex),
                            activeGesturePageIndex,
                        )
                        selectionDragDeltaLocalX = lp.x - selectionDragStartLocalX
                        selectionDragDeltaLocalY = lp.y - selectionDragStartLocalY
                        finishedStrokesView.updateSelectionDragOffset(
                            selectionDragDeltaLocalX,
                            selectionDragDeltaLocalY,
                        )
                        onSelectionDragPreviewCallback?.invoke(
                            selectionDragDeltaLocalX,
                            selectionDragDeltaLocalY,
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

                    ActiveStylusGesture.STRAIGHT_HIGHLIGHTER_DRAWING -> {
                        val rawEnd = mapViewToPageLocal(
                            event.getX(pointerIndex),
                            event.getY(pointerIndex),
                            activeGesturePageIndex,
                        )
                        straightEndLocal = StraightLineHighlighter.clampToPageBounds(
                            StraightLineHighlighter.snapEndpoint(straightStartLocal, rawEnd),
                        )
                        finishedStrokesView.updateStraightLinePreview(-1, null)
                        val pageId = activeGesturePageId
                        val finalStroke = StraightLineHighlighter.buildStraightLineStroke(
                            start = straightStartLocal,
                            end = straightEndLocal,
                            brush = currentBrush,
                            allowShortTap = true,
                        )
                        if (finalStroke != null && pageId.isNotEmpty()) {
                            val trimmed = PageStrokeClipper.trimStrokeToPage(finalStroke)
                            if (trimmed.isNotEmpty()) {
                                finishedStrokesView.addPendingFinishedStrokes(pageId, trimmed)
                                onStrokesFinishedCallback?.invoke(pageId, trimmed)
                            }
                        }
                    }

                    ActiveStylusGesture.SHAPE_HOLD_SNAPPED -> {
                        removeCallbacks(holdSnapRunnable)
                        finishedStrokesView.updateStraightLinePreview(-1, null)
                        val pageId = activeGesturePageId
                        val strokeToCommit = snappedHoldStroke
                        resetShapeTracking()
                        if (strokeToCommit != null && pageId.isNotEmpty()) {
                            val trimmed = PageStrokeClipper.trimStrokeToPage(strokeToCommit)
                            if (trimmed.isNotEmpty()) {
                                finishedStrokesView.addPendingFinishedStrokes(pageId, trimmed)
                                onStrokesFinishedCallback?.invoke(pageId, trimmed)
                            }
                        }
                    }

                    ActiveStylusGesture.DRAWING -> {
                        removeCallbacks(holdSnapRunnable)
                        val pageId = activeGesturePageId
                        if (activeDrawingToolAtStart == ToolType.SHAPE) {
                            val endLp = mapViewToPageLocal(
                                event.getX(pointerIndex),
                                event.getY(pointerIndex),
                                activeGesturePageIndex,
                            )
                            appendShapeTrackingPoint(Offset(endLp.x, endLp.y))
                            val recognized = ShapeRecognizer.recognize(activeStrokePointsLocal)
                            val snappedStroke = recognized?.let {
                                ShapeStrokeBuilder.buildStroke(it, currentBrush)
                            }
                            if (snappedStroke != null && pageId.isNotEmpty()) {
                                activeStrokeId?.let { id ->
                                    strokeIdToPageId.remove(id)
                                    inProgressStrokesView.cancelStroke(id, event)
                                }
                                activeStrokeId = null
                                val trimmed = PageStrokeClipper.trimStrokeToPage(snappedStroke)
                                if (trimmed.isNotEmpty()) {
                                    finishedStrokesView.addPendingFinishedStrokes(pageId, trimmed)
                                    onStrokesFinishedCallback?.invoke(pageId, trimmed)
                                    performLightSnapHaptic()
                                }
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
                        resetShapeTracking()
                    }

                    ActiveStylusGesture.LASSO_DRAWING -> {
                        val polygon = lassoPointsLocal.toList()
                        val pageId = activeGesturePageId
                        val hadSelectionBeforeTap = lassoStartedWithActiveSelection
                        lassoStartedWithActiveSelection = false
                        lassoPointsLocal.clear()
                        finishedStrokesView.updateActiveLassoPolygon(-1, emptyList())
                        if (polygon.size >= 3 && pageId.isNotEmpty()) {
                            onLassoCompletedCallback?.invoke(pageId, polygon)
                        } else if (!hadSelectionBeforeTap && pageId.isNotEmpty() && polygon.isNotEmpty()) {
                            onLassoEmptyTapCallback?.invoke(pageId, polygon.first())
                        } else {
                            onClearSelectionCallback?.invoke()
                        }
                    }

                    ActiveStylusGesture.SELECTION_DRAGGING -> {
                        val dx = selectionDragDeltaLocalX
                        val dy = selectionDragDeltaLocalY
                        selectionDragDeltaLocalX = 0f
                        selectionDragDeltaLocalY = 0f
                        finishedStrokesView.updateSelectionDragOffset(0f, 0f)
                        if (hypot(dx, dy) > 1.5f) {
                            onMoveSelectedStrokesCallback?.invoke(dx, dy)
                        }
                        onSelectionDragPreviewCallback?.invoke(0f, 0f)
                    }

                    ActiveStylusGesture.NONE -> Unit
                }

                activeGesture = ActiveStylusGesture.NONE
                activePointerId = MotionEvent.INVALID_POINTER_ID
                reportTempEraser(isHardwareEraserActive(event, pointerIndex))
                parent?.requestDisallowInterceptTouchEvent(false)
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    performClick()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (activePointerId == MotionEvent.INVALID_POINTER_ID) return false
                when (activeGesture) {
                    ActiveStylusGesture.ERASING -> endErasing()
                    ActiveStylusGesture.STRAIGHT_HIGHLIGHTER_DRAWING -> {
                        finishedStrokesView.updateStraightLinePreview(-1, null)
                    }
                    ActiveStylusGesture.SHAPE_HOLD_SNAPPED -> {
                        resetShapeTracking()
                        finishedStrokesView.updateStraightLinePreview(-1, null)
                    }
                    ActiveStylusGesture.DRAWING -> {
                        resetShapeTracking()
                        activeStrokeId?.let { id ->
                            strokeIdToPageId.remove(id)
                            inProgressStrokesView.cancelStroke(id, event)
                        }
                        activeStrokeId = null
                    }
                    ActiveStylusGesture.LASSO_DRAWING -> {
                        lassoStartedWithActiveSelection = false
                        lassoPointsLocal.clear()
                        finishedStrokesView.updateActiveLassoPolygon(-1, emptyList())
                    }
                    ActiveStylusGesture.SELECTION_DRAGGING -> {
                        selectionDragDeltaLocalX = 0f
                        selectionDragDeltaLocalY = 0f
                        finishedStrokesView.updateSelectionDragOffset(0f, 0f)
                        onSelectionDragPreviewCallback?.invoke(0f, 0f)
                    }
                    ActiveStylusGesture.NONE -> Unit
                }
                activeGesture = ActiveStylusGesture.NONE
                activePointerId = MotionEvent.INVALID_POINTER_ID
                reportTempEraser(false)
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return false
    }

    private fun buildViewToPageMatrix(pageIndex: Int): Matrix {
        val pageTopLeft = currentViewport.worldToScreen(0f, DocumentLayout.pageTopWorld(pageIndex))
        return Matrix().apply {
            setTranslate(-pageTopLeft.x, -pageTopLeft.y)
            postScale(1f / currentViewport.scale, 1f / currentViewport.scale)
        }
    }

    private fun mapViewToPageLocal(viewX: Float, viewY: Float, pageIndex: Int): WorldPoint {
        val world = currentViewport.screenToWorld(viewX, viewY)
        return DocumentLayout.worldToPageLocal(world.x, world.y, pageIndex)
    }

    private fun appendLassoPoint(viewX: Float, viewY: Float, minDistWorld: Float) {
        val lp = mapViewToPageLocal(viewX, viewY, activeGesturePageIndex)
        val last = lassoPointsLocal.lastOrNull()
        if (last == null || hypot(lp.x - last.x, lp.y - last.y) >= minDistWorld) {
            lassoPointsLocal.add(lp)
        }
    }

    private fun beginErasingAt(viewX: Float, viewY: Float, localX: Float, localY: Float) {
        activeGesture = ActiveStylusGesture.ERASING
        val pageId = activeGesturePageId
        onEraseStartCallback?.invoke(pageId)
        lastEraseLocalX = localX
        lastEraseLocalY = localY
        val radiusWorld = currentEraserRadiusWorld
        val cursorRadiusViewPx = (radiusWorld * currentZoomScale).coerceAtLeast(6f)
        onEraseSegmentCallback?.invoke(pageId, localX, localY, localX, localY, radiusWorld)
        finishedStrokesView.updateEraserCursor(
            visible = true,
            viewX = viewX,
            viewY = viewY,
            radiusViewPx = cursorRadiusViewPx,
        )
    }

    private fun processEraserMove(event: MotionEvent, pointerIndex: Int) {
        val pageId = activeGesturePageId
        val radiusWorld = currentEraserRadiusWorld
        val cursorRadiusViewPx = (radiusWorld * currentZoomScale).coerceAtLeast(6f)
        for (h in 0 until event.historySize) {
            val hp = mapViewToPageLocal(
                event.getHistoricalX(pointerIndex, h),
                event.getHistoricalY(pointerIndex, h),
                activeGesturePageIndex,
            )
            onEraseSegmentCallback?.invoke(pageId, lastEraseLocalX, lastEraseLocalY, hp.x, hp.y, radiusWorld)
            lastEraseLocalX = hp.x
            lastEraseLocalY = hp.y
        }
        val currViewX = event.getX(pointerIndex)
        val currViewY = event.getY(pointerIndex)
        val lp = mapViewToPageLocal(currViewX, currViewY, activeGesturePageIndex)
        onEraseSegmentCallback?.invoke(pageId, lastEraseLocalX, lastEraseLocalY, lp.x, lp.y, radiusWorld)
        lastEraseLocalX = lp.x
        lastEraseLocalY = lp.y

        finishedStrokesView.updateEraserCursor(
            visible = true,
            viewX = currViewX,
            viewY = currViewY,
            radiusViewPx = cursorRadiusViewPx,
        )
    }

    private fun endErasing() {
        finishedStrokesView.updateEraserCursor(visible = false)
        onEraseEndCallback?.invoke(activeGesturePageId)
    }

    private fun isShapeSnapEligibleTool(tool: ToolType): Boolean =
        tool == ToolType.PEN || tool == ToolType.SHAPE

    private fun appendShapeTrackingPoint(point: Offset) {
        val last = activeStrokePointsLocal.lastOrNull()
        if (last == null || hypot(point.x - last.x, point.y - last.y) >= SHAPE_MIN_POINT_STEP_WORLD) {
            activeStrokePointsLocal.add(point)
        }
    }

    private fun updateHoldAnchorAndResetTimerIfMoved(currentPoint: Offset) {
        val anchor = holdAnchorLocal
        if (anchor == null || hypot(currentPoint.x - anchor.x, currentPoint.y - anchor.y) >= HOLD_MOVEMENT_THRESHOLD_WORLD) {
            holdAnchorLocal = currentPoint
            removeCallbacks(holdSnapRunnable)
            postDelayed(holdSnapRunnable, HOLD_SNAP_DELAY_MS)
        }
    }

    private fun onDrawAndHoldTimerFired() {
        if (activeGesture != ActiveStylusGesture.DRAWING || activePointerId == MotionEvent.INVALID_POINTER_ID) {
            return
        }
        if (!isShapeSnapEligibleTool(activeDrawingToolAtStart)) return

        val recognized = ShapeRecognizer.recognize(activeStrokePointsLocal) ?: return
        val snappedStroke = ShapeStrokeBuilder.buildStroke(recognized, currentBrush) ?: return

        activeStrokeId?.let { id ->
            strokeIdToPageId.remove(id)
            inProgressStrokesView.cancelStroke(id, null)
        }
        activeStrokeId = null

        activeGesture = ActiveStylusGesture.SHAPE_HOLD_SNAPPED
        snappedHoldShape = recognized
        snappedHoldStroke = snappedStroke
        finishedStrokesView.updateStraightLinePreview(activeGesturePageIndex, snappedStroke)
        performLightSnapHaptic()
    }

    private fun resetShapeTracking() {
        removeCallbacks(holdSnapRunnable)
        activeStrokePointsLocal.clear()
        holdAnchorLocal = null
        snappedHoldShape = null
        snappedHoldStroke = null
    }

    private fun performLightSnapHaptic() {
        val feedback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        performHapticFeedback(feedback)
    }

    private fun reportTempEraser(active: Boolean) {
        if (lastReportedTempEraser != active) {
            lastReportedTempEraser = active
            onTempEraserChangedCallback?.invoke(active)
        }
    }

    companion object {
        private const val HOLD_SNAP_DELAY_MS = 450L
        private const val HOLD_MOVEMENT_THRESHOLD_WORLD = 8f
        private const val SHAPE_MIN_POINT_STEP_WORLD = 1.5f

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
