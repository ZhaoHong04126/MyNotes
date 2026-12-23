package com.example.mynotes.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * GoodNotes-style customizable stroke thickness slot button for the writing toolbar:
 * - Visual dot diameter scales dynamically with [thickness].
 * - First tap on an unselected slot selects that slot.
 * - Second tap on the already-selected slot (or long-press on any slot) opens a compact
 *   Material 3 popover directly beneath the button with a live curved stroke preview,
 *   continuous thickness [Slider], formatted mm readout, and Reset button.
 */
@Composable
fun StrokeThicknessSlotButton(
    slotIndex: Int,
    thickness: Float,
    toolType: ToolType,
    selected: Boolean,
    isDrawingToolActive: Boolean,
    tintColor: Color,
    isPopoverOpen: Boolean,
    onSelectSlot: () -> Unit,
    onOpenPopover: () -> Unit,
    onDismissPopover: () -> Unit,
    onThicknessChange: (Float) -> Unit,
    onResetToDefault: () -> Unit,
    modifier: Modifier = Modifier,
    penStyle: PenStyle = PenStyle.FOUNTAIN,
) {
    val isHighlighter = toolType == ToolType.HIGHLIGHTER
    val dotDiameter = StrokeThicknessSlots.toolbarDotDiameterDp(toolType, thickness).dp
    val formattedMm = StrokeThicknessSlots.formatThicknessMm(thickness)
    val slotName = thicknessSlotDisplayName(toolType, slotIndex)
    val tooltipText = "$slotName ($formattedMm)"

    val dotColor = if (isHighlighter) {
        tintColor.copy(alpha = 0.55f)
    } else {
        tintColor
    }

    Box(modifier = modifier) {
        ToolbarHoverTooltip(
            label = tooltipText,
            enableUserInput = false,
            hoverEnabled = !isPopoverOpen,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    )
                    .then(
                        if (isPopoverOpen) {
                            Modifier.border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = CircleShape,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .combinedClickable(
                        onClick = {
                            if (selected && isDrawingToolActive) {
                                onOpenPopover()
                            } else {
                                onSelectSlot()
                            }
                        },
                        onLongClick = {
                            onSelectSlot()
                            onOpenPopover()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(dotDiameter)
                        .clip(CircleShape)
                        .background(dotColor)
                        .then(
                            if (isHighlighter) {
                                Modifier.border(
                                    width = 0.75.dp,
                                    color = tintColor.copy(alpha = 0.45f),
                                    shape = CircleShape,
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-96).dp, y = 6.dp),
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
        ) {
            StrokeThicknessPopoverContent(
                slotIndex = slotIndex,
                thickness = thickness,
                toolType = toolType,
                penStyle = penStyle,
                inkColor = tintColor,
                onThicknessChange = onThicknessChange,
                onResetToDefault = onResetToDefault,
            )
        }
    }
}

@Composable
private fun StrokeThicknessPopoverContent(
    slotIndex: Int,
    thickness: Float,
    toolType: ToolType,
    penStyle: PenStyle,
    inkColor: Color,
    onThicknessChange: (Float) -> Unit,
    onResetToDefault: () -> Unit,
) {
    val range = StrokeThicknessSlots.rangeFor(toolType)
    val defaultThickness = StrokeThicknessSlots.defaultForSlot(toolType, slotIndex)
    val isCustomized = abs(thickness - defaultThickness) > 0.05f
    val clampedThickness = thickness.coerceIn(range.start, range.endInclusive)
    val formattedMm = StrokeThicknessSlots.formatThicknessMm(clampedThickness)
    val toolLabel = if (toolType == ToolType.HIGHLIGHTER) "螢光筆" else penStyle.displayNameZh
    val slotLabel = thicknessSlotDisplayName(toolType, slotIndex)
    val thicknessSliderState = key(range) {
        rememberSliderState(
            value = clampedThickness,
            trackRange = range,
        )
    }
    LaunchedEffect(thicknessSliderState, clampedThickness) {
        if (thicknessSliderState.value != clampedThickness) {
            thicknessSliderState.value = clampedThickness
        }
    }

    Column(
        modifier = Modifier
            .width(284.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        // Header row: Tool & slot title + mm readout + Reset icon button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = "$toolLabel • $slotLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = formattedMm,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                ToolbarHoverTooltip(label = "重設預設值", enableUserInput = false) {
                    IconButton(
                        onClick = onResetToDefault,
                        enabled = isCustomized,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "重設預設值",
                            tint = if (isCustomized) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live curved stroke preview
        LiveStrokePreviewBox(
            thickness = clampedThickness,
            toolType = toolType,
            penStyle = penStyle,
            inkColor = inkColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
        )

        Spacer(modifier = Modifier.height(8.dp))

        // [ - ]  Slider  [ + ] row for both continuous drag and 0.1 mm fine stepping
        val currentTenthsMm = (clampedThickness * StrokeThicknessSlots.WORLD_UNITS_TO_MM * 10f).roundToInt()
        val minTenthsMm = (range.start * StrokeThicknessSlots.WORLD_UNITS_TO_MM * 10f).roundToInt()
        val maxTenthsMm = (range.endInclusive * StrokeThicknessSlots.WORLD_UNITS_TO_MM * 10f).roundToInt()
        val canDecrease = clampedThickness > range.start + 0.01f
        val canIncrease = clampedThickness < range.endInclusive - 0.01f

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ThicknessStepButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "減少筆寬 0.1 mm",
                enabled = canDecrease,
                onClick = {
                    val targetTenths = (currentTenthsMm - 1).coerceAtLeast(minTenthsMm)
                    val nextThickness = if (targetTenths <= minTenthsMm) {
                        range.start
                    } else {
                        (targetTenths / (10f * StrokeThicknessSlots.WORLD_UNITS_TO_MM))
                            .coerceIn(range.start, range.endInclusive)
                    }
                    onThicknessChange(nextThickness)
                },
            )

            Slider(
                state = thicknessSliderState,
                onValueChange = { rawValue ->
                    val snapped = (rawValue * 10f).roundToInt() / 10f
                    onThicknessChange(snapped.coerceIn(range.start, range.endInclusive))
                },
                modifier = Modifier.weight(1f),
            )

            ThicknessStepButton(
                icon = Icons.Rounded.Add,
                contentDescription = "增加筆寬 0.1 mm",
                enabled = canIncrease,
                onClick = {
                    val targetTenths = (currentTenthsMm + 1).coerceAtMost(maxTenthsMm)
                    val nextThickness = if (targetTenths >= maxTenthsMm) {
                        range.endInclusive
                    } else {
                        (targetTenths / (10f * StrokeThicknessSlots.WORLD_UNITS_TO_MM))
                            .coerceIn(range.start, range.endInclusive)
                    }
                    onThicknessChange(nextThickness)
                },
            )
        }
    }
}

@Composable
private fun ThicknessStepButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        },
        modifier = Modifier.size(30.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                },
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

/**
 * Draws a smooth curved S-stroke on a subtle ruled paper surface reflecting the exact selected
 * ink color, highlighter translucency, and current thickness in real time.
 */
@Composable
private fun LiveStrokePreviewBox(
    thickness: Float,
    toolType: ToolType,
    penStyle: PenStyle,
    inkColor: Color,
    modifier: Modifier = Modifier,
) {
    val isHighlighter = toolType == ToolType.HIGHLIGHTER
    val strokeColor = if (isHighlighter) {
        inkColor.copy(alpha = InkToolManager.DEFAULT_HIGHLIGHTER_ALPHA)
    } else {
        inkColor.copy(alpha = penStyle.alphaMultiplier)
    }
    val previewStrokeDp = if (isHighlighter) {
        (thickness * 0.65f).coerceIn(4f, 32f).dp
    } else {
        (thickness * 0.95f).coerceIn(1f, 26f).dp
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFFAFBFD))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h * 0.5f

            // Subtle notebook guidelines so thickness is easy to judge visually
            val guideColor = Color(0x181C1F26)
            drawLine(
                color = guideColor,
                start = Offset(0f, h * 0.30f),
                end = Offset(w, h * 0.30f),
                strokeWidth = 1f,
            )
            drawLine(
                color = guideColor,
                start = Offset(0f, h * 0.70f),
                end = Offset(w, h * 0.70f),
                strokeWidth = 1f,
            )

            // Smooth S-curve Bézier path across the preview strip
            val horizontalPad = (w * 0.12f).coerceAtLeast(previewStrokeDp.toPx() * 0.6f)
            val endX = w - horizontalPad
            val spanX = (endX - horizontalPad).coerceAtLeast(1f)
            val amplitude = (h * 0.24f).coerceAtMost((h - previewStrokeDp.toPx()) * 0.42f).coerceAtLeast(2f)

            val path = Path().apply {
                moveTo(horizontalPad, midY + amplitude * 0.45f)
                cubicTo(
                    horizontalPad + spanX * 0.28f,
                    midY - amplitude * 1.45f,
                    horizontalPad + spanX * 0.62f,
                    midY + amplitude * 1.45f,
                    endX,
                    midY - amplitude * 0.45f,
                )
            }

            drawPath(
                path = path,
                color = strokeColor,
                style = Stroke(
                    width = previewStrokeDp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

private fun thicknessSlotDisplayName(toolType: ToolType, slotIndex: Int): String =
    if (toolType == ToolType.HIGHLIGHTER) {
        when (slotIndex) {
            0 -> "窄螢光筆"
            1 -> "中螢光筆"
            else -> "寬螢光筆"
        }
    } else {
        when (slotIndex) {
            0 -> "細筆"
            1 -> "中筆"
            else -> "粗筆"
        }
    }
