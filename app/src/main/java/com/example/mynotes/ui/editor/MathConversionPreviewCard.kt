package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import com.example.mynotes.engine.ocr.MathRecognitionCandidate

/**
 * Pure-Kotlin placement math for anchoring [MathConversionPreviewCard] cleanly next to the
 * selected handwritten formula and for placing a kept-both [com.example.mynotes.domain.model.MathBlock]
 * without overlapping the original ink.
 */
object MathPreviewPositioning {

    data class ScreenPosition(
        val x: Float,
        val y: Float,
    )

    /**
     * Places the floating preview card in screen coordinates relative to the selection bounding
     * box `(selLeftPx, selTopPx, selRightPx, selBottomPx)`:
     * 1. **Right side** (`selRight + gap`) — preferred for side-by-side comparison.
     * 2. **Below** (`selBottom + gap`) — fallback when near the right edge.
     * 3. **Above** (`selTop - cardHeight - gap`) — fallback when near the bottom-right edge.
     * 4. **Left side** (`selLeft - cardWidth - gap`) — fallback if vertical space is tight.
     * 5. **Clamped inside viewport** — ultimate guarantee when heavily zoomed in.
     */
    fun computeCardScreenPosition(
        selLeftPx: Float,
        selTopPx: Float,
        selRightPx: Float,
        selBottomPx: Float,
        cardWidthPx: Float,
        cardHeightPx: Float,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        gapPx: Float,
        marginPx: Float,
    ): ScreenPosition {
        val maxX = (viewportWidthPx - cardWidthPx - marginPx).coerceAtLeast(marginPx)
        val maxY = (viewportHeightPx - cardHeightPx - marginPx).coerceAtLeast(marginPx)
        val centeredX = ((selLeftPx + selRightPx) * 0.5f - cardWidthPx * 0.5f).coerceIn(marginPx, maxX)
        val alignedTopY = selTopPx.coerceIn(marginPx, maxY)

        // 1. Prefer right side for true side-by-side inspection
        if (selRightPx + gapPx + cardWidthPx + marginPx <= viewportWidthPx) {
            return ScreenPosition(
                x = (selRightPx + gapPx).coerceIn(marginPx, maxX),
                y = alignedTopY,
            )
        }

        // 2. Fallback below the selection box
        if (selBottomPx + gapPx + cardHeightPx + marginPx <= viewportHeightPx) {
            return ScreenPosition(
                x = centeredX,
                y = (selBottomPx + gapPx).coerceIn(marginPx, maxY),
            )
        }

        // 3. Fallback above the selection box
        if (selTopPx - gapPx - cardHeightPx >= marginPx) {
            return ScreenPosition(
                x = centeredX,
                y = (selTopPx - gapPx - cardHeightPx).coerceIn(marginPx, maxY),
            )
        }

        // 4. Fallback to the left side
        if (selLeftPx - gapPx - cardWidthPx >= marginPx) {
            return ScreenPosition(
                x = (selLeftPx - gapPx - cardWidthPx).coerceIn(marginPx, maxX),
                y = alignedTopY,
            )
        }

        // 5. Ultimate viewport clamp
        return ScreenPosition(
            x = centeredX,
            y = alignedTopY,
        )
    }

