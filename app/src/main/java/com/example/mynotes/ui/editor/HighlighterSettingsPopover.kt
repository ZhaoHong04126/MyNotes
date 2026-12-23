package com.example.mynotes.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.engine.ink.HighlighterSettings
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Toolbar Highlighter button supporting:
 * - First tap: switches active tool to `HIGHLIGHTER` with its own saved pastel color, width,
 *   opacity, and straight-line preference.
 * - Second tap (when already in `HIGHLIGHTER` mode) or Long-Press: opens the Samsung Notes-style
 *   floating Highlighter Settings Popover directly beneath the icon.
 */
@Composable
fun HighlighterToolButton(
    selected: Boolean,
    settings: HighlighterSettings,
    activeColorArgb: Int,
    isPopoverOpen: Boolean,
    onSelectHighlighter: () -> Unit,
    onOpenPopover: () -> Unit,
    onDismissPopover: () -> Unit,
    onWidthChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onStraightLineChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tooltipLabel = "螢光筆"

    val containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(modifier = modifier) {
        ToolbarHoverTooltip(
            label = tooltipLabel,
            enableUserInput = false,
            hoverEnabled = !isPopoverOpen,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(containerColor)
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
                            if (selected) {
                                onOpenPopover()
                            } else {
                                onSelectHighlighter()
                            }
                        },
                        onLongClick = {
                            onSelectHighlighter()
                            onOpenPopover()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                HighlighterToolIcon(
                    tint = contentColor,
                    contentDescription = tooltipLabel,
                    modifier = Modifier
                        .offset(y = (-2.5).dp)
                        .size(24.dp),
                )
                // Thicker semi-transparent bottom color bar showing the active highlighter color
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .width(17.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Color(activeColorArgb).copy(alpha = settings.opacity.coerceIn(0.45f, 0.78f)),
                        ),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-64).dp, y = 6.dp),
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.75.dp, Color(0x1F000000)),
        ) {
            HighlighterSettingsPopoverContent(
                settings = settings,
                activeColorArgb = activeColorArgb,
                onDismiss = onDismissPopover,
                onWidthChange = onWidthChange,
                onOpacityChange = onOpacityChange,
                onStraightLineChange = onStraightLineChange,
            )
        }
    }
}

