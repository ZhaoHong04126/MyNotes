package com.example.mynotes.ui.editor

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.engine.ink.PenSettings
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Toolbar Pen button supporting:
 * - First tap (when Pen is not active): switches active tool to `PEN` using the saved [PenStyle].
 * - Second tap (when `PEN` is already active) or Long-Press: opens the Samsung Notes-style
 *   floating Multi-Style Pen Settings Popover directly beneath the icon.
 * - Dynamic icon and hover tooltip synchronized with the active [PenStyle].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PenToolButton(
    selected: Boolean,
    settings: PenSettings,
    activeThicknessWorld: Float,
    activeColorArgb: Int,
    isPopoverOpen: Boolean,
    onSelectPen: () -> Unit,
    onOpenPopover: () -> Unit,
    onDismissPopover: () -> Unit,
    onSelectPenStyle: (PenStyle) -> Unit,
    onThicknessChange: (Float) -> Unit,
    onStraightLineChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeStyle = settings.activeStyle
    val tooltipLabel = activeStyle.displayNameZh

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
                                onSelectPen()
                            }
                        },
                        onLongClick = {
                            onSelectPen()
                            onOpenPopover()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PenStyleToolbarIcon(
                    style = activeStyle,
                    tint = contentColor,
                    modifier = Modifier
                        .padding(bottom = 3.dp)
                        .size(20.dp),
                )
                // Subtle bottom color indicator bar showing the active pen ink color
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                        .width(14.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            Color(activeColorArgb).copy(alpha = activeStyle.alphaMultiplier),
                        ),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-16).dp, y = 6.dp),
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.75.dp, Color(0x1F000000)),
        ) {
            PenSettingsPopoverContent(
                settings = settings,
                activeThicknessWorld = activeThicknessWorld,
                activeColorArgb = activeColorArgb,
                onDismiss = onDismissPopover,
                onSelectPenStyle = onSelectPenStyle,
                onThicknessChange = onThicknessChange,
                onStraightLineChange = onStraightLineChange,
            )
        }
    }
}

@Composable
private fun PenSettingsPopoverContent(
    settings: PenSettings,
    activeThicknessWorld: Float,
    activeColorArgb: Int,
    onDismiss: () -> Unit,
    onSelectPenStyle: (PenStyle) -> Unit,
    onThicknessChange: (Float) -> Unit,
    onStraightLineChange: (Boolean) -> Unit,
) {
    val activeStyle = settings.activeStyle
    val clampedThickness = PenSettings.clampThickness(activeThicknessWorld)
    val badgeValueText = formatThicknessBadge(clampedThickness)
    val formattedMm = StrokeThicknessSlots.formatThicknessMm(clampedThickness)

    Column(
        modifier = Modifier
            .width(326.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 1. Header Row: Active pen style title + subtitle + close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeStyle.displayNameZh,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1C1E),
                )
                Text(
                    text = activeStyle.subtitleZh,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF6B707B),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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

        Spacer(modifier = Modifier.height(10.dp))

        // 2. 5 Pen Style Nib Selector Row (Samsung Notes style) with live mini squiggle above active nib
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFFF6F7FA))
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            PenStyle.entries.forEach { style ->
                PenStyleNibTile(
                    style = style,
                    selected = style == activeStyle,
                    activeColorArgb = activeColorArgb,
                    activeThicknessWorld = clampedThickness,
                    straightLine = settings.straightLine,
                    onClick = { onSelectPenStyle(style) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 3. Fine-Tune Thickness Slider ("粗度") with [ - ] / [ + ] steppers & numeric badge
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = formattedMm,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF7B808C),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFFF1F3F6),
                ) {
                    Text(
                        text = badgeValueText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1A1C1E),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PenStepButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "減少粗度",
                enabled = clampedThickness > PenSettings.MIN_THICKNESS_WORLD + 0.05f,
                onClick = {
                    val next = (clampedThickness - 1f).coerceAtLeast(PenSettings.MIN_THICKNESS_WORLD)
                    onThicknessChange((next * 2f).roundToInt() / 2f)
                },
            )
            Slider(
                value = clampedThickness,
                onValueChange = { raw ->
                    val snapped = (raw * 2f).roundToInt() / 2f
                    onThicknessChange(PenSettings.clampThickness(snapped))
                },
                valueRange = PenSettings.MIN_THICKNESS_WORLD..PenSettings.MAX_THICKNESS_WORLD,
                modifier = Modifier.weight(1f),
            )
            PenStepButton(
                icon = Icons.Rounded.Add,
                contentDescription = "增加粗度",
                enabled = clampedThickness < PenSettings.MAX_THICKNESS_WORLD - 0.05f,
                onClick = {
                    val next = (clampedThickness + 1f).coerceAtMost(PenSettings.MAX_THICKNESS_WORLD)
                    onThicknessChange((next * 2f).roundToInt() / 2f)
                },
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = Color(0x14000000))
        Spacer(modifier = Modifier.height(6.dp))

        // 4. Straight Line Toggle ("直線")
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
 * Single vertical pen-tip tile inside the 5-style selector row:
 * - Shows a live mini stroke squiggle preview directly above the active nib.
 * - Elevates the selected nib illustration upward with a crisp Material 3 active surface & border.
 */