    /**
     * Computes a non-overlapping page-local top-left origin for inserting a new `MathBlock`
     * when the user selects **Keep Both (保留兩者)** — preferring right beside the handwritten
     * formula, otherwise directly below or above it inside the white page sheet.
     */
    fun computeKeepBothBlockOrigin(
        selectionBounds: WorldBounds,
        blockWidth: Float,
        blockHeight: Float,
        pageWidth: Float = DocumentLayout.PAGE_WIDTH_WORLD,
        pageHeight: Float = DocumentLayout.PAGE_HEIGHT_WORLD,
        gapWorld: Float = 24f,
        marginWorld: Float = 16f,
    ): WorldPoint {
        val maxX = (pageWidth - marginWorld - blockWidth).coerceAtLeast(marginWorld)
        val maxY = (pageHeight - marginWorld - blockHeight).coerceAtLeast(marginWorld)

        // Prefer right beside the handwritten formula
        if (selectionBounds.right + gapWorld + blockWidth + marginWorld <= pageWidth) {
            return WorldPoint(
                x = (selectionBounds.right + gapWorld).coerceIn(marginWorld, maxX),
                y = selectionBounds.top.coerceIn(marginWorld, maxY),
            )
        }

        // Otherwise place cleanly below the handwritten formula
        if (selectionBounds.bottom + gapWorld + blockHeight + marginWorld <= pageHeight) {
            return WorldPoint(
                x = selectionBounds.left.coerceIn(marginWorld, maxX),
                y = (selectionBounds.bottom + gapWorld).coerceIn(marginWorld, maxY),
            )
        }

        // Otherwise place above the handwritten formula
        return WorldPoint(
            x = selectionBounds.left.coerceIn(marginWorld, maxX),
            y = (selectionBounds.top - gapWorld - blockHeight).coerceIn(marginWorld, maxY),
        )
    }
}

/**
 * Compact floating non-destructive Math OCR preview popover anchored beside the dashed selection
 * bounding box so users can visually compare the rendered LaTeX formula against their original
 * handwriting, optionally tweak raw LaTeX, and choose **替換**, **保留兩者**, or **取消**.
 */
