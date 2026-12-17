package com.example.mynotes.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.engine.ink.LaserPointerColorMode
import com.example.mynotes.engine.ink.LaserPointerSettings
import com.example.mynotes.engine.ink.LaserPointerStyle

/**
 * Top-bar / floating Laser Pointer toggle button visible in Reading Mode (mirrors Samsung Notes):
 * - Tap when inactive: activates the Laser Pointer and opens the settings popover.
 * - Tap when active: deactivates the Laser Pointer.
 * - Long-press: activates the Laser Pointer (if needed) and opens the settings popover.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LaserPointerToolButton(
    isActive: Boolean,
    settings: LaserPointerSettings,
    isPopoverOpen: Boolean,
    onActivateAndOpenPopover: () -> Unit,
    onDeactivate: () -> Unit,
    onDismissPopover: () -> Unit,
    onSelectStyle: (LaserPointerStyle) -> Unit,
    onSelectColorMode: (LaserPointerColorMode) -> Unit,
    onSelectSingleColor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tooltipLabel = if (isActive) "雷射游標 (點擊關閉 / 長按設定)" else "開啟雷射游標"
    val containerColor = if (isActive) Color(0xFFE0E3E8) else Color.Transparent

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
                            if (isActive) {
                                onDeactivate()
                            } else {
                                onActivateAndOpenPopover()
                            }
                        },
                        onLongClick = {
                            onActivateAndOpenPopover()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                LaserPointerToolbarIcon(
                    colorMode = settings.colorMode,
                    singleColorArgb = settings.singleColorArgb,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-140).dp, y = 8.dp),
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.75.dp, Color(0x1F000000)),
        ) {
            LaserPointerPopoverContent(
                settings = settings,
                onDismiss = onDismissPopover,
                onSelectStyle = onSelectStyle,
                onSelectColorMode = onSelectColorMode,
                onSelectSingleColor = onSelectSingleColor,
            )
        }
    }
}

/**
 * Samsung Notes-style tilted rainbow/colored laser pointer pen icon.
 */
@Composable
fun LaserPointerToolbarIcon(
    colorMode: LaserPointerColorMode,
    singleColorArgb: Int,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokePx = (w * 0.085f).coerceAtLeast(1.4f)
        val outlineColor = Color(0xFF202124)

        val bodyBrush = if (colorMode == LaserPointerColorMode.RAINBOW) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFFFF3D57),
                    Color(0xFFFFC400),
                    Color(0xFF00E676),
                    Color(0xFF00B0FF),
                    Color(0xFFD500F9),
                ),
                start = Offset(w * 0.15f, h * 0.85f),
                end = Offset(w * 0.85f, h * 0.15f),
            )
        } else {
            val base = Color(singleColorArgb or (0xFF shl 24))
            Brush.linearGradient(
                colors = listOf(base.copy(alpha = 0.72f), base),
                start = Offset(w * 0.15f, h * 0.85f),
                end = Offset(w * 0.85f, h * 0.15f),
            )
        }

        rotate(degrees = 42f, pivot = Offset(w * 0.5f, h * 0.5f)) {
            val bodyLeft = w * 0.34f
            val bodyRight = w * 0.66f
            val bodyTop = h * 0.12f
            val bodyBottom = h * 0.67f
            val tipY = h * 0.90f
            val midX = w * 0.5f

            val penPath = Path().apply {
                moveTo(bodyLeft, bodyTop + h * 0.06f)
                quadraticTo(midX, bodyTop - h * 0.02f, bodyRight, bodyTop + h * 0.06f)
                lineTo(bodyRight, bodyBottom)
                lineTo(midX, tipY)
                lineTo(bodyLeft, bodyBottom)
                close()
            }

            // Fill body with rainbow or active single laser color
            drawPath(path = penPath, brush = bodyBrush)

            // Crisp dark outline
            drawPath(
                path = penPath,
                color = outlineColor,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // Tip divider line
            drawLine(
                color = outlineColor,
                start = Offset(bodyLeft, bodyBottom),
                end = Offset(bodyRight, bodyBottom),
                strokeWidth = strokePx * 0.9f,
            )

            // Bright laser spark dot right at the tip
            drawCircle(
                color = Color.White,
                radius = w * 0.055f,
                center = Offset(midX, tipY - h * 0.03f),
            )
        }
    }
}

