package com.example.mynotes.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.StrokeWidthPreset
import kotlin.math.roundToInt

/**
 * Multi-page low-latency tablet note editor with Material 3 floating toolbars,
 * vector page templates, page navigation, and lifecycle-aware auto-save.
 */
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    var showClearConfirmation by remember { mutableStateOf(false) }

    // Immediately flush unsaved strokes when the app goes into background / ON_PAUSE.
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.flushSaveImmediate()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        InkCanvasContainer(
            pageId = uiState.currentPageId,
            pageTemplate = uiState.currentTemplate,
            strokes = uiState.strokes,
            activeTool = uiState.selectedTool,
            activeBrush = uiState.activeBrush,
            zoomScale = uiState.zoomScale,
            panOffset = uiState.panOffset,
            onTransformGesture = viewModel::onTransformGesture,
            onStrokesFinished = viewModel::onStrokesFinished,
            onEraseDragStarted = viewModel::onEraseDragStarted,
            onEraseSegment = viewModel::onEraseSegment,
            onEraseDragEnded = viewModel::onEraseDragEnded,
            onTempEraserChanged = viewModel::onTempEraserChanged,
            modifier = Modifier.fillMaxSize(),
        )

        // Top-start floating notebook header (Back + Title + Template Picker + Save Indicator)
        NotebookHeaderPill(
            title = uiState.notebookTitle,
            currentTemplate = uiState.currentTemplate,
            saveStatus = uiState.saveStatus,
            onBack = onNavigateBack,
            onSelectTemplate = viewModel::updateCurrentPageTemplate,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 12.dp, start = 16.dp),
        )

        // Top-end / centered floating brush toolbar
        FloatingInkToolbar(
            uiState = uiState,
            onSelectTool = viewModel::selectTool,
            onSelectColor = viewModel::selectColor,
            onSelectWidth = viewModel::selectWidth,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onRequestClearPage = {
                if (uiState.strokes.isNotEmpty()) {
                    showClearConfirmation = true
                }
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 16.dp),
        )

        // Bottom-start multi-page navigation bar ("Page X / Y", Prev, Next, Add Page)
        PageNavigationPill(
            currentPageNumber = uiState.currentPageIndex + 1,
            totalPages = uiState.totalPages,
            canGoPrevious = uiState.canGoPreviousPage,
            canGoNext = uiState.canGoNextPage,
            onPreviousPage = viewModel::goToPreviousPage,
            onNextPage = viewModel::goToNextPage,
            onAddPage = viewModel::addNewPage,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        // Bottom-end Zoom indicator & Reset Zoom (100%) pill
        ZoomHudPill(
            zoomScale = uiState.zoomScale,
            isModified = uiState.isZoomOrPanModified,
            isTempEraserActive = uiState.isTempEraserActive,
            onResetZoom = viewModel::resetZoom,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        )
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear Page?") },
            text = { Text("All strokes on this page will be cleared. You can still Undo this action.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearPage()
                        showClearConfirmation = false
                    },
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun NotebookHeaderPill(
    title: String,
    currentTemplate: PageTemplate,
    saveStatus: SaveStatus,
    onBack: () -> Unit,
    onSelectTemplate: (PageTemplate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var templateMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Notebooks",
                )
            }

            Text(
                text = title.ifEmpty { "Notebook" },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp),
            )

            Box {
                IconButton(onClick = { templateMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.GridOn,
                        contentDescription = "Page Template (${currentTemplate.displayName})",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                DropdownMenu(
                    expanded = templateMenuExpanded,
                    onDismissRequest = { templateMenuExpanded = false },
                ) {
                    listOf(PageTemplate.BLANK, PageTemplate.RULED, PageTemplate.GRID).forEach { template ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (template == currentTemplate) {
                                        "${template.displayName} ✓"
                                    } else {
                                        template.displayName
                                    },
                                )
                            },
                            onClick = {
                                templateMenuExpanded = false
                                onSelectTemplate(template)
                            },
                        )
                    }
                }
            }

            val statusLabel = when (saveStatus) {
                SaveStatus.SAVED -> "Saved"
                SaveStatus.SAVING -> "Saving…"
                SaveStatus.UNSAVED -> "Edited"
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}

