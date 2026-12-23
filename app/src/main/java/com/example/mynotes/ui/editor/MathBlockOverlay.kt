package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.ResizePreviewTransform
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlin.math.roundToInt

/**
 * Renders persisted [MathBlock] formulas across all visible pages in the continuous vertical
 * document canvas, synchronized with [viewport]. Each block renders via `JLatexMathDrawable`,
 * opens its floating action bar on tap (Cut/Copy/Paste/Edit/Style/Delete), and supports smooth
 * drag-to-reposition in page-local coordinates.
 */
@Composable
fun MathBlockOverlayLayer(
    pages: List<NotePage>,
    mathBlocksByPageId: Map<String, List<MathBlock>>,
    selectedBlock: SelectedBlockRef?,
    activeTool: ToolType,
    lassoSelectionPageId: String?,
    lassoSelectedBlockIds: Set<String>,
    liveSelectionDragOffsetLocal: Offset,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    onSelectMathBlock: (pageId: String, blockId: String) -> Unit,
    onMoveMathBlock: (pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) -> Unit,
    modifier: Modifier = Modifier,
    isReadingMode: Boolean = false,
    liveSingleBlockResize: ResizePreviewTransform? = null,
    liveLassoResize: ResizePreviewTransform? = null,
    onLiveDragOffsetLocal: (Offset) -> Unit = {},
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
            val pageBlocks = mathBlocksByPageId[page.id].orEmpty()
            pageBlocks.forEach { block ->
                val isSingleSelected = selectedBlock?.kind == SelectedBlockKind.MATH &&
                    selectedBlock.pageId == page.id &&
                    selectedBlock.blockId == block.id
                val isLassoSelected = lassoSelectionPageId == page.id &&
                    block.id in lassoSelectedBlockIds
                val allowDirectPointerInput = !isReadingMode && activeTool != ToolType.LASSO && !isLassoSelected

                var liveDragDeltaPx by remember(block.id, block.x, block.y) {
                    mutableStateOf(Offset.Zero)
                }
                var isDragging by remember(block.id) { mutableStateOf(false) }

                val renderedBitmap = rememberRenderedLatexBitmap(
                    latex = block.latex,
                    fontSizePx = block.fontSize.coerceAtLeast(64f),
                    colorArgb = block.textColorArgb,
                )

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
                val displayWidthLocal = if (activeResize != null) block.width * activeResize.scale else block.width
                val displayHeightLocal = if (activeResize != null) block.height * activeResize.scale else block.height

                val worldOrigin = DocumentLayout.pageLocalToWorld(
                    localX = displayLocalX,
                    localY = displayLocalY,
                    pageIndex = pageIndex,
                )
                val screenOrigin = viewport.worldToScreen(worldOrigin.x, worldOrigin.y)
                val screenX = screenOrigin.x + liveDragDeltaPx.x
                val screenY = screenOrigin.y + liveDragDeltaPx.y
                val widthDp = with(density) { (displayWidthLocal * zoomScale).coerceAtLeast(32f).toDp() }
                val heightDp = with(density) { (displayHeightLocal * zoomScale).coerceAtLeast(24f).toDp() }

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
                                            onSelectMathBlock(page.id, block.id)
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
                                    onMoveMathBlock(page.id, block.id, finalLocalX, finalLocalY)
                                } else {
                                    onSelectMathBlock(page.id, block.id)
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
                        .size(width = widthDp, height = heightDp)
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
                        .padding(4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (renderedBitmap != null) {
                        Image(
                            bitmap = renderedBitmap.asImageBitmap(),
                            contentDescription = "LaTeX: ${block.latex}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = block.latex,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberRenderedLatexBitmap(
    latex: String,
    fontSizePx: Float,
    colorArgb: Int,
): Bitmap? {
    val bitmap = remember(latex, fontSizePx, colorArgb) {
        LatexDrawableRenderer.renderToBitmap(
            latex = latex,
            textSizePx = fontSizePx,
            colorArgb = colorArgb,
            paddingPx = 10,
            backgroundColorArgb = android.graphics.Color.TRANSPARENT,
        )
    }
    DisposableEffect(bitmap) {
        onDispose {
            bitmap?.recycle()
        }
    }
    return bitmap
}
