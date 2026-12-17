package com.example.mynotes.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ocr.TextRecognitionLanguage
import kotlin.math.roundToInt

/**
 * Renders persisted printed [TextBlock] items across all visible pages in the continuous vertical
 * document canvas, synchronized 1:1 with [viewport]. Each block blends seamlessly onto the paper
 * when idle, supports dragging to reposition in page-local coordinates, and tapping to edit,
 * adjust font size, copy, or delete.
 */
@Composable
fun TextBlockOverlayLayer(
    pages: List<NotePage>,
    textBlocksByPageId: Map<String, List<TextBlock>>,
    viewport: CanvasViewportTransform,
    viewportHeightPx: Float,
    onTapTextBlock: (TextBlock) -> Unit,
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
                        .pointerInput(block.id) {
                            detectTapGestures(
                                onTap = { onTapTextBlock(block) },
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
                        text = block.text,
                        color = Color(block.color),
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
 * Material 3 dialog allowing the user to edit recognized printed text, adjust its font size,
 * copy text to the clipboard, or delete the [TextBlock].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextBlockEditDialog(
    block: TextBlock,
    candidates: List<String> = emptyList(),
    selectedLanguage: TextRecognitionLanguage = TextRecognitionLanguage.AUTO,
    onSelectLanguage: (TextRecognitionLanguage) -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (blockId: String, updatedText: String, updatedFontSize: Float) -> Unit,
    onDeleteBlock: (blockId: String) -> Unit,
    onCopiedToClipboard: () -> Unit,
) {
    val context = LocalContext.current
    var draftText by remember(block.id, block.text) { mutableStateOf(block.text) }
    var draftFontSize by remember(block.id, block.fontSize) {
        mutableFloatStateOf(block.fontSize.coerceIn(MIN_TEXT_FONT_SIZE, MAX_TEXT_FONT_SIZE))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("編輯文字區塊") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    label = { Text("辨識文字內容") },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (candidates.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "其他辨識候選",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            candidates.take(6).forEach { candidate ->
                                FilterChip(
                                    selected = draftText.trim() == candidate,
                                    onClick = { draftText = candidate },
                                    label = { Text(candidate) },
                                )
                            }
                        }
                    }
                }

                // Recognition language preference
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "預設辨識語系",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextRecognitionLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = selectedLanguage == lang,
                                onClick = { onSelectLanguage(lang) },
                                label = { Text(lang.displayName) },
                            )
                        }
                    }
                }

                // Font Size Control
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "字體大小",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${draftFontSize.roundToInt()} pt",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = draftFontSize,
                            onValueChange = { draftFontSize = it },
                            valueRange = MIN_TEXT_FONT_SIZE..MAX_TEXT_FONT_SIZE,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("小" to 30f, "中" to 44f, "大" to 64f).forEach { (label, size) ->
                                FilterChip(
                                    selected = kotlin.math.abs(draftFontSize - size) < 4f,
                                    onClick = { draftFontSize = size },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            copyPlainTextToClipboard(context, draftText)
                            onCopiedToClipboard()
                        },
                        enabled = draftText.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(" 複製文字", maxLines = 1)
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
                        Text(" 刪除", color = MaterialTheme.colorScheme.error, maxLines = 1)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = draftText.isNotBlank(),
                onClick = { onSave(block.id, draftText.trim(), draftFontSize) },
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

private const val MIN_TEXT_FONT_SIZE = 20f
private const val MAX_TEXT_FONT_SIZE = 96f

private fun copyPlainTextToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Recognized Text", text))
}