@Composable
private fun HighlighterSettingsPopoverContent(
    settings: HighlighterSettings,
    activeColorArgb: Int,
    onDismiss: () -> Unit,
    onWidthChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onStraightLineChange: (Boolean) -> Unit,
) {
    val clampedWidth = HighlighterSettings.clampWidth(settings.widthWorld)
    val clampedOpacity = HighlighterSettings.clampOpacity(settings.opacity)
    val widthInt = clampedWidth.roundToInt()
    val opacityPercent = (clampedOpacity * 100f).roundToInt()
    val widthSliderState = rememberSliderState(
        value = clampedWidth,
        trackRange = HighlighterSettings.MIN_WIDTH_WORLD..HighlighterSettings.MAX_WIDTH_WORLD,
    )
    LaunchedEffect(clampedWidth) {
        if (widthSliderState.value != clampedWidth) {
            widthSliderState.value = clampedWidth
        }
    }

    Column(
        modifier = Modifier
            .width(296.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 1. Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "螢光筆",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1A1C1E),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "關閉",
                    tint = Color(0xFF5F6368),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 2. Live Stroke Preview Banner against subtle grid background
        HighlighterLivePreviewBanner(
            widthWorld = clampedWidth,
            colorArgb = activeColorArgb,
            opacity = clampedOpacity,
            straightLine = settings.straightLine,
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp),
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Width Slider ("粗度") with [ - ] / [ + ] steppers & numeric badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "粗度",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF5F6368),
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFFF1F3F6),
            ) {
                Text(
                    text = "$widthInt",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1C1E),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HighlighterStepButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "減少粗度",
                enabled = clampedWidth > HighlighterSettings.MIN_WIDTH_WORLD + 0.05f,
                onClick = { onWidthChange((clampedWidth - 1f).roundToInt().toFloat()) },
            )
            Slider(
                state = widthSliderState,
                onValueChange = { raw -> onWidthChange(raw.roundToInt().toFloat()) },
                modifier = Modifier.weight(1f),
            )
            HighlighterStepButton(
                icon = Icons.Rounded.Add,
                contentDescription = "增加粗度",
                enabled = clampedWidth < HighlighterSettings.MAX_WIDTH_WORLD - 0.05f,
                onClick = { onWidthChange((clampedWidth + 1f).roundToInt().toFloat()) },
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 4. Opacity Slider ("透明度") with checkerboard gradient track & [ - ] / [ + ] steppers
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "透明度",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF5F6368),
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xFFF1F3F6),
            ) {
                Text(
                    text = "$opacityPercent%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1C1E),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HighlighterStepButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "降低透明度",
                enabled = clampedOpacity > HighlighterSettings.MIN_OPACITY + 0.005f,
                onClick = {
                    val nextPercent = (opacityPercent - 2).coerceAtLeast(
                        (HighlighterSettings.MIN_OPACITY * 100f).roundToInt(),
                    )
                    onOpacityChange(nextPercent / 100f)
                },
            )
            CheckerboardOpacitySlider(
                opacity = clampedOpacity,
                colorArgb = activeColorArgb,
                onOpacityChange = onOpacityChange,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp),
            )
            HighlighterStepButton(
                icon = Icons.Rounded.Add,
                contentDescription = "提高透明度",
                enabled = clampedOpacity < HighlighterSettings.MAX_OPACITY - 0.005f,
                onClick = {
                    val nextPercent = (opacityPercent + 2).coerceAtMost(
                        (HighlighterSettings.MAX_OPACITY * 100f).roundToInt(),
                    )
                    onOpacityChange(nextPercent / 100f)
                },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = Color(0x14000000))
        Spacer(modifier = Modifier.height(6.dp))

        // 5. Straight Line Toggle ("直線")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onStraightLineChange(!settings.straightLine) }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "直線",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF1A1C1E),
                )
                Text(
                    text = "自動拉直並 ±5° 吸附水平／垂直",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF6B707B),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = settings.straightLine,
                onCheckedChange = onStraightLineChange,
            )
        }
    }
}

/**
 * Top live stroke preview banner drawing a subtle grid background, sample formula text behind the
 * stroke, and the exact highlighter stroke width, color, opacity, and straight/freehand shape.
 */
