package com.example.mynotes.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import kotlin.math.roundToInt

/**
 * Renders persisted printed [TextBlock] items across all visible pages in the continuous vertical
 * document canvas, synchronized 1:1 with [viewport]. Each block blends seamlessly onto the paper
 * when idle and supports dragging to reposition in page-local coordinates.
 */
@Composable
fun TextBlockOverlayLayer(
    pages: List<NotePage>,
    textBlocksByPageId: Map<String, List<TextBlock>>,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    onMoveTextBlock: (pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) -> Unit,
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
                var liveDragDeltaPx by remember(block.id, block.x, block.y) {
                    mutableStateOf(Offset.Zero)
                }
                var isDragging by remember(block.id) { mutableStateOf(false) }

                val worldOrigin = DocumentLayout.pageLocalToWorld(block.x, block.y, pageIndex)
                val screenOrigin = viewport.worldToScreen(worldOrigin.x, worldOrigin.y)
                val screenX = screenOrigin.x + liveDragDeltaPx.x
                val screenY = screenOrigin.y + liveDragDeltaPx.y

                val minWidthDp = with(density) { (block.width * zoomScale).coerceAtLeast(48f).toDp() }
                val maxWidthDp = with(density) {
                    ((DocumentLayout.PAGE_WIDTH_WORLD - block.x).coerceAtLeast(block.width) * zoomScale)
                        .coerceAtLeast(64f)
                        .toDp()
                }
                val minHeightDp = with(density) { (block.height * zoomScale).coerceAtLeast(28f).toDp() }
                val scaledFontSizeSp = with(density) { (block.fontSize * zoomScale).coerceAtLeast(8f).toSp() }
                val scaledLineHeightSp = with(density) {
                    (block.fontSize * zoomScale * 1.22f).coerceAtLeast(10f).toSp()
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(screenX.roundToInt(), screenY.roundToInt()) }
                        .widthIn(min = minWidthDp, max = maxWidthDp)
                        .heightIn(min = minHeightDp)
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
                                    val finalLocalX = (block.x + liveDragDeltaPx.x / zoomScale)
                                        .coerceIn(0f, DocumentLayout.PAGE_WIDTH_WORLD - 32f)
                                    val finalLocalY = (block.y + liveDragDeltaPx.y / zoomScale)
                                        .coerceIn(0f, DocumentLayout.PAGE_HEIGHT_WORLD - 32f)
                                    isDragging = false
                                    liveDragDeltaPx = Offset.Zero
                                    onMoveTextBlock(page.id, block.id, finalLocalX, finalLocalY)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    liveDragDeltaPx += dragAmount
                                },
                            )
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = buildColoredAnnotatedString(
                            text = block.text,
                            defaultColorArgb = block.color,
                            colorSpans = block.colorSpans,
                        ),
                        style = TextStyle(
                            fontSize = scaledFontSizeSp,
                            lineHeight = scaledLineHeightSp,
                            fontWeight = FontWeight.Normal,
                        ),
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