@Composable
fun MathConversionPreviewCard(
    previewState: MathPreviewState,
    onLatexChange: (String) -> Unit,
    onSelectColor: (Int) -> Unit,
    onReplace: () -> Unit,
    onKeepBoth: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectCandidate: (MathRecognitionCandidate) -> Unit = {},
) {
    var isEditingLatex by remember(previewState.pageId, previewState.targetBounds) {
        mutableStateOf(false)
    }

    val renderedBitmap = rememberPreviewLatexBitmap(
        latex = previewState.rawLatex,
        colorArgb = previewState.colorArgb,
        enabled = !previewState.isLoading && previewState.rawLatex.isNotBlank(),
    )
    val canConfirm = !previewState.isLoading && previewState.rawLatex.isNotBlank()

    Surface(
        modifier = modifier
            .width(332.dp)
            // Absorb taps on empty card background so they don't bubble to tap-outside-to-deselect
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header: Σ 公式預覽 + confidence pill + 編輯語法 toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Functions,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "公式預覽",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (!previewState.isLoading) {
                        val badgeText = when {
                            previewState.usedMockFallback -> "離線範例"
                            previewState.confidence != null -> "${(previewState.confidence * 100).toInt()}%"
                            else -> null
                        }
                        if (badgeText != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }

                if (!previewState.isLoading) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isEditingLatex) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        modifier = Modifier.clickable { isEditingLatex = !isEditingLatex },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = "編輯語法",
                                tint = if (isEditingLatex) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "編輯語法",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = if (isEditingLatex) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }

            // Formula Preview Area (Loading / Rendered LaTeX / Error)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp, max = 140.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        previewState.isLoading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    text = "正在離線辨識公式…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        previewState.errorMessage != null && previewState.rawLatex.isBlank() -> {
                            Text(
                                text = previewState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        renderedBitmap != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    bitmap = renderedBitmap.asImageBitmap(),
                                    contentDescription = "辨識後的 LaTeX 公式預覽",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.heightIn(min = 36.dp, max = 112.dp),
                                )
                            }
                        }

                        previewState.rawLatex.isNotBlank() -> {
                            Text(
                                text = "LaTeX 語法暫時無法預覽，請檢查括號或指令",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        else -> {
                            Text(
                                text = "請輸入 LaTeX 公式語法",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Beam-search alternative formula candidates for one-tap correction
            if (!previewState.isLoading && previewState.candidates.size > 1) {
                MathCandidatesPickerRow(
                    candidates = previewState.candidates,
                    activeLatex = previewState.rawLatex,
                    colorArgb = previewState.colorArgb,
                    onSelectCandidate = onSelectCandidate,
                )
            }

            // Fallback color selector row only when a vertically nested multi-color expression
            // could not be split into inline \textcolor{#RRGGBB}{...} segments automatically
            if (!previewState.isLoading && !previewState.hasInlineMultiColor && previewState.detectedColors.size > 1) {
                DetectedInkColorChipsRow(
                    detectedColors = previewState.detectedColors,
                    selectedColorArgb = previewState.colorArgb,
                    onSelectColor = onSelectColor,
                )
            }

            // Expandable Quick LaTeX Editor
            AnimatedVisibility(
                visible = isEditingLatex && !previewState.isLoading,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedTextField(
                        value = previewState.rawLatex,
                        onValueChange = onLatexChange,
                        label = { Text("LaTeX 語法") },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                        ),
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (previewState.detectedColors.size > 1) {
                        val sampleHex = InkColorPalette.formatHexRgb(previewState.detectedColors.first())
                        Text(
                            text = "局部著色語法：\\textcolor{$sampleHex}{...}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Action Buttons: 取消 | 保留兩者 | 替換
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "取消",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TextButton(
                        onClick = onKeepBoth,
                        enabled = canConfirm,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text("保留兩者")
                    }

                    Button(
                        onClick = onReplace,
                        enabled = canConfirm,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text("替換")
                    }
                }
            }
        }
    }
}

@Composable
internal fun MathCandidatesPickerRow(
    candidates: List<MathRecognitionCandidate>,
    activeLatex: String,
    colorArgb: Int,
    onSelectCandidate: (MathRecognitionCandidate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "候選公式（點擊切換）",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            candidates.take(3).forEach { candidate ->
                val isSelected = candidate.latex == activeLatex
                val thumbBitmap = rememberPreviewLatexBitmap(
                    latex = candidate.latex,
                    colorArgb = colorArgb,
                    enabled = true,
                    textSizePx = 38f,
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.25.dp else 0.75.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        },
                    ),
                    modifier = Modifier.clickable { onSelectCandidate(candidate) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (thumbBitmap != null) {
                            Image(
                                bitmap = thumbBitmap.asImageBitmap(),
                                contentDescription = candidate.latex,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.heightIn(min = 18.dp, max = 30.dp),
                            )
                        } else {
                            Text(
                                text = candidate.latex.take(24),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = "${(candidate.confidence * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DetectedInkColorChipsRow(
    detectedColors: List<Int>,
    selectedColorArgb: Int,
    onSelectColor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeOpaque = InkColorPalette.toOpaqueArgb(selectedColorArgb)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "筆跡顏色",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        detectedColors.take(6).forEach { argb ->
            val opaque = InkColorPalette.toOpaqueArgb(argb)
            val isSelected = opaque == activeOpaque
            val label = "${InkColorPalette.chineseDisplayName(opaque)} (${InkColorPalette.formatHexRgb(opaque)})"
            ToolbarHoverTooltip(label = label, enableUserInput = false, showAbove = true) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = CircleShape,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable { onSelectColor(opaque) }
                        .padding(3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Color(opaque))
                            .border(
                                width = 0.75.dp,
                                color = Color.Black.copy(alpha = 0.2f),
                                shape = CircleShape,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberPreviewLatexBitmap(
    latex: String,
    colorArgb: Int,
    enabled: Boolean,
    textSizePx: Float = 68f,
): Bitmap? {
    val bitmap = remember(latex, colorArgb, enabled, textSizePx) {
        if (!enabled || latex.isBlank()) {
            null
        } else {
            LatexDrawableRenderer.renderToBitmap(
                latex = latex,
                textSizePx = textSizePx,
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
