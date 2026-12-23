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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mynotes.engine.ink.InkColorPalette
import kotlin.math.floor

/**
 * Toolbar ink color swatch supporting GoodNotes / Samsung Notes-style editing & management:
 * - First tap on an unselected swatch selects that color.
 * - Second tap on an already-selected swatch opens the floating `色彩樣本` popover directly beneath
 *   it to edit that swatch's color in place.
 * - Long-press on default slots (0..2) opens the edit popover directly; long-press on user-added
 *   slots (>= 3) shows a quick menu with `"編輯此顏色"` and `"移除此顏色"`.
 */
@Composable
fun ToolbarColorSwatchButton(
    colorArgb: Int,
    defaultColorForSlot: Int?,
    selected: Boolean,
    isDrawingToolActive: Boolean,
    canDelete: Boolean,
    isEditPopoverOpen: Boolean,
    onSelect: () -> Unit,
    onOpenEditPopover: () -> Unit,
    onDismissEditPopover: () -> Unit,
    onUpdateColor: (Int) -> Unit,
    onResetDefaultColor: (() -> Unit)?,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showContextMenu by remember { mutableStateOf(false) }
    val tooltipLabel = InkColorPalette.chineseDisplayName(colorArgb)
    val canResetDefault = onResetDefaultColor != null &&
        defaultColorForSlot != null &&
        InkColorPalette.toOpaqueArgb(colorArgb) != defaultColorForSlot

    Box(modifier = modifier) {
        ToolbarHoverTooltip(
            label = tooltipLabel,
            enableUserInput = false,
            hoverEnabled = !showContextMenu && !isEditPopoverOpen,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .then(
                        if (selected || isEditPopoverOpen) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .combinedClickable(
                        onClick = {
                            if (selected && isDrawingToolActive) {
                                onOpenEditPopover()
                            } else {
                                onSelect()
                            }
                        },
                        onLongClick = {
                            if (canDelete) {
                                showContextMenu = true
                            } else {
                                onSelect()
                                onOpenEditPopover()
                            }
                        },
                    )
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color(colorArgb))
                        .border(0.75.dp, Color.Black.copy(alpha = 0.18f), CircleShape),
                )
            }
        }

        if (canDelete) {
            DropdownMenu(
                expanded = showContextMenu,
                onDismissRequest = { showContextMenu = false },
                offset = DpOffset(x = (-24).dp, y = 4.dp),
                shape = RoundedCornerShape(12.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                shadowElevation = 8.dp,
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "編輯此顏色",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "編輯此顏色",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        showContextMenu = false
                        onSelect()
                        onOpenEditPopover()
                    },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "移除此顏色",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "移除此顏色",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        showContextMenu = false
                        onRemove()
                    },
                )
            }
        }

        DropdownMenu(
            expanded = isEditPopoverOpen,
            onDismissRequest = onDismissEditPopover,
            offset = DpOffset(x = (-120).dp, y = 6.dp),
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.75.dp, Color(0x1F000000)),
        ) {
            SamsungNotesColorPickerContent(
                title = "編輯顏色",
                initialColorArgb = colorArgb,
                canResetDefault = canResetDefault,
                onResetDefault = if (onResetDefaultColor != null) {
                    {
                        onResetDefaultColor()
                        onDismissEditPopover()
                    }
                } else {
                    null
                },
                onDeleteCustom = if (canDelete) {
                    {
                        onDismissEditPopover()
                        onRemove()
                    }
                } else {
                    null
                },
                onCancel = onDismissEditPopover,
                onConfirm = { chosenArgb ->
                    onUpdateColor(chosenArgb)
                    onDismissEditPopover()
                },
            )
        }
    }
}

/**
 * Circular `+` button placed right after the toolbar color swatches, anchoring the floating
 * Samsung Notes-style color swatch matrix popover directly underneath it.
 */
@Composable
fun AddCustomColorButton(
    currentColorArgb: Int,
    isPopoverOpen: Boolean,
    onOpenPopover: () -> Unit,
    onDismissPopover: () -> Unit,
    onConfirmAddColor: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outlineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val fillColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)

    Box(modifier = modifier) {
        ToolbarHoverTooltip(
            label = "新增自訂顏色",
            enableUserInput = false,
            hoverEnabled = !isPopoverOpen,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(fillColor)
                    .clickable(onClick = onOpenPopover),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidthPx = 1.25.dp.toPx()
                    drawCircle(
                        color = outlineColor,
                        radius = (size.minDimension - strokeWidthPx) * 0.5f,
                        style = Stroke(
                            width = strokeWidthPx,
                            pathEffect = PathEffect.dashPathEffect(
                                intervals = floatArrayOf(4.dp.toPx(), 3.dp.toPx()),
                            ),
                        ),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "新增自訂顏色",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-120).dp, y = 6.dp),
            shape = RoundedCornerShape(22.dp),
            containerColor = Color.White,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(0.75.dp, Color(0x1F000000)),
        ) {
            SamsungNotesColorPickerContent(
                title = "色彩樣本",
                initialColorArgb = currentColorArgb,
                onCancel = onDismissPopover,
                onConfirm = { chosenArgb ->
                    onConfirmAddColor(chosenArgb)
                    onDismissPopover()
                },
            )
        }
    }
}

