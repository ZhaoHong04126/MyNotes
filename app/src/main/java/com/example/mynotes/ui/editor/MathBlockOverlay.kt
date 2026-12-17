package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlin.math.roundToInt

/**
 * Renders persisted [MathBlock] formulas across all visible pages in the continuous vertical
 * document canvas, synchronized with [viewport]. Each block renders via `JLatexMathDrawable`
 * and supports dragging to reposition in page-local coordinates.
 */
@Composable
fun MathBlockOverlayLayer(
    pages: List<NotePage>,
    mathBlocksByPageId: Map<String, List<MathBlock>>,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    onMoveMathBlock: (pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) -> Unit,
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
            val pageBlocks = mathBlocksByPageId[page.id].orEmpty()
            pageBlocks.forEach { block ->
                var liveDragDeltaPx by remember(block.id, block.x, block.y) {
                    mutableStateOf(Offset.Zero)
                }
                var isDragging by remember(block.id) { mutableStateOf(false) }

                val renderedBitmap = rememberRenderedLatexBitmap(
                    latex = block.latex,
                    fontSizePx = block.fontSize.coerceAtLeast(64f),
                    colorArgb = block.textColorArgb,
                )

                val worldOrigin = DocumentLayout.pageLocalToWorld(block.x, block.y, pageIndex)
                val screenOrigin = viewport.worldToScreen(worldOrigin.x, worldOrigin.y)
                val screenX = screenOrigin.x + liveDragDeltaPx.x
                val screenY = screenOrigin.y + liveDragDeltaPx.y
                val widthDp = with(density) { (block.width * zoomScale).coerceAtLeast(48f).toDp() }
                val heightDp = with(density) { (block.height * zoomScale).coerceAtLeast(32f).toDp() }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(screenX.roundToInt(), screenY.roundToInt()) }
                        .size(width = widthDp, height = heightDp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isDragging) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .then(
                            if (isDragging) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(8.dp),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .pointerInput(block.id, zoomScale, block.x, block.y) {
                            detectDragGestures(
                                onDragStart = {
                                    isDragging = true
                                    liveDragDeltaPx = Offset.Zero
                                },
                                onDragCancel = {
                                    isDragging = false
                                    liveDragDeltaPx = Offset.Zero
                                },
                                onDragEnd = {
                                    val finalLocalX = block.x + liveDragDeltaPx.x / zoomScale
                                    val finalLocalY = block.y + liveDragDeltaPx.y / zoomScale
                                    isDragging = false
                                    liveDragDeltaPx = Offset.Zero
                                    onMoveMathBlock(page.id, block.id, finalLocalX, finalLocalY)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    liveDragDeltaPx += dragAmount
                                },
                            )
                        }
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