@Composable
private fun HighlighterLivePreviewBanner(
    widthWorld: Float,
    colorArgb: Int,
    opacity: Float,
    straightLine: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewStrokeDp = (widthWorld * 0.72f).coerceIn(6f, 36f).dp
    val strokeColor = Color(colorArgb).copy(alpha = opacity)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFFAFBFD))
            .border(1.dp, Color(0x1F000000), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        // Subtle graph-grid backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            val gridStep = 13.dp.toPx()
            val gridColor = Color(0x141C1F26)
            var x = gridStep
            while (x < size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += gridStep
            }
            var y = gridStep
            while (y < size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += gridStep
            }
        }

        // Sample text underneath so opacity translucency is immediately visible
        Text(
            text = "f(x) = x² + 1",
            fontSize = 18.sp,
            fontStyle = FontStyle.Italic,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF1A1C1E),
        )

        // Highlighter stroke drawn over the sample text
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val midY = h * 0.5f
            val strokePx = previewStrokeDp.toPx()
            val padX = (w * 0.14f).coerceAtLeast(strokePx * 0.55f)
            val endX = w - padX

            if (straightLine) {
                drawLine(
                    color = strokeColor,
                    start = Offset(padX, midY),
                    end = Offset(endX, midY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Butt,
                )
            } else {
                val spanX = (endX - padX).coerceAtLeast(1f)
                val amp = (h * 0.18f).coerceAtMost((h - strokePx) * 0.38f).coerceAtLeast(2f)
                val path = Path().apply {
                    moveTo(padX, midY + amp * 0.4f)
                    cubicTo(
                        padX + spanX * 0.30f,
                        midY - amp * 1.3f,
                        padX + spanX * 0.65f,
                        midY + amp * 1.3f,
                        endX,
                        midY - amp * 0.4f,
                    )
                }
                drawPath(
                    path = path,
                    color = strokeColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * Samsung Notes-style checkerboard-backed opacity slider (`15%..75%`).
 */
@Composable
private fun CheckerboardOpacitySlider(
    opacity: Float,
    colorArgb: Int,
    onOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onOpacityChange)
    val minOp = HighlighterSettings.MIN_OPACITY
    val maxOp = HighlighterSettings.MAX_OPACITY
    val fraction = ((opacity - minOp) / (maxOp - minOp)).coerceIn(0f, 1f)
    val baseColor = Color(colorArgb)

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val thumbRadius = 11.dp.toPx()
                    val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)

                    fun report(x: Float) {
                        val f = ((x - thumbRadius) / usableWidth).coerceIn(0f, 1f)
                        val rawOp = minOp + f * (maxOp - minOp)
                        val snapped = (rawOp * 100f).roundToInt() / 100f
                        latestOnChange(HighlighterSettings.clampOpacity(snapped))
                    }

                    report(down.position.x)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        report(change.position.x)
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val thumbRadius = 11.dp.toPx()
            val trackHeight = 14.dp.toPx()
            val trackRight = (size.width - thumbRadius).coerceAtLeast(thumbRadius + 1f)
            val trackWidth = trackRight - thumbRadius
            val trackTop = (size.height - trackHeight) * 0.5f
            val corner = CornerRadius(trackHeight * 0.5f, trackHeight * 0.5f)

            // Checkerboard background tiles clipped to the rounded track
            val tile = trackHeight * 0.5f
            val cols = ceil(trackWidth / tile).toInt()
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbRadius, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = corner,
            )
            for (r in 0..1) {
                for (c in 0 until cols) {
                    if ((r + c) % 2 == 1) {
                        val tx = thumbRadius + c * tile
                        val tw = (trackRight - tx).coerceAtMost(tile)
                        val ty = trackTop + r * tile
                        val th = (trackTop + trackHeight - ty).coerceAtMost(tile)
                        if (tw > 0f && th > 0f) {
                            drawRect(
                                color = Color(0xFFD5D9E0),
                                topLeft = Offset(tx, ty),
                                size = Size(tw, th),
                            )
                        }
                    }
                }
            }

            // Alpha gradient overlay from minOp to maxOp
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        baseColor.copy(alpha = minOp),
                        baseColor.copy(alpha = maxOp),
                    ),
                    startX = thumbRadius,
                    endX = trackRight,
                ),
                topLeft = Offset(thumbRadius, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = Color(0x26000000),
                topLeft = Offset(thumbRadius, trackTop),
                size = Size(trackWidth, trackHeight),
                cornerRadius = corner,
                style = Stroke(width = 0.75.dp.toPx()),
            )

            // Crisp thumb with shadow + white border + active color at current opacity
            val cx = thumbRadius + fraction * trackWidth
            val center = Offset(cx, size.height * 0.5f)
            drawCircle(
                color = Color(0x38000000),
                radius = thumbRadius + 1.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = center,
            )
            drawCircle(
                color = baseColor.copy(alpha = opacity),
                radius = thumbRadius - 2.2.dp.toPx(),
                center = center,
            )
        }
    }
}

@Composable
private fun HighlighterStepButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = if (enabled) Color(0xFFF1F3F6) else Color(0xFFF7F8FA),
        modifier = Modifier.size(28.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) Color(0xFF1A1C1E) else Color(0x445F6368),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