/**
 * Compact Samsung Notes-style floating `色彩樣本` color picker popover featuring:
 * - 13×11 seamless swatch matrix (grayscale + 12 rainbow hue ramps)
 * - Split comparison preview (original vs. newly selected color) + editable `十六進位` / `紅色` / `綠色` / `藍色` readouts
 * - Clean bottom `取消` / `完成` action bar
 */
@Composable
internal fun SamsungNotesColorPickerContent(
    title: String,
    initialColorArgb: Int,
    canResetDefault: Boolean = false,
    onResetDefault: (() -> Unit)? = null,
    onDeleteCustom: (() -> Unit)? = null,
    onCancel: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val previousColorArgb = remember(initialColorArgb) { InkColorPalette.toOpaqueArgb(initialColorArgb) }
    var selectedColorArgb by remember(previousColorArgb) { mutableIntStateOf(previousColorArgb) }

    var hexText by remember(previousColorArgb) {
        mutableStateOf(InkColorPalette.formatHexRgb(previousColorArgb))
    }
    var redText by remember(previousColorArgb) {
        mutableStateOf(((previousColorArgb shr 16) and 0xFF).toString())
    }
    var greenText by remember(previousColorArgb) {
        mutableStateOf(((previousColorArgb shr 8) and 0xFF).toString())
    }
    var blueText by remember(previousColorArgb) {
        mutableStateOf((previousColorArgb and 0xFF).toString())
    }

    fun selectExactArgb(argb: Int) {
        val opaque = InkColorPalette.toOpaqueArgb(argb)
        selectedColorArgb = opaque
        hexText = InkColorPalette.formatHexRgb(opaque)
        redText = ((opaque shr 16) and 0xFF).toString()
        greenText = ((opaque shr 8) and 0xFF).toString()
        blueText = (opaque and 0xFF).toString()
    }

    fun updateFromRgbChannel(r: Int, g: Int, b: Int) {
        val argb = (0xFF shl 24) or
            ((r.coerceIn(0, 255)) shl 16) or
            ((g.coerceIn(0, 255)) shl 8) or
            b.coerceIn(0, 255)
        selectedColorArgb = argb
        hexText = InkColorPalette.formatHexRgb(argb)
    }

    Column(
        modifier = Modifier
            .width(292.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 1. Clean header ("色彩樣本" or "編輯顏色") with optional Reset / Delete action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1A1C1E),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (onResetDefault != null) {
                    ToolbarHoverTooltip(label = "重設預設顏色", enableUserInput = false) {
                        IconButton(
                            onClick = onResetDefault,
                            enabled = canResetDefault,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestartAlt,
                                contentDescription = "重設預設顏色",
                                tint = if (canResetDefault) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color(0x557B808A)
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                if (onDeleteCustom != null) {
                    ToolbarHoverTooltip(label = "移除此顏色", enableUserInput = false) {
                        IconButton(
                            onClick = onDeleteCustom,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "移除此顏色",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2. 13×11 Swatch Matrix
        SwatchMatrixGrid(
            selectedColorArgb = selectedColorArgb,
            onColorPicked = ::selectExactArgb,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(13f / 11f),
        )

        Spacer(modifier = Modifier.height(14.dp))

        // 3. Split Color Comparison Pill + 十六進位 / 紅色 / 綠色 / 藍色 Readout & Direct Input Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Split previous | current color preview pill
            Row(
                modifier = Modifier
                    .width(44.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .border(0.75.dp, Color(0x26000000), RoundedCornerShape(7.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(Color(previousColorArgb))
                        .clickable { selectExactArgb(previousColorArgb) },
                )
                Box(
                    modifier = Modifier
                        .width(0.75.dp)
                        .fillMaxHeight()
                        .background(Color(0x33FFFFFF)),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(Color(selectedColorArgb)),
                )
            }

            val digitsOnlyMax3 = remember {
                InputTransformation {
                    val original = asCharSequence().toString()
                    val digits = original.filter(Char::isDigit).take(3)
                    if (digits != original) {
                        replace(0, length, digits)
                    }
                }
            }
            val hexInputTransformation = remember {
                InputTransformation {
                    val original = asCharSequence().toString()
                    val filtered = original.uppercase().filter { ch ->
                        ch == '#' || ch in '0'..'9' || ch in 'A'..'F'
                    }.take(7)
                    if (filtered != original) {
                        replace(0, length, filtered)
                    }
                }
            }

            // 十六進位 (#RRGGBB)
            CompactColorField(
                label = "十六進位",
                value = hexText,
                onValueChange = { raw ->
                    val filtered = raw.uppercase().filter { ch ->
                        ch == '#' || ch in '0'..'9' || ch in 'A'..'F'
                    }.take(7)
                    hexText = filtered
                    val parsed = InkColorPalette.parseHexRgb(filtered)
                    if (parsed != null) {
                        selectedColorArgb = parsed
                        redText = ((parsed shr 16) and 0xFF).toString()
                        greenText = ((parsed shr 8) and 0xFF).toString()
                        blueText = (parsed and 0xFF).toString()
                    }
                },
                keyboardType = KeyboardType.Ascii,
                inputTransformation = hexInputTransformation,
                modifier = Modifier.weight(1.75f),
            )

            // 紅色 (R)
            CompactColorField(
                label = "紅色",
                value = redText,
                onValueChange = { raw ->
                    val digits = raw.filter(Char::isDigit).take(3)
                    redText = digits
                    digits.toIntOrNull()?.let { r ->
                        val g = (selectedColorArgb shr 8) and 0xFF
                        val b = selectedColorArgb and 0xFF
                        updateFromRgbChannel(r, g, b)
                    }
                },
                keyboardType = KeyboardType.Number,
                inputTransformation = digitsOnlyMax3,
                modifier = Modifier.weight(0.9f),
            )

            // 綠色 (G)
            CompactColorField(
                label = "綠色",
                value = greenText,
                onValueChange = { raw ->
                    val digits = raw.filter(Char::isDigit).take(3)
                    greenText = digits
                    digits.toIntOrNull()?.let { g ->
                        val r = (selectedColorArgb shr 16) and 0xFF
                        val b = selectedColorArgb and 0xFF
                        updateFromRgbChannel(r, g, b)
                    }
                },
                keyboardType = KeyboardType.Number,
                inputTransformation = digitsOnlyMax3,
                modifier = Modifier.weight(0.9f),
            )

            // 藍色 (B)
            CompactColorField(
                label = "藍色",
                value = blueText,
                onValueChange = { raw ->
                    val digits = raw.filter(Char::isDigit).take(3)
                    blueText = digits
                    digits.toIntOrNull()?.let { b ->
                        val r = (selectedColorArgb shr 16) and 0xFF
                        val g = (selectedColorArgb shr 8) and 0xFF
                        updateFromRgbChannel(r, g, b)
                    }
                },
                keyboardType = KeyboardType.Number,
                inputTransformation = digitsOnlyMax3,
                modifier = Modifier.weight(0.9f),
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = Color(0x14000000))
        Spacer(modifier = Modifier.height(4.dp))

        // 4. Bottom Action Bar ("取消" | "完成")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1C1E),
                )
            }
            TextButton(
                onClick = { onConfirm(selectedColorArgb) },
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = "完成",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF1A1C1E),
                )
            }
        }
    }
}

/**
 * 13-column × 11-row Samsung Notes swatch matrix:
 * - Column 0: Grayscale ramp from pure white (#FFFFFF) to pure black (#000000).
 * - Columns 1..12: 12 curated rainbow hues from pale pastel tints (top) through vivid saturated tones
 *   (middle) down to deep rich shades (bottom).
 * Supports both single tap and smooth drag selection across tiles.
 */
@Composable
private fun SwatchMatrixGrid(
    selectedColorArgb: Int,
    onColorPicked: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnColorPicked by rememberUpdatedState(onColorPicked)
    val matrix = SamsungSwatchMatrix
    val rows = matrix.size
    val cols = matrix.first().size

    val selectedCell = remember(selectedColorArgb) {
        findExactOrClosestCell(matrix, selectedColorArgb)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(0.5.dp, Color(0x1F000000), RoundedCornerShape(8.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)

                    fun pickAt(pos: Offset) {
                        val col = floor((pos.x / size.width.coerceAtLeast(1)) * cols)
                            .toInt()
                            .coerceIn(0, cols - 1)
                        val row = floor((pos.y / size.height.coerceAtLeast(1)) * rows)
                            .toInt()
                            .coerceIn(0, rows - 1)
                        latestOnColorPicked(matrix[row][col])
                    }

                    pickAt(down.position)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        if (!change.pressed) break
                        pickAt(change.position)
                        change.consume()
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cellW = size.width / cols
            val cellH = size.height / rows

            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    drawRect(
                        color = Color(matrix[r][c]),
                        topLeft = Offset(c * cellW, r * cellH),
                        size = Size(cellW + 0.6f, cellH + 0.6f),
                    )
                }
            }

            if (selectedCell != null) {
                val [selRow, selCol] = selectedCell
                val topLeft = Offset(selCol * cellW + 1.dp.toPx(), selRow * cellH + 1.dp.toPx())
                val rectSize = Size(
                    (cellW - 2.dp.toPx()).coerceAtLeast(2f),
                    (cellH - 2.dp.toPx()).coerceAtLeast(2f),
                )
                val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                drawRoundRect(
                    color = Color(0x55000000),
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = radius,
                    style = Stroke(width = 3.2.dp.toPx()),
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = topLeft,
                    size = rectSize,
                    cornerRadius = radius,
                    style = Stroke(width = 1.8.dp.toPx()),
                )
            }
        }
    }
}

@Composable
private fun CompactColorField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    modifier: Modifier = Modifier,
    inputTransformation: InputTransformation? = null,
) {
    val textFieldState = rememberTextFieldState(value)
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    LaunchedEffect(value) {
        if (textFieldState.text.toString() != value) {
            textFieldState.setTextAndPlaceCursorAtEnd(value)
        }
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .collect { current ->
                if (current != latestValue) {
                    latestOnValueChange(current)
                }
            }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            color = Color(0xFF7B808A),
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        BasicTextField(
            state = textFieldState,
            inputTransformation = inputTransformation,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            textStyle = TextStyle(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF1A1C1E),
                textAlign = TextAlign.Center,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFFF5F6F8))
                .padding(horizontal = 2.dp, vertical = 3.dp),
        )
    }
}

