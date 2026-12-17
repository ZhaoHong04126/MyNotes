package com.example.mynotes.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.ResizePreviewTransform
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Renders persisted printed [TextBlock] items across all visible pages in the continuous vertical
 * document canvas, synchronized 1:1 with [viewport]. Each block blends seamlessly onto the paper
 * when idle, opens its floating action bar on tap (Cut/Copy/Paste/Edit/Style/Delete), and
 * supports smooth drag-to-reposition in page-local coordinates.
 */
@Composable
fun TextBlockOverlayLayer(
    pages: List<NotePage>,
    textBlocksByPageId: Map<String, List<TextBlock>>,
    selectedBlock: SelectedBlockRef?,
    activeTool: ToolType,
    isReadingMode: Boolean = false,
    lassoSelectionPageId: String?,
    lassoSelectedBlockIds: Set<String>,
    liveSelectionDragOffsetLocal: Offset,
    liveSingleBlockResize: ResizePreviewTransform? = null,
    liveLassoResize: ResizePreviewTransform? = null,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    onSelectTextBlock: (pageId: String, blockId: String) -> Unit,
    onMoveTextBlock: (pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) -> Unit,
    onLiveDragOffsetLocal: (Offset) -> Unit = {},
    onMeasuredSizeLocal: (pageId: String, blockId: String, widthLocal: Float, heightLocal: Float) -> Unit = { _, _, _, _ -> },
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
            val pageBlocks = textBlocksByPageId[page.id].orEmpty()
            pageBlocks.forEach { block ->
                val isSingleSelected = selectedBlock?.kind == SelectedBlockKind.TEXT &&
                    selectedBlock.pageId == page.id &&
                    selectedBlock.blockId == block.id
                val isLassoSelected = lassoSelectionPageId == page.id &&
                    block.id in lassoSelectedBlockIds
                val allowDirectPointerInput = !isReadingMode && activeTool != ToolType.LASSO && !isLassoSelected

                var liveDragDeltaPx by remember(block.id, block.x, block.y) {
                    mutableStateOf(Offset.Zero)
                }
                var isDragging by remember(block.id) { mutableStateOf(false) }
                var lastMeasuredPx by remember(block.id) { mutableStateOf(IntSize.Zero) }

                val activeResize = when {
                    isSingleSelected && liveSingleBlockResize != null -> liveSingleBlockResize
                    isLassoSelected && liveLassoResize != null -> liveLassoResize
                    else -> null
                }
                val displayLocalX = when {
                    activeResize != null -> activeResize.mapX(block.x)
                    isLassoSelected -> block.x + liveSelectionDragOffsetLocal.x
                    else -> block.x
                }
                val displayLocalY = when {
                    activeResize != null -> activeResize.mapY(block.y)
                    isLassoSelected -> block.y + liveSelectionDragOffsetLocal.y
                    else -> block.y
                }
                val resizeScale = activeResize?.scale ?: 1f
                val displayFontSizeLocal = (block.fontSize * resizeScale).coerceIn(16f, 180f)

                val worldOrigin = DocumentLayout.pageLocalToWorld(
                    localX = displayLocalX,
                    localY = displayLocalY,
                    pageIndex = pageIndex,
                )
                val screenOrigin = viewport.worldToScreen(worldOrigin.x, worldOrigin.y)
                val screenX = screenOrigin.x + liveDragDeltaPx.x
                val screenY = screenOrigin.y + liveDragDeltaPx.y

                val maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - displayLocalX).coerceAtLeast(64f)
                val maxWidthDp = with(density) { (maxWidthWorld * zoomScale).coerceAtLeast(64f).toDp() }
                val minWidthDp = with(density) { (24f * zoomScale).coerceAtLeast(16f).toDp() }
                val minHeightDp = with(density) { (20f * zoomScale).coerceAtLeast(16f).toDp() }
                val padHorizontalDp = with(density) { (TEXT_BLOCK_PAD_H_WORLD * zoomScale).coerceAtLeast(2f).toDp() }
                val padVerticalDp = with(density) { (TEXT_BLOCK_PAD_V_WORLD * zoomScale).coerceAtLeast(1f).toDp() }
                val scaledFontSizePx = (displayFontSizeLocal * zoomScale).coerceAtLeast(10f)

                LaunchedEffect(
                    page.id,
                    block.id,
                    lastMeasuredPx,
                    zoomScale,
                    isDragging,
                    activeResize == null,
                ) {
                    if (!isDragging && activeResize == null && zoomScale >= 0.1f &&
                        lastMeasuredPx.width > 0 && lastMeasuredPx.height > 0
                    ) {
                        val measuredWidthLocal = (lastMeasuredPx.width / zoomScale)
                            .coerceIn(24f, DocumentLayout.PAGE_WIDTH_WORLD)
                        val measuredHeightLocal = (lastMeasuredPx.height / zoomScale)
                            .coerceIn(20f, DocumentLayout.PAGE_HEIGHT_WORLD)
                        if (abs(measuredWidthLocal - block.width) > MEASURED_SIZE_SYNC_EPSILON_WORLD ||
                            abs(measuredHeightLocal - block.height) > MEASURED_SIZE_SYNC_EPSILON_WORLD
                        ) {
                            onMeasuredSizeLocal(
                                page.id,
                                block.id,
                                measuredWidthLocal,
                                measuredHeightLocal,
                            )
                        }
                    }
                }

                val pointerModifier = if (allowDirectPointerInput) {
                    Modifier.pointerInput(block.id, zoomScale, block.x, block.y) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val pointerId = down.id
                            var totalDelta = Offset.Zero
                            var dragging = false
                            down.consume()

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
                                        totalDelta += step
                                        if (!dragging && totalDelta.getDistance() >= touchSlop) {
                                            dragging = true
                                            isDragging = true
                                            onSelectTextBlock(page.id, block.id)
                                        }
                                        if (dragging) {
                                            change.consume()
                                            liveDragDeltaPx = totalDelta
                                            onLiveDragOffsetLocal(
                                                Offset(totalDelta.x / zoomScale, totalDelta.y / zoomScale),
                                            )
                                        }
                                    }
                                }

                                if (dragging) {
                                    val finalLocalX = (block.x + totalDelta.x / zoomScale)
                                        .coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - 32f).coerceAtLeast(0f))
                                    val finalLocalY = (block.y + totalDelta.y / zoomScale)
                                        .coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - 32f).coerceAtLeast(0f))
                                    isDragging = false
                                    liveDragDeltaPx = Offset.Zero
                                    onLiveDragOffsetLocal(Offset.Zero)
                                    onMoveTextBlock(page.id, block.id, finalLocalX, finalLocalY)
                                } else {
                                    onSelectTextBlock(page.id, block.id)
                                }
                            } finally {
                                if (isDragging) {
                                    isDragging = false
                                    liveDragDeltaPx = Offset.Zero
                                    onLiveDragOffsetLocal(Offset.Zero)
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(screenX.roundToInt(), screenY.roundToInt()) }
                        .widthIn(min = minWidthDp, max = maxWidthDp)
                        .heightIn(min = minHeightDp)
                        .onSizeChanged { measuredPx ->
                            lastMeasuredPx = measuredPx
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            when {
                                isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
                                isSingleSelected || isLassoSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.14f)
                                else -> Color.Transparent
                            },
                        )
                        .then(
                            if (isSingleSelected || isDragging) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(8.dp),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .then(pointerModifier)
                        .padding(horizontal = padHorizontalDp, vertical = padVerticalDp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    InlineMathTextView(
                        content = block.text,
                        fontSizePx = scaledFontSizePx,
                        colorArgb = block.color,
                        colorSpans = block.colorSpans,
                        lineHeightMultiplier = 1.22f,
                        wrapLines = true,
                    )
                }
            }
        }
    }
}

/**
 * Builds a Compose [AnnotatedString] applying [defaultColorArgb] as the base ink color and
 * overlaying each per-segment [ColoredTextSpan] so multi-color handwritten sentences render
 * with exact per-word colors.
 */
internal fun buildColoredAnnotatedString(
    text: String,
    defaultColorArgb: Int,
    colorSpans: List<ColoredTextSpan>,
): AnnotatedString = buildAnnotatedString {
    append(text)
    addStyle(
        style = SpanStyle(color = Color(defaultColorArgb)),
        start = 0,
        end = text.length,
    )
    for (span in colorSpans) {
        val safeStart = span.start.coerceIn(0, text.length)
        val safeEnd = span.end.coerceIn(0, text.length)
        if (safeEnd > safeStart) {
            addStyle(
                style = SpanStyle(color = Color(span.colorArgb)),
                start = safeStart,
                end = safeEnd,
            )
        }
    }
}

internal const val TEXT_BLOCK_PAD_H_WORLD = 8f
internal const val TEXT_BLOCK_PAD_V_WORLD = 4f
internal const val MEASURED_SIZE_SYNC_EPSILON_WORLD = 3f
