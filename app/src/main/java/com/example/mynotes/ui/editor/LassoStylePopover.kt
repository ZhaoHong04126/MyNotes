package com.example.mynotes.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as ComposeStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Compact Material 3 popover content for changing the **Color** and **Thickness** of currently
 * lasso-selected vector strokes with live canvas preview and single-step Undo commit on dismiss.
 */
@Composable
internal fun LassoStylePopoverContent(
    currentColorArgb: Int,
    currentThicknessWorld: Float,
    isAllHighlighters: Boolean,
    paletteColors: List<Int>,
    thicknessSlots: StrokeThicknessSlots,
    onSelectColor: (Int) -> Unit,
    onChangeThickness: (Float) -> Unit,
    onResetStyle: () -> Unit,
) {
    val toolType = if (isAllHighlighters) ToolType.HIGHLIGHTER else ToolType.PEN
    val range = StrokeThicknessSlots.rangeFor(toolType)
    val clampedThickness = currentThicknessWorld.coerceIn(range.start, range.endInclusive)
    val formattedMm = StrokeThicknessSlots.formatThicknessMm(clampedThickness)
    val fineStep = if (isAllHighlighters) 2.0f else 0.5f

    var hasModified by remember { mutableStateOf(false) }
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

    // Deduplicated palette: active tool's palette colors first, followed by curated study colors
    val swatches = remember(paletteColors, isAllHighlighters) {
        val ordered = LinkedHashSet<Int>()
        for (argb in paletteColors) {
            ordered.add(InkColorPalette.toOpaqueArgb(argb))
        }
        val extraPresets = if (isAllHighlighters) {
            InkColorPalette.DEFAULT_HIGHLIGHTER_COLORS + InkColorPalette.DEFAULT_COLORS
        } else {
            InkColorPalette.DEFAULT_COLORS + InkColorPalette.PRESET_STUDY_COLORS.map { it.colorArgb }
        }
        for (argb in extraPresets) {
            ordered.add(InkColorPalette.toOpaqueArgb(argb))
        }
        ordered.take(12)
    }

    val currentOpaqueColor = InkColorPalette.toOpaqueArgb(currentColorArgb)

    Column(
        modifier = Modifier
            .width(296.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        // Header: Title + live mm pill + Reset button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "變更模式",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                ) {
                    Text(
                        text = formattedMm,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                ToolbarHoverTooltip(label = "恢復原樣式", enableUserInput = false) {
                    IconButton(
                        onClick = {
                            hasModified = false
                            onResetStyle()
                        },
                        enabled = hasModified,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "恢復原樣式",
                            tint = if (hasModified) {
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

        // Color section
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "顏色",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = InkColorPalette.chineseDisplayName(currentOpaqueColor),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        val rows = swatches.chunked(6)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { rowColors ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    rowColors.forEach { swatchArgb ->
                        val isSelected = swatchArgb == currentOpaqueColor
                        val colorName = InkColorPalette.chineseDisplayName(swatchArgb)
                        ToolbarHoverTooltip(label = colorName, enableUserInput = false) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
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
                                    .clickable {
                                        hasModified = true
                                        onSelectColor(swatchArgb)
                                    }
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                        .background(Color(swatchArgb))
                                        .border(
                                            width = 0.75.dp,
                                            color = Color.Black.copy(alpha = 0.18f),
                                            shape = CircleShape,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Spacer(modifier = Modifier.height(10.dp))

        // Thickness section
        Text(
            text = "粗細",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Live curved preview of target color & thickness
        SelectionStylePreviewStrip(
            thickness = clampedThickness,
            isHighlighter = isAllHighlighters,
            inkColor = Color(currentOpaqueColor),
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Quick 3-slot presets (細 / 中 / 粗)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val presetLabels = listOf("細", "中", "粗")
            for (slotIndex in 0 until StrokeThicknessSlots.SLOT_COUNT) {
                val presetThickness = thicknessSlots[slotIndex]
                val isClose = abs(clampedThickness - presetThickness) < 0.35f
                val dotDp = StrokeThicknessSlots.toolbarDotDiameterDp(toolType, presetThickness)
                    .coerceAtMost(14f).dp

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            hasModified = true
                            onChangeThickness(presetThickness)
                        },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isClose) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    border = if (isClose) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
                    } else {
                        null
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(dotDp)
                                .clip(CircleShape)
                                .background(
                                    if (isAllHighlighters) {
                                        Color(currentOpaqueColor).copy(alpha = 0.55f)
                                    } else {
                                        Color(currentOpaqueColor)
                                    },
                                ),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = presetLabels[slotIndex],
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isClose) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isClose) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Continuous thickness slider with - / + fine adjustment buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = {
                    val next = ((clampedThickness - fineStep) * 10f).roundToInt() / 10f
                    hasModified = true
                    onChangeThickness(next.coerceIn(range.start, range.endInclusive))
                },
                enabled = clampedThickness > range.start + 0.05f,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "調細",
                    modifier = Modifier.size(16.dp),
                )
            }

            Slider(
                state = thicknessSliderState,
                onValueChange = { raw ->
                    val snapped = (raw * 10f).roundToInt() / 10f
                    hasModified = true
                    onChangeThickness(snapped.coerceIn(range.start, range.endInclusive))
                },
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = {
                    val next = ((clampedThickness + fineStep) * 10f).roundToInt() / 10f
                    hasModified = true
                    onChangeThickness(next.coerceIn(range.start, range.endInclusive))
                },
                enabled = clampedThickness < range.endInclusive - 0.05f,
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "調粗",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectionStylePreviewStrip(
    thickness: Float,
    isHighlighter: Boolean,
    inkColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFFF8F9FB),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val padX = w * 0.12f
            val midY = h * 0.5f
            val amp = h * 0.24f

            val path = Path().apply {
                moveTo(padX, midY + amp * 0.55f)
                cubicTo(
                    w * 0.34f, midY - amp * 1.15f,
                    w * 0.66f, midY + amp * 1.15f,
                    w - padX, midY - amp * 0.45f,
                )
            }

            val previewPx = (thickness * 1.35f).coerceIn(2f, h * 0.65f)
            val color = if (isHighlighter) {
                inkColor.copy(alpha = InkToolManager.DEFAULT_HIGHLIGHTER_ALPHA)
            } else {
                inkColor
            }
            drawPath(
                path = path,
                color = color,
                style = ComposeStroke(
                    width = previewPx,
                    cap = if (isHighlighter) StrokeCap.Butt else StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
