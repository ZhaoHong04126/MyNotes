package com.example.mynotes.ui.editor

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSettings
import com.example.mynotes.engine.ink.EraserSizePreset

/**
 * Toolbar Eraser button supporting:
 * - First tap: switches the active tool to `ERASER`.
 * - Second tap (when already in `ERASER` mode) or Long-Press: opens a compact Material 3
 *   settings popover directly beneath the button with Erasing Mode (`整筆擦除` / `局部擦除`),
 *   3 Eraser Size presets (`12f` / `24f` / `44f`), Highlighter-Only switch, and `清除整頁`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EraserToolButton(
    selected: Boolean,
    highlightAsTemp: Boolean,
    settings: EraserSettings,
    currentPageHasContent: Boolean,
    isPopoverOpen: Boolean,
    onSelectEraser: () -> Unit,
    onOpenPopover: () -> Unit,
    onDismissPopover: () -> Unit,
    onSelectMode: (EraserMode) -> Unit,
    onSelectSize: (EraserSizePreset) -> Unit,
    onToggleHighlighterOnly: (Boolean) -> Unit,
    onRequestClearPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tooltipLabel = "橡皮擦"

    val containerColor = when {
        highlightAsTemp -> MaterialTheme.colorScheme.errorContainer
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val contentColor = when {
        highlightAsTemp -> MaterialTheme.colorScheme.onErrorContainer
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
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
                            if (selected && !highlightAsTemp) {
                                onOpenPopover()
                            } else {
                                onSelectEraser()
                            }
                        },
                        onLongClick = {
                            onSelectEraser()
                            onOpenPopover()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixOff,
                    contentDescription = tooltipLabel,
                    tint = contentColor,
                    modifier = Modifier.size(21.dp),
                )
            }
        }

        DropdownMenu(
            expanded = isPopoverOpen,
            onDismissRequest = onDismissPopover,
            offset = DpOffset(x = (-72).dp, y = 6.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            ),
        ) {
            EraserSettingsPopoverContent(
                settings = settings,
                currentPageHasContent = currentPageHasContent,
                onSelectMode = onSelectMode,
                onSelectSize = onSelectSize,
                onToggleHighlighterOnly = onToggleHighlighterOnly,
                onClearPageClick = {
                    onDismissPopover()
                    onRequestClearPage()
                },
            )
        }
    }
}

@Composable
private fun EraserSettingsPopoverContent(
    settings: EraserSettings,
    currentPageHasContent: Boolean,
    onSelectMode: (EraserMode) -> Unit,
    onSelectSize: (EraserSizePreset) -> Unit,
    onToggleHighlighterOnly: (Boolean) -> Unit,
    onClearPageClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(276.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // 1. Erasing Mode (Whole Stroke vs Precision Partial)
        Text(
            text = "擦拭方式",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            EraserModeChip(
                label = "整筆擦除",
                selected = settings.mode == EraserMode.WHOLE_STROKE,
                onClick = { onSelectMode(EraserMode.WHOLE_STROKE) },
                modifier = Modifier.weight(1f),
            )
            EraserModeChip(
                label = "局部擦除",
                selected = settings.mode == EraserMode.PRECISION,
                onClick = { onSelectMode(EraserMode.PRECISION) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Eraser Size Presets (Small 12f, Medium 24f, Large 44f)
        Text(
            text = "橡皮擦大小",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EraserSizePreset.entries.forEach { preset ->
                EraserSizePresetChip(
                    preset = preset,
                    selected = settings.sizePreset == preset,
                    onClick = { onSelectSize(preset) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(modifier = Modifier.height(8.dp))

        // 3. Highlighter-Only Filter Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onToggleHighlighterOnly(!settings.eraseHighlighterOnly) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "僅擦除螢光筆",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "保留一般鋼筆筆跡",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = settings.eraseHighlighterOnly,
                onCheckedChange = onToggleHighlighterOnly,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(modifier = Modifier.height(10.dp))

        // 4. Clear Page Button
        val clearBg = if (currentPageHasContent) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        }
        val clearTint = if (currentPageHasContent) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        }

        Surface(
            onClick = onClearPageClick,
            enabled = currentPageHasContent,
            shape = RoundedCornerShape(12.dp),
            color = clearBg,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "清除整頁",
                    tint = clearTint,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "清除整頁",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = clearTint,
                )
            }
        }
    }
}

@Composable
private fun EraserModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = modifier.height(34.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun EraserSizePresetChip(
    preset: EraserSizePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewCircleSize = when (preset) {
        EraserSizePreset.SMALL -> 11.dp
        EraserSizePreset.MEDIUM -> 17.dp
        EraserSizePreset.LARGE -> 24.dp
    }
    val ringColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        Color(0x995F6368)
    }
    val fillColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        Color(0x1F5F6368)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = if (selected) {
            BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.height(26.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(previewCircleSize)
                        .clip(CircleShape)
                        .background(fillColor)
                        .border(1.5.dp, ringColor, CircleShape),
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = preset.displayNameZh,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