@Composable
private fun PenStyleNibTile(
    style: PenStyle,
    selected: Boolean,
    activeColorArgb: Int,
    activeThicknessWorld: Float,
    straightLine: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liftOffsetY by animateDpAsState(
        targetValue = if (selected) (-4).dp else 0.dp,
        animationSpec = tween(durationMillis = 160),
        label = "penNibLift",
    )
    val inkColor = Color(activeColorArgb)
    val tileBg = if (selected) Color.White else Color.Transparent
    val tileBorder = if (selected) {
        BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
    } else {
        null
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = tileBg,
        shadowElevation = if (selected) 3.dp else 0.dp,
        border = tileBorder,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Live mini stroke squiggle preview above the active nib
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    MiniStyleStrokePreview(
                        style = style,
                        color = inkColor,
                        thicknessWorld = activeThicknessWorld,
                        straightLine = straightLine,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .padding(horizontal = 4.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            // Vertical illustrated pen nib standing upright
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .fillMaxWidth()
                    .offset(y = liftOffsetY),
                contentAlignment = Alignment.BottomCenter,
            ) {
                PenNibIllustration(
                    style = style,
                    accentColor = if (selected) inkColor else Color(0xFF5F6368),
                    selected = selected,
                    modifier = Modifier.size(width = 32.dp, height = 46.dp),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = style.displayNameZh,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFF5F6368),
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
    }
}

/**
 * Live miniature stroke preview drawn directly above the active pen nib, visually distinguishing
 * each of the 5 pen styles (tapered fountain, ribbon calligraphy, uniform ballpoint, soft
 * graphite pencil, expressive thick-thin brush) and reflecting straight-line mode & thickness.
 */
@Composable
private fun MiniStyleStrokePreview(
    style: PenStyle,
    color: Color,
    thicknessWorld: Float,
    straightLine: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas

        val strokeColor = color.copy(alpha = style.alphaMultiplier)
        val normalized = ((thicknessWorld - PenSettings.MIN_THICKNESS_WORLD) /
            (PenSettings.MAX_THICKNESS_WORLD - PenSettings.MIN_THICKNESS_WORLD)).coerceIn(0f, 1f)
        val baseWidthPx = (1.6f + normalized * 4.8f).dp.toPx().coerceAtMost(h * 0.42f)

        val padX = (w * 0.10f).coerceAtLeast(baseWidthPx * 0.6f)
        val startX = padX
        val endX = (w - padX).coerceAtLeast(startX + 2f)
        val midY = h * 0.52f

        if (straightLine) {
            drawLine(
                color = strokeColor,
                start = Offset(startX, midY),
                end = Offset(endX, midY),
                strokeWidth = baseWidthPx,
                cap = if (style == PenStyle.CALLIGRAPHY) StrokeCap.Butt else StrokeCap.Round,
            )
            return@Canvas
        }

        val spanX = endX - startX
        val amp = (h * 0.28f).coerceAtMost((h - baseWidthPx) * 0.42f).coerceAtLeast(1.5f)
        val steps = 20

        when (style) {
            PenStyle.BALLPOINT -> {
                val path = Path().apply {
                    moveTo(startX, midY + amp * 0.45f)
                    cubicTo(
                        startX + spanX * 0.30f,
                        midY - amp * 1.35f,
                        startX + spanX * 0.68f,
                        midY + amp * 1.35f,
                        endX,
                        midY - amp * 0.45f,
                    )
                }
                drawPath(
                    path = path,
                    color = strokeColor,
                    style = Stroke(
                        width = baseWidthPx * 0.85f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            PenStyle.FOUNTAIN -> {
                drawVariableWidthWave(
                    startX = startX,
                    spanX = spanX,
                    midY = midY,
                    amp = amp,
                    steps = steps,
                    color = strokeColor,
                    widthAt = { t ->
                        // Crisp tapering ends with smooth medium belly
                        val env = sin(t * PI).toFloat().coerceAtLeast(0.25f)
                        baseWidthPx * (0.45f + 0.70f * env)
                    },
                )
            }

            PenStyle.CALLIGRAPHY -> {
                drawVariableWidthWave(
                    startX = startX,
                    spanX = spanX,
                    midY = midY,
                    amp = amp,
                    steps = steps,
                    color = strokeColor,
                    cap = StrokeCap.Square,
                    widthAt = { t ->
                        // Ribbon contrast: thin near horizontal peaks, bold on steep downward sweep
                        val slope = abs(cos(t * 2.0 * PI)).toFloat()
                        baseWidthPx * (0.32f + 1.05f * slope)
                    },
                )
            }

            PenStyle.PENCIL -> {
                drawVariableWidthWave(
                    startX = startX,
                    spanX = spanX,
                    midY = midY,
                    amp = amp,
                    steps = steps,
                    color = strokeColor.copy(alpha = 0.62f),
                    widthAt = { baseWidthPx * 1.05f },
                )
                // Subtle graphite grain specks along the path
                for (i in 1 until steps step 2) {
                    val t = i.toFloat() / steps
                    val x = startX + spanX * t
                    val y = midY - sin(t * 2.0 * PI).toFloat() * amp
                    drawCircle(
                        color = color.copy(alpha = 0.32f),
                        radius = (baseWidthPx * 0.24f).coerceAtLeast(0.9f),
                        center = Offset(x, y + if (i % 4 == 1) -0.9f else 0.9f),
                    )
                }
            }

            PenStyle.BRUSH -> {
                drawVariableWidthWave(
                    startX = startX,
                    spanX = spanX,
                    midY = midY,
                    amp = amp,
                    steps = steps,
                    color = strokeColor,
                    widthAt = { t ->
                        // Expressive dramatic thick-to-thin brush swell
                        val swell = (0.28f + 1.32f * sin(t * PI).toFloat() * (0.65f + 0.35f * sin(t * 2.0 * PI).toFloat().coerceAtLeast(0f)))
                        (baseWidthPx * swell).coerceAtMost(h * 0.48f)
                    },
                )
            }
        }
    }
}

private fun DrawScope.drawVariableWidthWave(
    startX: Float,
    spanX: Float,
    midY: Float,
    amp: Float,
    steps: Int,
    color: Color,
    cap: StrokeCap = StrokeCap.Round,
    widthAt: (Float) -> Float,
) {
    var prevX = startX
    var prevY = midY
    for (i in 1..steps) {
        val t = i.toFloat() / steps
        val x = startX + spanX * t
        val y = midY - sin(t * 2.0 * PI).toFloat() * amp
        drawLine(
            color = color,
            start = Offset(prevX, prevY),
            end = Offset(x, y),
            strokeWidth = widthAt((i - 0.5f) / steps).coerceAtLeast(1f),
            cap = cap,
        )
        prevX = x
        prevY = y
    }
}

/**
 * Canvas-drawn upright pen tip illustration for each of the 5 [PenStyle] variants in the popover.
 */
@Composable
private fun PenNibIllustration(
    style: PenStyle,
    accentColor: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val metalLight = Color(0xFFE4E7EC)
        val metalMid = Color(0xFFB5BCC7)
        val outlineColor = if (selected) Color(0xFF2B2F38) else Color(0xFF6B707B)
        val barrelColor = if (selected) accentColor else Color(0xFF9AA0AB)
        val barrelShade = barrelColor.copy(alpha = if (selected) 0.80f else 0.72f)
        val strokeW = 1.25.dp.toPx()

        when (style) {
            PenStyle.FOUNTAIN -> {
                // Classic fountain pen split nib
                val nibTopY = h * 0.06f
                val nibShoulderY = h * 0.36f
                val nibBaseY = h * 0.54f
                val nibPath = Path().apply {
                    moveTo(cx, nibTopY)
                    lineTo(cx + w * 0.25f, nibShoulderY)
                    lineTo(cx + w * 0.19f, nibBaseY)
                    lineTo(cx - w * 0.19f, nibBaseY)
                    lineTo(cx - w * 0.25f, nibShoulderY)
                    close()
                }
                drawPath(nibPath, color = metalLight)
                drawPath(nibPath, color = outlineColor, style = Stroke(width = strokeW, join = StrokeJoin.Round))

                // Center nib slit & breather hole
                drawLine(
                    color = outlineColor,
                    start = Offset(cx, nibTopY + h * 0.03f),
                    end = Offset(cx, h * 0.34f),
                    strokeWidth = strokeW * 0.85f,
                )
                drawCircle(
                    color = outlineColor,
                    radius = w * 0.055f,
                    center = Offset(cx, h * 0.35f),
                )

                // Metallic collar ring
                drawRect(
                    color = metalMid,
                    topLeft = Offset(cx - w * 0.24f, nibBaseY),
                    size = Size(w * 0.48f, h * 0.08f),
                )
                // Barrel
                val barrelTop = nibBaseY + h * 0.08f
                val barrelPath = Path().apply {
                    moveTo(cx - w * 0.25f, barrelTop)
                    lineTo(cx + w * 0.25f, barrelTop)
                    lineTo(cx + w * 0.29f, h * 0.98f)
                    lineTo(cx - w * 0.29f, h * 0.98f)
                    close()
                }
                drawPath(barrelPath, color = barrelColor)
                drawPath(barrelPath, color = outlineColor, style = Stroke(width = strokeW * 0.8f))
            }

            PenStyle.CALLIGRAPHY -> {
                // Slanted oblique flat chisel calligraphy nib
                val nibLeftY = h * 0.14f
                val nibRightY = h * 0.06f
                val nibBaseY = h * 0.50f
                val chiselPath = Path().apply {
                    moveTo(cx - w * 0.22f, nibLeftY)
                    lineTo(cx + w * 0.22f, nibRightY)
                    lineTo(cx + w * 0.20f, nibBaseY)
                    lineTo(cx - w * 0.20f, nibBaseY)
                    close()
                }
                drawPath(chiselPath, color = metalLight)
                drawPath(chiselPath, color = outlineColor, style = Stroke(width = strokeW, join = StrokeJoin.Round))

                // Crisp ink accent along oblique chisel edge
                drawLine(
                    color = accentColor,
                    start = Offset(cx - w * 0.20f, nibLeftY + h * 0.02f),
                    end = Offset(cx + w * 0.20f, nibRightY + h * 0.02f),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Butt,
                )
                // Twin ink feed channels
                drawLine(
                    color = outlineColor.copy(alpha = 0.65f),
                    start = Offset(cx - w * 0.06f, h * 0.16f),
                    end = Offset(cx - w * 0.06f, h * 0.40f),
                    strokeWidth = strokeW * 0.7f,
                )
                drawLine(
                    color = outlineColor.copy(alpha = 0.65f),
                    start = Offset(cx + w * 0.06f, h * 0.13f),
                    end = Offset(cx + w * 0.06f, h * 0.40f),
                    strokeWidth = strokeW * 0.7f,
                )

                // Collar + barrel
                drawRect(
                    color = metalMid,
                    topLeft = Offset(cx - w * 0.24f, nibBaseY),
                    size = Size(w * 0.48f, h * 0.08f),
                )
                val barrelTop = nibBaseY + h * 0.08f
                drawRect(
                    color = barrelColor,
                    topLeft = Offset(cx - w * 0.26f, barrelTop),
                    size = Size(w * 0.52f, h * 0.98f - barrelTop),
                )
                drawRect(
                    color = outlineColor,
                    topLeft = Offset(cx - w * 0.26f, barrelTop),
                    size = Size(w * 0.52f, h * 0.98f - barrelTop),
                    style = Stroke(width = strokeW * 0.8f),
                )
            }

            PenStyle.BALLPOINT -> {
                // Fine needle/conical ballpoint tip + rolling ball
                val tipY = h * 0.08f
                val coneBaseY = h * 0.46f
                // Tiny ink ball at apex
                drawCircle(
                    color = accentColor,
                    radius = w * 0.065f,
                    center = Offset(cx, tipY),
                )
                val conePath = Path().apply {
                    moveTo(cx - w * 0.05f, tipY + h * 0.04f)
                    lineTo(cx + w * 0.05f, tipY + h * 0.04f)
                    lineTo(cx + w * 0.22f, coneBaseY)
                    lineTo(cx - w * 0.22f, coneBaseY)
                    close()
                }
                drawPath(conePath, color = metalLight)
                drawPath(conePath, color = outlineColor, style = Stroke(width = strokeW, join = StrokeJoin.Round))

                // Sleek grip ring + slim barrel
                drawRect(
                    color = metalMid,
                    topLeft = Offset(cx - w * 0.23f, coneBaseY),
                    size = Size(w * 0.46f, h * 0.07f),
                )
                val barrelTop = coneBaseY + h * 0.07f
                drawRect(
                    color = barrelColor,
                    topLeft = Offset(cx - w * 0.23f, barrelTop),
                    size = Size(w * 0.46f, h * 0.98f - barrelTop),
                )
                // Subtle highlight stripe on barrel
                drawLine(
                    color = Color.White.copy(alpha = 0.35f),
                    start = Offset(cx - w * 0.11f, barrelTop + h * 0.05f),
                    end = Offset(cx - w * 0.11f, h * 0.95f),
                    strokeWidth = 1.6.dp.toPx(),
                )
                drawRect(
                    color = outlineColor,
                    topLeft = Offset(cx - w * 0.23f, barrelTop),
                    size = Size(w * 0.46f, h * 0.98f - barrelTop),
                    style = Stroke(width = strokeW * 0.8f),
                )
            }

            PenStyle.PENCIL -> {
                // Sharpened graphite pencil: wood cone + graphite tip + faceted hexagonal body
                val tipY = h * 0.07f
                val woodBaseY = h * 0.46f
                val woodColor = Color(0xFFE6C89E)
                val graphiteColor = if (selected) accentColor.copy(alpha = 0.82f) else Color(0xFF4F545E)

                // Wood cone
                val woodPath = Path().apply {
                    moveTo(cx, tipY)
                    lineTo(cx + w * 0.24f, woodBaseY)
                    lineTo(cx - w * 0.24f, woodBaseY)
                    close()
                }
                drawPath(woodPath, color = woodColor)

                // Graphite lead tip
                val leadPath = Path().apply {
                    moveTo(cx, tipY)
                    lineTo(cx + w * 0.095f, h * 0.22f)
                    lineTo(cx - w * 0.095f, h * 0.22f)
                    close()
                }
                drawPath(leadPath, color = graphiteColor)
                drawPath(woodPath, color = outlineColor, style = Stroke(width = strokeW, join = StrokeJoin.Round))

                // Scalloped wood-to-paint collar + 3 hexagonal pencil facets
                val bodyHeight = h * 0.98f - woodBaseY
                drawRect(
                    color = barrelShade,
                    topLeft = Offset(cx - w * 0.24f, woodBaseY),
                    size = Size(w * 0.16f, bodyHeight),
                )
                drawRect(
                    color = barrelColor,
                    topLeft = Offset(cx - w * 0.08f, woodBaseY),
                    size = Size(w * 0.16f, bodyHeight),
                )
                drawRect(
                    color = barrelColor.copy(alpha = if (selected) 0.65f else 0.55f),
                    topLeft = Offset(cx + w * 0.08f, woodBaseY),
                    size = Size(w * 0.16f, bodyHeight),
                )
                drawRect(
                    color = outlineColor,
                    topLeft = Offset(cx - w * 0.24f, woodBaseY),
                    size = Size(w * 0.48f, bodyHeight),
                    style = Stroke(width = strokeW * 0.8f),
                )
            }

            PenStyle.BRUSH -> {
                // Organic calligraphy brush hair tuft + metallic ferrule + tapered handle
                val tipY = h * 0.05f
                val ferruleTopY = h * 0.48f
                val tuftPath = Path().apply {
                    moveTo(cx, tipY)
                    cubicTo(
                        cx + w * 0.24f,
                        h * 0.20f,
                        cx + w * 0.26f,
                        h * 0.38f,
                        cx + w * 0.19f,
                        ferruleTopY,
                    )
                    lineTo(cx - w * 0.19f, ferruleTopY)
                    cubicTo(
                        cx - w * 0.26f,
                        h * 0.38f,
                        cx - w * 0.22f,
                        h * 0.20f,
                        cx,
                        tipY,
                    )
                    close()
                }
                drawPath(tuftPath, color = if (selected) accentColor else Color(0xFF454A54))
                drawPath(tuftPath, color = outlineColor, style = Stroke(width = strokeW * 0.85f))

                // Subtle bristle sheen highlight
                val sheenPath = Path().apply {
                    moveTo(cx - w * 0.03f, h * 0.16f)
                    quadraticTo(cx - w * 0.12f, h * 0.30f, cx - w * 0.08f, h * 0.43f)
                }
                drawPath(
                    path = sheenPath,
                    color = Color.White.copy(alpha = 0.45f),
                    style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                )

                // Metallic ferrule
                val ferruleHeight = h * 0.11f
                drawRect(
                    color = metalLight,
                    topLeft = Offset(cx - w * 0.21f, ferruleTopY),
                    size = Size(w * 0.42f, ferruleHeight),
                )
                drawRect(
                    color = outlineColor,
                    topLeft = Offset(cx - w * 0.21f, ferruleTopY),
                    size = Size(w * 0.42f, ferruleHeight),
                    style = Stroke(width = strokeW * 0.8f),
                )

                // Handle
                val handleTop = ferruleTopY + ferruleHeight
                val handlePath = Path().apply {
                    moveTo(cx - w * 0.21f, handleTop)
                    lineTo(cx + w * 0.21f, handleTop)
                    lineTo(cx + w * 0.25f, h * 0.98f)
                    lineTo(cx - w * 0.25f, h * 0.98f)
                    close()
                }
                drawPath(handlePath, color = barrelColor)
                drawPath(handlePath, color = outlineColor, style = Stroke(width = strokeW * 0.8f))
            }
        }
    }
}

/**
 * Crisp 20dp monochrome toolbar icon tailored to the active [PenStyle] so the main toolbar
 * visually communicates Fountain, Calligraphy, Ballpoint, Pencil, or Brush at a glance.
 */
@Composable
private fun PenStyleToolbarIcon(
    style: PenStyle,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.65.dp.toPx()

        when (style) {
            PenStyle.FOUNTAIN -> {
                // Classic diagonal fountain nib
                val nib = Path().apply {
                    moveTo(w * 0.14f, h * 0.86f)
                    lineTo(w * 0.34f, h * 0.42f)
                    lineTo(w * 0.62f, h * 0.14f)
                    lineTo(w * 0.86f, h * 0.38f)
                    lineTo(w * 0.58f, h * 0.66f)
                    close()
                }
                drawPath(nib, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
                drawLine(
                    color = tint,
                    start = Offset(w * 0.16f, h * 0.84f),
                    end = Offset(w * 0.45f, h * 0.55f),
                    strokeWidth = sw * 0.85f,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.075f,
                    center = Offset(w * 0.48f, h * 0.52f),
                )
            }

            PenStyle.CALLIGRAPHY -> {
                // Oblique flat chisel calligraphy pen
                val body = Path().apply {
                    moveTo(w * 0.16f, h * 0.78f)
                    lineTo(w * 0.30f, h * 0.90f)
                    lineTo(w * 0.84f, h * 0.36f)
                    lineTo(w * 0.64f, h * 0.16f)
                    close()
                }
                drawPath(body, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
                // Bold flat chisel edge mark
                drawLine(
                    color = tint,
                    start = Offset(w * 0.14f, h * 0.82f),
                    end = Offset(w * 0.34f, h * 0.88f),
                    strokeWidth = sw * 1.4f,
                    cap = StrokeCap.Butt,
                )
                drawLine(
                    color = tint,
                    start = Offset(w * 0.50f, h * 0.30f),
                    end = Offset(w * 0.70f, h * 0.50f),
                    strokeWidth = sw * 0.8f,
                )
            }

            PenStyle.BALLPOINT -> {
                // Slim diagonal ballpoint pen with fine tip
                val body = Path().apply {
                    moveTo(w * 0.24f, h * 0.76f)
                    lineTo(w * 0.74f, h * 0.26f)
                    lineTo(w * 0.84f, h * 0.36f)
                    lineTo(w * 0.34f, h * 0.86f)
                    close()
                }
                drawPath(body, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
                // Fine needle point & ball
                drawLine(
                    color = tint,
                    start = Offset(w * 0.28f, h * 0.80f),
                    end = Offset(w * 0.14f, h * 0.88f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round,
                )
                drawCircle(
                    color = tint,
                    radius = w * 0.06f,
                    center = Offset(w * 0.13f, h * 0.89f),
                )
                // Pocket clip
                drawLine(
                    color = tint,
                    start = Offset(w * 0.54f, h * 0.26f),
                    end = Offset(w * 0.74f, h * 0.14f),
                    strokeWidth = sw * 0.85f,
                    cap = StrokeCap.Round,
                )
            }

            PenStyle.PENCIL -> {
                // Classic diagonal sharpened graphite pencil
                val pencil = Path().apply {
                    moveTo(w * 0.14f, h * 0.86f)
                    lineTo(w * 0.24f, h * 0.58f)
                    lineTo(w * 0.68f, h * 0.14f)
                    lineTo(w * 0.86f, h * 0.32f)
                    lineTo(w * 0.42f, h * 0.76f)
                    close()
                }
                drawPath(pencil, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
                // Collar between wood & body
                drawLine(
                    color = tint,
                    start = Offset(w * 0.25f, h * 0.59f),
                    end = Offset(w * 0.41f, h * 0.75f),
                    strokeWidth = sw * 0.85f,
                )
                // Eraser band at top
                drawLine(
                    color = tint,
                    start = Offset(w * 0.58f, h * 0.24f),
                    end = Offset(w * 0.76f, h * 0.42f),
                    strokeWidth = sw * 0.85f,
                )
            }

            PenStyle.BRUSH -> {
                // Expressive brush handle + teardrop brush tip
                val handle = Path().apply {
                    moveTo(w * 0.44f, h * 0.56f)
                    lineTo(w * 0.78f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.24f)
                    lineTo(w * 0.54f, h * 0.66f)
                    close()
                }
                drawPath(handle, color = tint, style = Stroke(width = sw, join = StrokeJoin.Round))
                // Teardrop brush bristles
                val tuft = Path().apply {
                    moveTo(w * 0.46f, h * 0.56f)
                    cubicTo(w * 0.24f, h * 0.58f, w * 0.24f, h * 0.80f, w * 0.12f, h * 0.88f)
                    cubicTo(w * 0.32f, h * 0.90f, w * 0.52f, h * 0.80f, w * 0.54f, h * 0.64f)
                    close()
                }
                drawPath(tuft, color = tint)
            }
        }
    }
}

@Composable
private fun PenStepButton(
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

private fun formatThicknessBadge(worldUnits: Float): String {
    val rounded = worldUnits.roundToInt()
    return if (abs(worldUnits - rounded) < 0.05f) {
        "$rounded"
    } else {
        String.format(Locale.US, "%.1f", worldUnits)
    }
}
