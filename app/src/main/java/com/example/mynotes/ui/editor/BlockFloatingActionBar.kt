package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.engine.ocr.LatexDrawableRenderer

/**
 * Compact floating contextual action bar displayed above any tapped/selected
 * [com.example.mynotes.domain.model.MathBlock] or [com.example.mynotes.domain.model.TextBlock]:
 * `剪下 | 複製 | 貼上 | 編輯 | 刪除`.
 */
@Composable
fun BlockFloatingActionBar(
    kind: SelectedBlockKind,
    hasClipboardContent: Boolean,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val editLabel = if (kind == SelectedBlockKind.MATH) "編輯公式語法" else "編輯文字"

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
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
            // 剪下 (Cut)
            ToolbarHoverTooltip(label = "剪下", showAbove = true) {
                IconButton(
                    onClick = onCut,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = "剪下",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // 複製 (Copy)
            ToolbarHoverTooltip(label = "複製", showAbove = true) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "複製",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // 貼上 (Paste)
            ToolbarHoverTooltip(label = "貼上", showAbove = true) {
                IconButton(
                    onClick = onPaste,
                    enabled = hasClipboardContent,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = "貼上",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            BlockBarDivider()

            // 編輯 (Edit LaTeX / Text)
            ToolbarHoverTooltip(label = editLabel, showAbove = true) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(38.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = editLabel,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            BlockBarDivider()

            // 刪除 (Delete)
            ToolbarHoverTooltip(label = "刪除", showAbove = true) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(38.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "刪除",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Clean Material 3 edit dialog for a selected [com.example.mynotes.domain.model.MathBlock]
 * (with real-time JLatexMath preview) or [com.example.mynotes.domain.model.TextBlock].
 */
@Composable
fun BlockEditDialog(
    kind: SelectedBlockKind,
    initialContent: String,
    colorArgb: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var draft by remember(initialContent) { mutableStateOf(initialContent) }
    val density = LocalDensity.current
    val isMixedInlineText = kind == SelectedBlockKind.TEXT &&
        remember(draft) { InlineMathContentParser.containsInlineMath(draft) }
    val previewBitmap = rememberBlockDialogLatexBitmap(
        latex = draft,
        colorArgb = colorArgb,
        enabled = kind == SelectedBlockKind.MATH && draft.isNotBlank(),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    kind == SelectedBlockKind.MATH -> "編輯數學公式"
                    isMixedInlineText -> "編輯混合文字與公式"
                    else -> "編輯文字內容"
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (kind == SelectedBlockKind.MATH) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp, max = 132.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (previewBitmap != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Image(
                                        bitmap = previewBitmap.asImageBitmap(),
                                        contentDescription = "公式預覽",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.heightIn(min = 32.dp, max = 104.dp),
                                    )
                                }
                            } else {
                                Text(
                                    text = "LaTeX 語法無法預覽，請檢查括號或指令",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                } else if (isMixedInlineText) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp, max = 132.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            InlineMathTextView(
                                content = draft,
                                fontSizePx = with(density) { 19.sp.toPx() },
                                colorArgb = colorArgb,
                                wrapLines = true,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = {
                        Text(
                            when {
                                kind == SelectedBlockKind.MATH -> "LaTeX 語法"
                                isMixedInlineText -> "混合語法（使用 $...$ 包裹公式）"
                                else -> "文字內容"
                            },
                        )
                    },
                    textStyle = if (kind == SelectedBlockKind.MATH || isMixedInlineText) {
                        TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(draft) },
                enabled = draft.isNotBlank(),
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

@Composable
private fun BlockBarDivider() {
    Spacer(modifier = Modifier.width(2.dp))
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(22.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    )
    Spacer(modifier = Modifier.width(2.dp))
}

@Composable
private fun rememberBlockDialogLatexBitmap(
    latex: String,
    colorArgb: Int,
    enabled: Boolean,
): Bitmap? {
    val bitmap = remember(latex, colorArgb, enabled) {
        if (!enabled || latex.isBlank()) {
            null
        } else {
            LatexDrawableRenderer.renderToBitmap(
                latex = latex,
                textSizePx = 64f,
                colorArgb = colorArgb,
                paddingPx = 10,
                backgroundColorArgb = android.graphics.Color.TRANSPARENT,
            )
        }
    }
    DisposableEffect(bitmap) {
        onDispose {
            bitmap?.recycle()
        }
    }
    return bitmap
}