/**
 * Generates the 11-row × 13-column Samsung Notes swatch matrix:
 * - Col 0: 11-step grayscale from pure white to pure black.
 * - Cols 1..12: 12 rainbow hue columns with pastel tints on top, vivid primaries in the middle,
 *   and deep shades toward the bottom.
 */
private val SamsungSwatchMatrix: List<List<Int>> by lazy {
    val hues = floatArrayOf(
        0f,    // Red
        22f,   // Red-Orange
        38f,   // Orange
        55f,   // Yellow
        88f,   // Lime Green
        132f,  // Emerald Green
        175f,  // Cyan / Teal
        202f,  // Sky Blue
        222f,  // Royal Blue
        262f,  // Indigo / Purple
        296f,  // Magenta / Violet
        334f,  // Rose / Pink
    )
    val rowSaturation = floatArrayOf(
        0.13f, 0.28f, 0.46f, 0.64f, 0.82f, 1.00f,
        1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
    )
    val rowValue = floatArrayOf(
        1.00f, 1.00f, 1.00f, 1.00f, 1.00f, 1.00f,
        0.86f, 0.72f, 0.58f, 0.42f, 0.25f,
    )

    List(11) { row ->
        val grayLevel = ((1f - row / 10f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val grayArgb = (0xFF shl 24) or (grayLevel shl 16) or (grayLevel shl 8) or grayLevel
        buildList(13) {
            add(grayArgb)
            for (hue in hues) {
                add(InkColorPalette.hsvToArgb(hue, rowSaturation[row], rowValue[row]))
            }
        }
    }
}

private fun findExactOrClosestCell(
    matrix: List<List<Int>>,
    targetArgb: Int,
): Pair<Int, Int>? {
    val targetR = (targetArgb shr 16) and 0xFF
    val targetG = (targetArgb shr 8) and 0xFF
    val targetB = targetArgb and 0xFF

    var bestCell: Pair<Int, Int>? = null
    var bestDistSq = Int.MAX_VALUE

    for (r in matrix.indices) {
        val row = matrix[r]
        for (c in row.indices) {
            val cell = row[c]
            if (cell == targetArgb) return r to c
            val dr = ((cell shr 16) and 0xFF) - targetR
            val dg = ((cell shr 8) and 0xFF) - targetG
            val db = (cell and 0xFF) - targetB
            val distSq = dr * dr + dg * dg + db * db
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestCell = r to c
            }
        }
    }
    return if (bestDistSq <= 35 * 35 * 3) bestCell else null
}
