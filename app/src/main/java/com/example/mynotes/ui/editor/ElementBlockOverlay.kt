package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.ResizePreviewTransform
import com.example.mynotes.engine.ink.WorldBounds
import kotlin.math.roundToInt

/**
 * Renders all visible [ElementBlock] instances inside the unified **Page World Coordinate System**
 * (right above the white page template background and strictly BELOW Jetpack Ink strokes, so
 * users can draw and annotate right over sticky notes, axes, and diagrams).
 */
@Composable
fun ElementBlockCanvasLayer(
    pages: List<NotePage>,
    elementBlocksByPageId: Map<String, List<ElementBlock>>,
    selectedElementPageId: String?,
    selectedElementBlockId: String?,
    liveDragOffsetLocal: Offset,
    liveResizePreview: ResizePreviewTransform?,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    loadBitmap: suspend (String?) -> Bitmap?,
    getCachedBitmap: (String?) -> Bitmap?,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val zoomScale = viewport.scale
    val visibleRange = DocumentLayout.visiblePageRange(
        viewport = viewport,
        viewportHeightPx = viewportHeightPx,
        pageCount = pages.size,
        prefetchMarginPages = 0,
    )

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        for (pageIndex in visibleRange) {
            val page = pages.getOrNull(pageIndex) ?: continue
            val pageElements = elementBlocksByPageId[page.id].orEmpty()
            if (pageElements.isEmpty()) continue

            // Clip each page's placed elements cleanly inside its A4 sheet bounds
            val pageTopLeft = viewport.worldToScreen(0f, DocumentLayout.pageTopWorld(pageIndex))
            val pageW = with(density) { (DocumentLayout.PAGE_WIDTH_WORLD * zoomScale).toDp() }
            val pageH = with(density) { (DocumentLayout.PAGE_HEIGHT_WORLD * zoomScale).toDp() }

            Box(
                modifier = Modifier
                    .offset { IntOffset(pageTopLeft.x.roundToInt(), pageTopLeft.y.roundToInt()) }
                    .size(width = pageW, height = pageH)
                    .clipToBounds(),
            ) {
                pageElements.forEach { block ->
                    val isSelected = selectedElementPageId == page.id &&
                        selectedElementBlockId == block.id
                    val activeResize = if (isSelected) liveResizePreview else null
                    val displayLocalX = when {
                        activeResize != null -> activeResize.mapX(block.x)
                        isSelected -> block.x + liveDragOffsetLocal.x
                        else -> block.x
                    }
                    val displayLocalY = when {
                        activeResize != null -> activeResize.mapY(block.y)
                        isSelected -> block.y + liveDragOffsetLocal.y
                        else -> block.y
                    }
                    val displayW = if (activeResize != null) block.width * activeResize.scale else block.width
                    val displayH = if (activeResize != null) block.height * activeResize.scale else block.height

                    val leftPx = displayLocalX * zoomScale
                    val topPx = displayLocalY * zoomScale
                    val widthDp = with(density) { (displayW * zoomScale).coerceAtLeast(16f).toDp() }
                    val heightDp = with(density) { (displayH * zoomScale).coerceAtLeast(16f).toDp() }

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                            .size(width = widthDp, height = heightDp)
                            .graphicsLayer {
                                rotationZ = block.rotation
                            },
                    ) {
                        ElementAssetPreviewGraphic(
                            presetKey = block.presetKey,
                            filePath = block.filePath,
                            contentDescription = "Element ${block.assetId}",
                            loadBitmap = loadBitmap,
                            getCachedBitmap = getCachedBitmap,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive overlay shown above the ink canvas while an [ElementBlock] is selected:
 * - Subtle dashed selection frame
 * - Drag-inside-frame to reposition smoothly in real time (commits on pointer release)
 * - 4 circular corner resize handles (reusing [SelectionCornerHandlesOverlay])
 * - Floating contextual pill with **刪除**, **複製**, and **縮放**
 */
@Composable
fun ElementBlockSelectionOverlay(
    element: ElementBlock,
    pageIndex: Int,
    viewport: CanvasViewportTransform,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    liveDragOffsetLocal: Offset,
    liveResizePreview: ResizePreviewTransform?,
    onLiveDragOffsetChange: (Offset) -> Unit,
    onMoveCommit: (newLocalX: Float, newLocalY: Float) -> Unit,
    onResizePreviewChange: (ResizePreviewTransform?) -> Unit,
    onResizeCommit: (ResizePreviewTransform) -> Unit,
    onDuplicate: () -> Unit,
    onApplyScaleFactor: (Float) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val zoomScale = viewport.scale.coerceAtLeast(0.05f)
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestElement by rememberUpdatedState(element)
    val latestOnDragChange by rememberUpdatedState(onLiveDragOffsetChange)
    val latestOnMoveCommit by rememberUpdatedState(onMoveCommit)

    val displayBounds = liveResizePreview?.resizedBounds ?: WorldBounds(
        left = element.x + liveDragOffsetLocal.x,
        top = element.y + liveDragOffsetLocal.y,
        right = element.x + liveDragOffsetLocal.x + element.width,
        bottom = element.y + liveDragOffsetLocal.y + element.height,
    )

    val worldTopLeft = DocumentLayout.pageLocalToWorld(displayBounds.left, displayBounds.top, pageIndex)
    val worldBottomRight = DocumentLayout.pageLocalToWorld(displayBounds.right, displayBounds.bottom, pageIndex)
    val screenTopLeft = viewport.worldToScreen(worldTopLeft.x, worldTopLeft.y)
    val screenBottomRight = viewport.worldToScreen(worldBottomRight.x, worldBottomRight.y)

    val boxWidthDp = with(density) { (screenBottomRight.x - screenTopLeft.x).coerceAtLeast(24f).toDp() }
    val boxHeightDp = with(density) { (screenBottomRight.y - screenTopLeft.y).coerceAtLeast(24f).toDp() }
    val primaryColor = MaterialTheme.colorScheme.primary

    Box(modifier = modifier.fillMaxSize()) {
        // Drag-to-move hit region with subtle dashed frame
        Box(
            modifier = Modifier
                .offset { IntOffset(screenTopLeft.x.roundToInt(), screenTopLeft.y.roundToInt()) }
                .size(width = boxWidthDp, height = boxHeightDp)
                .pointerInput(element.id, pageIndex) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        var totalDeltaPx = Offset.Zero
                        var dragging = false
                        down.consume()

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val step = change.positionChange()
                                if (step != Offset.Zero) {
                                    totalDeltaPx += step
                                    if (!dragging && totalDeltaPx.getDistance() >= touchSlop) {
                                        dragging = true
                                    }
                                    if (dragging) {
                                        change.consume()
                                        val z = latestZoom
                                        latestOnDragChange(Offset(totalDeltaPx.x / z, totalDeltaPx.y / z))
                                    }
                                }
                            }
                            if (dragging) {
                                val el = latestElement
                                val z = latestZoom
                                val finalX = (el.x + totalDeltaPx.x / z)
                                    .coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - el.width).coerceAtLeast(0f))
                                val finalY = (el.y + totalDeltaPx.y / z)
                                    .coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - el.height).coerceAtLeast(0f))
                                latestOnDragChange(Offset.Zero)
                                latestOnMoveCommit(finalX, finalY)
                            }
                        } finally {
                            if (dragging) {
                                latestOnDragChange(Offset.Zero)
                            }
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.08f),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                drawRoundRect(
                    color = primaryColor,
                    cornerRadius = CornerRadius(6f, 6f),
                    style = ComposeStroke(
                        width = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f), 0f),
                    ),
                )
            }
        }

        // 4 circular corner resize handles
        val initialBounds = WorldBounds(
            left = element.x,
            top = element.y,
            right = element.x + element.width,
            bottom = element.y + element.height,
        )
        SelectionCornerHandlesOverlay(
            boundsLocal = initialBounds,
            pageIndex = pageIndex,
            viewport = viewport,
            liveDragOffsetLocal = liveDragOffsetLocal,
            liveResizePreview = liveResizePreview,
            boxOutsetPx = 0f,
            minWidthLocal = 40f,
            minHeightLocal = 40f,
            onResizePreview = onResizePreviewChange,
            onResizeCommit = onResizeCommit,
            modifier = Modifier.fillMaxSize(),
        )

        // Small floating action pill: 複製 | 縮放 | 刪除
        var actionBarSize by remember { mutableStateOf(IntSize.Zero) }
        val barWidthPx = if (actionBarSize.width > 0) actionBarSize.width.toFloat() else with(density) { 176.dp.toPx() }
        val barHeightPx = if (actionBarSize.height > 0) actionBarSize.height.toFloat() else with(density) { 44.dp.toPx() }
        val marginPx = with(density) { 12.dp.toPx() }

        val centerScreenX = (screenTopLeft.x + screenBottomRight.x) * 0.5f
        val clampedX = (centerScreenX - barWidthPx * 0.5f)
            .coerceIn(marginPx, (viewportWidthPx - barWidthPx - marginPx).coerceAtLeast(marginPx))
        val aboveY = screenTopLeft.y - barHeightPx - marginPx
        val desiredY = if (aboveY >= marginPx) aboveY else screenBottomRight.y + marginPx
        val clampedY = desiredY.coerceIn(
            marginPx,
            (viewportHeightPx - barHeightPx - marginPx).coerceAtLeast(marginPx),
        )

        ElementFloatingActionPill(
            onDuplicate = onDuplicate,
            onApplyScaleFactor = onApplyScaleFactor,
            onDelete = onDelete,
            modifier = Modifier
                .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                .onSizeChanged { actionBarSize = it },
        )
    }
}

@Composable
private fun ElementFloatingActionPill(
    onDuplicate: () -> Unit,
    onApplyScaleFactor: (Float) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var scaleMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // 複製 (Duplicate)
            ToolbarHoverTooltip(label = "複製", showAbove = true) {
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "複製",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // 縮放 (Quick scale menu)
            Box {
                ToolbarHoverTooltip(label = "縮放", showAbove = true, hoverEnabled = !scaleMenuExpanded) {
                    IconButton(
                        onClick = { scaleMenuExpanded = true },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ZoomIn,
                            contentDescription = "縮放",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = scaleMenuExpanded,
                    onDismissRequest = { scaleMenuExpanded = false },
                    offset = DpOffset(x = (-48).dp, y = 6.dp),
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val presets = listOf(0.75f to "75%", 1.0f to "100%", 1.25f to "125%", 1.5f to "150%")
                        presets.forEach { (factor, label) ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.clickable {
                                    scaleMenuExpanded = false
                                    onApplyScaleFactor(factor)
                                },
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(2.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            )
            Spacer(modifier = Modifier.width(2.dp))

            // 刪除 (Delete)
            ToolbarHoverTooltip(label = "刪除", showAbove = true) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "刪除",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}