@Composable
private fun PageNavigationPill(
    currentPageNumber: Int,
    totalPages: Int,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        tonalElevation = 4.dp,
        shadowElevation = 5.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = onPreviousPage,
                enabled = canGoPrevious,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.NavigateBefore,
                    contentDescription = "Previous Page",
                )
            }

            Text(
                text = "Page $currentPageNumber / $totalPages",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 6.dp),
            )

            IconButton(
                onClick = onNextPage,
                enabled = canGoNext,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.NavigateNext,
                    contentDescription = "Next Page",
                )
            }

            ToolbarDivider()

            IconButton(onClick = onAddPage) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add New Page",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun FloatingInkToolbar(
    uiState: EditorUiState,
    onSelectTool: (ToolType) -> Unit,
    onSelectColor: (InkColorPreset) -> Unit,
    onSelectWidth: (StrokeWidthPreset) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRequestClearPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToolToggleButton(
                icon = Icons.Rounded.Edit,
                contentDescription = "Pressure Pen",
                selected = uiState.effectiveTool == ToolType.PEN,
                onClick = { onSelectTool(ToolType.PEN) },
            )
            ToolToggleButton(
                icon = Icons.Rounded.BorderColor,
                contentDescription = "Highlighter",
                selected = uiState.effectiveTool == ToolType.HIGHLIGHTER,
                onClick = { onSelectTool(ToolType.HIGHLIGHTER) },
            )
            ToolToggleButton(
                icon = Icons.Rounded.AutoFixOff,
                contentDescription = "Stroke Eraser",
                selected = uiState.effectiveTool == ToolType.ERASER,
                highlightAsTemp = uiState.isTempEraserActive,
                onClick = { onSelectTool(ToolType.ERASER) },
            )

            ToolbarDivider()

            InkColorPreset.entries.forEach { preset ->
                ColorSwatchButton(
                    color = Color(preset.colorArgb),
                    contentDescription = preset.displayName,
                    selected = uiState.selectedColor == preset && uiState.effectiveTool != ToolType.ERASER,
                    onClick = { onSelectColor(preset) },
                )
            }

            ToolbarDivider()

            StrokeWidthPreset.entries.forEach { widthPreset ->
                StrokeWidthButton(
                    widthPreset = widthPreset,
                    selected = uiState.selectedWidth == widthPreset,
                    tintColor = Color(uiState.selectedColor.colorArgb),
                    onClick = { onSelectWidth(widthPreset) },
                )
            }

            ToolbarDivider()

            IconButton(onClick = onUndo, enabled = uiState.canUndo) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "Undo",
                )
            }
            IconButton(onClick = onRedo, enabled = uiState.canRedo) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Redo,
                    contentDescription = "Redo",
                )
            }
            IconButton(
                onClick = onRequestClearPage,
                enabled = uiState.strokes.isNotEmpty(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Clear Page",
                )
            }
        }
    }
}

@Composable
private fun ToolToggleButton(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    highlightAsTemp: Boolean = false,
    onClick: () -> Unit,
) {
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

    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ColorSwatchButton(
    color: Color,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(color)
                .border(0.75.dp, Color.Black.copy(alpha = 0.15f), CircleShape),
        )
    }
}

@Composable
private fun StrokeWidthButton(
    widthPreset: StrokeWidthPreset,
    selected: Boolean,
    tintColor: Color,
    onClick: () -> Unit,
) {
    val dotDiameter = when (widthPreset) {
        StrokeWidthPreset.FINE -> 6.dp
        StrokeWidthPreset.MEDIUM -> 10.dp
        StrokeWidthPreset.THICK -> 15.dp
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(dotDiameter)
                .clip(CircleShape)
                .background(tintColor),
        )
    }
}

@Composable
private fun ToolbarDivider() {
    Spacer(modifier = Modifier.width(2.dp))
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(24.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    )
    Spacer(modifier = Modifier.width(2.dp))
}

@Composable
private fun ZoomHudPill(
    zoomScale: Float,
    isModified: Boolean,
    isTempEraserActive: Boolean,
    onResetZoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isTempEraserActive) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                shadowElevation = 3.dp,
            ) {
                Text(
                    text = "S Pen Eraser",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            onClick = onResetZoom,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CenterFocusStrong,
                    contentDescription = "Reset Zoom (100%)",
                    tint = if (isModified) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "${(zoomScale * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (isModified) {
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
