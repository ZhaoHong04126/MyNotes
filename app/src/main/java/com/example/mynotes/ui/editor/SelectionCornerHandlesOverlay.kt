package com.example.mynotes.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.ResizeCorner
import com.example.mynotes.engine.ink.ResizePreviewTransform
import com.example.mynotes.engine.ink.SelectionResizeTransform
import com.example.mynotes.engine.ink.WorldBounds
import kotlin.math.roundToInt

/**
 * Renders 4 circular white-filled, blue-bordered corner resize handles directly on the 4 corners
 * of a selected formula block, text block, or lasso bounding box (matching Samsung Notes /
 * GoodNotes). Dragging any corner scales the selection proportionally around the opposite corner
 * in real time with both S Pen and finger.
 */
@Composable
fun SelectionCornerHandlesOverlay(
    boundsLocal: WorldBounds,
    pageIndex: Int,
    viewport: CanvasViewportTransform,
    liveDragOffsetLocal: Offset = Offset.Zero,
    liveResizePreview: ResizePreviewTransform? = null,
    boxOutsetPx: Float = 0f,
    minWidthLocal: Float = SelectionResizeTransform.DEFAULT_MIN_WIDTH,
    minHeightLocal: Float = SelectionResizeTransform.DEFAULT_MIN_HEIGHT,
    onResizePreview: (ResizePreviewTransform?) -> Unit,
    onResizeCommit: (ResizePreviewTransform) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val hitTargetDp = 36.dp
    val hitTargetHalfPx = with(density) { (hitTargetDp / 2).toPx() }
    val zoomScale = viewport.scale.coerceAtLeast(0.05f)

    val latestBounds by rememberUpdatedState(boundsLocal)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestOnPreview by rememberUpdatedState(onResizePreview)
    val latestOnCommit by rememberUpdatedState(onResizeCommit)

    val displayBounds = liveResizePreview?.resizedBounds
        ?: boundsLocal.offset(liveDragOffsetLocal.x, liveDragOffsetLocal.y)

    val worldTopLeft = DocumentLayout.pageLocalToWorld(displayBounds.left, displayBounds.top, pageIndex)
    val worldBottomRight = DocumentLayout.pageLocalToWorld(displayBounds.right, displayBounds.bottom, pageIndex)
    val screenTopLeft = viewport.worldToScreen(worldTopLeft.x, worldTopLeft.y)
    val screenBottomRight = viewport.worldToScreen(worldBottomRight.x, worldBottomRight.y)

    val leftPx = screenTopLeft.x - boxOutsetPx
    val topPx = screenTopLeft.y - boxOutsetPx
    val rightPx = screenBottomRight.x + boxOutsetPx
    val bottomPx = screenBottomRight.y + boxOutsetPx

    Box(modifier = modifier.fillMaxSize()) {
        val corners = listOf(
            ResizeCorner.TOP_LEFT to Offset(leftPx, topPx),
            ResizeCorner.TOP_RIGHT to Offset(rightPx, topPx),
            ResizeCorner.BOTTOM_LEFT to Offset(leftPx, bottomPx),
            ResizeCorner.BOTTOM_RIGHT to Offset(rightPx, bottomPx),
        )

        for ((corner, screenPos) in corners) {
            var isDraggingCorner by remember(corner) { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (screenPos.x - hitTargetHalfPx).roundToInt(),
                            y = (screenPos.y - hitTargetHalfPx).roundToInt(),
                        )
                    }
                    .size(hitTargetDp)
                    .pointerInput(corner, pageIndex, minWidthLocal, minHeightLocal) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val pointerId = down.id
                            down.consume()

                            val startBounds = latestBounds
                            var totalDeltaPx = Offset.Zero
                            var lastTransform: ResizePreviewTransform? = null
                            isDraggingCorner = true

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                        ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    val step = change.positionChange()
                                    if (step != Offset.Zero) {
                                        change.consume()
                                        totalDeltaPx += step
                                        val scaleFactor = latestZoom
                                        val transform = SelectionResizeTransform.computeResize(
                                            initialBounds = startBounds,
                                            corner = corner,
                                            dragDeltaLocalX = totalDeltaPx.x / scaleFactor,
                                            dragDeltaLocalY = totalDeltaPx.y / scaleFactor,
                                            minWidth = minWidthLocal,
                                            minHeight = minHeightLocal,
                                        )
                                        lastTransform = transform
                                        latestOnPreview(transform)
                                    }
                                }

                                isDraggingCorner = false
                                latestOnPreview(null)
                                if (lastTransform != null) {
                                    latestOnCommit(lastTransform)
                                }
                            } finally {
                                if (isDraggingCorner) {
                                    isDraggingCorner = false
                                    latestOnPreview(null)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val dotSize = if (isDraggingCorner) 14.dp else 11.dp
                Box(
                    modifier = Modifier
                        .size(dotSize)
                        .shadow(elevation = 2.dp, shape = CircleShape)
                        .background(Color.White, CircleShape)
                        .border(
                            width = 1.75.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = CircleShape,
                        ),
                )
            }
        }
    }
}