@Composable
private fun LaserPointerPopoverContent(
    settings: LaserPointerSettings,
    onDismiss: () -> Unit,
    onSelectStyle: (LaserPointerStyle) -> Unit,
    onSelectColorMode: (LaserPointerColorMode) -> Unit,
    onSelectSingleColor: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(268.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        // Header: "雷射游標" + circular close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "雷射游標",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1F2229),
            )

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF2F3F6))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "關閉",
                    tint = Color(0xFF44474E),
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3 Style Pills: Solid Glowing Line / Hollow White-Core Beam / Glowing Dot
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LaserPointerStyle.entries.forEach { style ->
                val isSelected = settings.style == style
                LaserStylePill(
                    style = style,
                    selected = isSelected,
                    onClick = { onSelectStyle(style) },
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Radio Option 1: 彩虹 (Rainbow)
        LaserColorModeRadioRow(
            label = LaserPointerColorMode.RAINBOW.displayNameZh,
            selected = settings.colorMode == LaserPointerColorMode.RAINBOW,
            onClick = { onSelectColorMode(LaserPointerColorMode.RAINBOW) },
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Radio Option 2: 單色 (Single Color)
        LaserColorModeRadioRow(
            label = LaserPointerColorMode.SINGLE_COLOR.displayNameZh,
            selected = settings.colorMode == LaserPointerColorMode.SINGLE_COLOR,
            onClick = { onSelectColorMode(LaserPointerColorMode.SINGLE_COLOR) },
        )

        // Single-color vivid laser swatch picker (smoothly revealed when 單色 is selected)
        AnimatedVisibility(
            visible = settings.colorMode == LaserPointerColorMode.SINGLE_COLOR,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, start = 4.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val activeSingle = settings.singleColorArgb or (0xFF shl 24)
                LaserPointerSettings.SINGLE_COLOR_PRESETS.forEach { (colorArgb, nameZh) ->
                    val isSelected = colorArgb == activeSingle
                    ToolbarHoverTooltip(label = nameZh, enableUserInput = false) {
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
                                .clickable { onSelectSingleColor(colorArgb) }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Color(colorArgb))
                                    .border(
                                        width = 0.75.dp,
                                        color = Color.Black.copy(alpha = 0.16f),
                                        shape = CircleShape,
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaserStylePill(
    style: LaserPointerStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (selected) Color(0xFFD2D5DC) else Color(0xFFF3F4F6)
    Box(modifier = modifier) {
        ToolbarHoverTooltip(label = style.displayNameZh, enableUserInput = false) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(19.dp))
                    .background(bgColor)
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .padding(horizontal = 12.dp),
                ) {
                    val midY = size.height * 0.5f
                    val midX = size.width * 0.5f
                    val linePad = size.width * 0.14f
                    val startX = linePad
                    val endX = size.width - linePad

                    when (style) {
                        LaserPointerStyle.SOLID_LINE -> {
                            // Layered soft outer glow + solid black core (dp-scaled for high-DPI tablets)
                            drawLine(
                                color = Color.Black.copy(alpha = 0.10f),
                                start = Offset(startX, midY),
                                end = Offset(endX, midY),
                                strokeWidth = 11.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = Color.Black.copy(alpha = 0.22f),
                                start = Offset(startX, midY),
                                end = Offset(endX, midY),
                                strokeWidth = 7.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = Color(0xFF111318),
                                start = Offset(startX, midY),
                                end = Offset(endX, midY),
                                strokeWidth = 4.2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }

                        LaserPointerStyle.HOLLOW_LINE -> {
                            // Layered outer glow + rounded hollow white capsule with crisp black outline
                            val capsuleHeight = 5.4.dp.toPx()
                            val capsuleWidth = (endX - startX).coerceAtLeast(10.dp.toPx())
                            val glowInset = 1.5.dp.toPx()
                            drawLine(
                                color = Color.Black.copy(alpha = 0.11f),
                                start = Offset(startX + glowInset, midY),
                                end = Offset(endX - glowInset, midY),
                                strokeWidth = 12.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = Color.Black.copy(alpha = 0.22f),
                                start = Offset(startX + glowInset * 0.5f, midY),
                                end = Offset(endX - glowInset * 0.5f, midY),
                                strokeWidth = 8.5.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(startX, midY - capsuleHeight * 0.5f),
                                size = Size(capsuleWidth, capsuleHeight),
                                cornerRadius = CornerRadius(capsuleHeight * 0.5f, capsuleHeight * 0.5f),
                            )
                            drawRoundRect(
                                color = Color(0xFF111318),
                                topLeft = Offset(startX, midY - capsuleHeight * 0.5f),
                                size = Size(capsuleWidth, capsuleHeight),
                                cornerRadius = CornerRadius(capsuleHeight * 0.5f, capsuleHeight * 0.5f),
                                style = Stroke(width = 1.7.dp.toPx()),
                            )
                        }

                        LaserPointerStyle.DOT -> {
                            // Layered outer glow + hollow white-core ring dot
                            val center = Offset(midX, midY)
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.10f),
                                radius = 8.5.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.22f),
                                radius = 6.5.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = Color(0xFF111318),
                                radius = 5.0.dp.toPx(),
                                center = center,
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 2.4.dp.toPx(),
                                center = center,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LaserColorModeRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = Color(0xFF3B6BE3),
                unselectedColor = Color(0xFFB5B9C2),
            ),
            modifier = Modifier.size(32.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = Color(0xFF1F2229),
        )
    }
}
