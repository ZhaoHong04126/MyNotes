package com.example.mynotes.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlin.math.roundToInt

/**
 * Renders persisted [MathBlock] formulas across all visible pages in the continuous vertical
 * document canvas, synchronized with [viewport]. Each block renders via `JLatexMathDrawable`,
 * supports dragging to reposition in page-local coordinates, and tapping to inspect/edit/copy.
 */
@Composable
fun MathBlockOverlayLayer(
    pages: List<NotePage>,
    mathBlocksByPageId: Map<String, List<MathBlock>>,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    onTapMathBlock: (MathBlock) -> Unit,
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
                        .pointerInput(block.id) {
                            detectTapGestures(
                                onTap = { onTapMathBlock(block) },
                            )
                        }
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

/**
 * Material 3 dialog allowing the user to inspect, live-preview, edit, copy, or delete a [MathBlock].
 */
@Composable
fun MathBlockEditDialog(
    block: MathBlock,
    onDismiss: () -> Unit,
    onSaveLatex: (blockId: String, updatedLatex: String) -> Unit,
    onDeleteBlock: (blockId: String) -> Unit,
    onCopiedToClipboard: () -> Unit,
) {
    val context = LocalContext.current
    var draftLatex by remember(block.id, block.latex) { mutableStateOf(block.latex) }
    val previewBitmap = rememberRenderedLatexBitmap(
        latex = draftLatex,
        fontSizePx = 72f,
        colorArgb = block.textColorArgb,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Math Formula (LaTeX)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Live JLatexMath preview surface
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp, max = 160.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFFAF9F5),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Live LaTeX Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.heightIn(max = 132.dp),
                            )
                        } else {
                            Text(
                                text = if (draftLatex.isBlank()) {
                                    "Enter a LaTeX expression below"
                                } else {
                                    "Unable to render LaTeX preview"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = draftLatex,
                    onValueChange = { draftLatex = it },
                    label = { Text("LaTeX Source") },
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                    ),
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            copyTextToClipboard(context, draftLatex)
                            onCopiedToClipboard()
                        },
                        enabled = draftLatex.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(" Copy LaTeX", maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = { onDeleteBlock(block.id) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(" Delete", color = MaterialTheme.colorScheme.error, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = draftLatex.isNotBlank(),
                onClick = { onSaveLatex(block.id, draftLatex.trim()) },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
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

private fun copyTextToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("LaTeX Formula", text))
}
