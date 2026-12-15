package com.example.mynotes.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.StrokeWidthPreset
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Samsung Notes / GoodNotes-style split-view tablet note editor:
 * - Compact 2-row top chrome (Title Bar + Writing Toolbar with far-left Sidebar Toggle)
 * - Collapsible left 2-column [PageThumbnailSidebar] (`AnimatedVisibility`)
 * - Right-hand Continuous Vertical Multi-Page Ink Canvas with floating bottom-right page pill
 */
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.statusMessage) {
        val message = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeStatusMessage()
    }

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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        // Row 1: Top Notebook Title Bar
        EditorTopTitleBar(
            title = uiState.notebookTitle,
            currentTemplate = uiState.currentTemplate,
            saveStatus = uiState.saveStatus,
            displayZoomPercent = uiState.displayZoomPercent,
            onBack = onNavigateBack,
            onSelectTemplate = viewModel::updateCurrentPageTemplate,
            onResetZoom = viewModel::resetZoom,
        )

        // Row 2: Writing Toolbar with far-left Sidebar Toggle button
        EditorWritingToolbarRow(
            uiState = uiState,
            onToggleSidebar = viewModel::toggleSidebar,
            onSelectTool = viewModel::selectTool,
            onSelectColor = viewModel::selectColor,
            onSelectWidth = viewModel::selectWidth,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
            onRequestClearPage = {
                if (uiState.currentPageHasContent) {
                    showClearConfirmation = true
                }
            },
        )

        HorizontalDivider(color = Color(0x1F000000))

        // Split-View Workspace: Collapsible Left 2-Column Thumbnail Sidebar + Right Continuous Canvas
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AnimatedVisibility(
                visible = uiState.isSidebarOpen,
                enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
            ) {
                PageThumbnailSidebar(
                    pages = uiState.pages,
                    currentPageIndex = uiState.currentPageIndex,
                    thumbnailRevisions = uiState.thumbnailRevisions,
                    isSelectMode = uiState.isSelectMode,
                    selectedPageIds = uiState.selectedPageIds,
                    isBookmarkFilterActive = uiState.isBookmarkFilterActive,
                    onLoadThumbnail = viewModel::loadThumbnail,
                    onSelectPage = viewModel::scrollToPage,
                    onToggleSelectMode = viewModel::toggleSelectMode,
                    onTogglePageSelection = viewModel::togglePageSelection,
                    onToggleBookmarkFilter = viewModel::toggleBookmarkFilter,
                    onTogglePageBookmark = viewModel::togglePageBookmark,
                    onAddPageAfterCurrent = viewModel::addPageAfterCurrent,
                    onDeleteSelectedPages = viewModel::deleteSelectedPages,
                    onMoveSelectedPageUp = viewModel::moveSelectedPageUp,
                    onMoveSelectedPageDown = viewModel::moveSelectedPageDown,
                )
            }

            // Right Pane: Continuous Vertical Multi-Page Canvas (strictly clipped to pane bounds)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clipToBounds(),
            ) {
                val density = LocalDensity.current
                val viewportWidthPx = constraints.maxWidth.toFloat()
                val viewportHeightPx = constraints.maxHeight.toFloat()
                val topPaddingPx = with(density) { 24.dp.toPx() }

                // React immediately whenever the right-pane width changes (e.g., sidebar opens/closes)
                LaunchedEffect(viewportWidthPx, viewportHeightPx, topPaddingPx) {
                    if (viewportWidthPx > 0f && viewportHeightPx > 0f) {
                        viewModel.onViewportSizeChanged(viewportWidthPx, viewportHeightPx, topPaddingPx)
                    }
                }

                InkCanvasContainer(
                    pages = uiState.pages,
                    strokesByPageId = uiState.strokesByPageId,
                    selectionPageId = uiState.selectionPageId,
                    selectedStrokeIndices = uiState.selectedStrokeIndices,
                    selectionBoundsLocal = uiState.selectionBoundsLocal,
                    activeTool = uiState.selectedTool,
                    activeBrush = uiState.activeBrush,
                    viewport = uiState.viewport,
                    onTransformGesture = viewModel::onTransformGesture,
                    onActivePageTouched = viewModel::onActivePageTouched,
                    onStrokesFinished = viewModel::onStrokesFinished,
                    onEraseDragStarted = viewModel::onEraseDragStarted,
                    onEraseSegment = viewModel::onEraseSegment,
                    onEraseDragEnded = viewModel::onEraseDragEnded,
                    onTempEraserChanged = viewModel::onTempEraserChanged,
                    onLassoCompleted = viewModel::onLassoCompleted,
                    onClearSelection = viewModel::clearSelection,
                    onMoveSelectedStrokes = viewModel::moveSelectedStrokes,
                    modifier = Modifier.fillMaxSize(),
                )

                // Native JLatexMath overlay layer across all visible pages
                MathBlockOverlayLayer(
                    pages = uiState.pages,
                    mathBlocksByPageId = uiState.mathBlocksByPageId,
                    viewport = uiState.viewport,
                    viewportHeightPx = viewportHeightPx,
                    onTapMathBlock = viewModel::openMathBlockEditor,
                    onMoveMathBlock = viewModel::moveMathBlock,
                    modifier = Modifier.fillMaxSize(),
                )

                // Printed TextBlock overlay layer across all visible pages
                TextBlockOverlayLayer(
                    pages = uiState.pages,
                    textBlocksByPageId = uiState.textBlocksByPageId,
                    viewport = uiState.viewport,
                    viewportHeightPx = viewportHeightPx,
                    onTapTextBlock = viewModel::openTextBlockEditor,
                    onMoveTextBlock = viewModel::moveTextBlock,
                    modifier = Modifier.fillMaxSize(),
                )

                // Floating Lasso Selection Action Bar above selected strokes
                val selPageId = uiState.selectionPageId
                val selBounds = uiState.selectionBoundsLocal
                if (uiState.hasSelection && selPageId != null && selBounds != null) {
                    val selPageIndex = uiState.pages.indexOfFirst { it.id == selPageId }
                    if (selPageIndex >= 0) {
                        val menuApproxWidthPx = with(density) { 390.dp.toPx() }
                        val menuApproxHeightPx = with(density) { 52.dp.toPx() }
                        val marginPx = with(density) { 12.dp.toPx() }

                        val worldAnchor = DocumentLayout.pageLocalToWorld(
                            localX = (selBounds.left + selBounds.right) * 0.5f,
                            localY = selBounds.top,
                            pageIndex = selPageIndex,
                        )
                        val screenAnchor = uiState.viewport.worldToScreen(worldAnchor.x, worldAnchor.y)

                        val clampedX = (screenAnchor.x - menuApproxWidthPx * 0.5f)
                            .coerceIn(marginPx, (viewportWidthPx - menuApproxWidthPx - marginPx).coerceAtLeast(marginPx))
                        val clampedY = (screenAnchor.y - menuApproxHeightPx - marginPx)
                            .coerceIn(marginPx, (viewportHeightPx - menuApproxHeightPx - marginPx).coerceAtLeast(marginPx))

                        LassoActionBar(
                            isRecognizingMath = uiState.isRecognizingMath,
                            isRecognizingText = uiState.isRecognizingText,
                            onConvertToMath = viewModel::convertSelectedStrokesToMath,
                            onConvertToText = viewModel::convertSelectedStrokesToText,
                            onDelete = viewModel::deleteSelectedStrokes,
                            onDeselect = viewModel::clearSelection,
                            modifier = Modifier.offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) },
                        )
                    }
                }

                // Bottom-Right Subtle Floating Page Indicator Pill (e.g., "31/63") + S Pen Eraser indicator
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (uiState.isTempEraserActive) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                            shadowElevation = 2.dp,
                        ) {
                            Text(
                                text = "S Pen Eraser",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0x99FFFFFF),
                        border = BorderStroke(0.75.dp, Color(0x22000000)),
                        onClick = viewModel::toggleSidebar,
                    ) {
                        Text(
                            text = "${(uiState.currentPageIndex + 1).coerceAtMost(uiState.totalPages)}/${uiState.totalPages}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xAA1C1F26),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // Bottom-Center Snackbar Host
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 48.dp, start = 24.dp, end = 24.dp),
                )
            }
        }
    }

    uiState.editingMathBlock?.let { block ->
        MathBlockEditDialog(
            block = block,
            onDismiss = viewModel::dismissMathBlockEditor,
            onSaveLatex = viewModel::updateMathBlockLatex,
            onDeleteBlock = viewModel::deleteMathBlock,
            onCopiedToClipboard = {
                viewModel.showStatusMessage("LaTeX copied to clipboard")
            },
        )
    }

    uiState.editingTextBlock?.let { block ->
        TextBlockEditDialog(
            block = block,
            onDismiss = viewModel::dismissTextBlockEditor,
            onSave = viewModel::updateTextBlock,
            onDeleteBlock = viewModel::deleteTextBlock,
            onCopiedToClipboard = {
                viewModel.showStatusMessage("已複製文字至剪貼簿")
            },
        )
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Clear Current Page?") },
            text = {
                Text(
                    "All strokes and math blocks on Page ${uiState.currentPageIndex + 1} will be cleared. You can still Undo this action.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearCurrentPage()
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
private fun EditorTopTitleBar(
    title: String,
    currentTemplate: PageTemplate,
    saveStatus: SaveStatus,
    displayZoomPercent: Int,
    onBack: () -> Unit,
    onSelectTemplate: (PageTemplate) -> Unit,
    onResetZoom: () -> Unit,
) {
    var templateMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f),
        ) {
            ToolbarHoverTooltip(label = "返回書架") {
                IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回書架",
                    )
                }
            }

            Text(
                text = title.ifEmpty { "Notebook" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.width(8.dp))

            val statusLabel = when (saveStatus) {
                SaveStatus.SAVED -> "Saved"
                SaveStatus.SAVING -> "Saving…"
                SaveStatus.UNSAVED -> "Edited"
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Zoom percentage + one-tap fit-to-width reset
            ToolbarHoverTooltip(label = "重設縮放 (100%)") {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    onClick = onResetZoom,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = "重設縮放 (100%)",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "$displayZoomPercent%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            // Current Page Template Picker
            Box {
                ToolbarHoverTooltip(label = "頁面樣式 (${currentTemplate.displayName})") {
                    IconButton(onClick = { templateMenuExpanded = true }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = "頁面樣式 (${currentTemplate.displayName})",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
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
        }
    }
}

@Composable
private fun EditorWritingToolbarRow(
    uiState: EditorUiState,
    onToggleSidebar: () -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onSelectColor: (InkColorPreset) -> Unit,
    onSelectWidth: (StrokeWidthPreset) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRequestClearPage: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Far-left Sidebar Toggle Button (mirrors Samsung Notes / GoodNotes)
        ToolToggleButton(
            icon = Icons.AutoMirrored.Outlined.ViewSidebar,
            tooltipLabel = if (uiState.isSidebarOpen) "收合頁面縮圖列" else "展開頁面縮圖列",
            selected = uiState.isSidebarOpen,
            onClick = onToggleSidebar,
        )

        ToolbarDivider()

        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ToolToggleButton(
                icon = Icons.Rounded.Edit,
                tooltipLabel = "鋼筆",
                selected = uiState.effectiveTool == ToolType.PEN,
                onClick = { onSelectTool(ToolType.PEN) },
            )
            ToolToggleButton(
                icon = Icons.Rounded.BorderColor,
                tooltipLabel = "螢光筆",
                selected = uiState.effectiveTool == ToolType.HIGHLIGHTER,
                onClick = { onSelectTool(ToolType.HIGHLIGHTER) },
            )
            ToolToggleButton(
                icon = Icons.Rounded.AutoFixOff,
                tooltipLabel = "筆畫橡皮擦",
                selected = uiState.effectiveTool == ToolType.ERASER,
                highlightAsTemp = uiState.isTempEraserActive,
                onClick = { onSelectTool(ToolType.ERASER) },
            )
            ToolToggleButton(
                icon = Icons.Rounded.Gesture,
                tooltipLabel = "套索選取 / 轉公式或文字",
                selected = uiState.effectiveTool == ToolType.LASSO,
                onClick = { onSelectTool(ToolType.LASSO) },
            )

            ToolbarDivider()

            InkColorPreset.entries.forEach { preset ->
                ColorSwatchButton(
                    color = Color(preset.colorArgb),
                    tooltipLabel = preset.chineseDisplayName(),
                    selected = uiState.selectedColor == preset &&
                        uiState.effectiveTool != ToolType.ERASER &&
                        uiState.effectiveTool != ToolType.LASSO,
                    onClick = { onSelectColor(preset) },
                )
            }

            ToolbarDivider()

            StrokeWidthPreset.entries.forEach { widthPreset ->
                StrokeWidthButton(
                    widthPreset = widthPreset,
                    tooltipLabel = widthPreset.chineseDisplayName(),
                    selected = uiState.selectedWidth == widthPreset,
                    tintColor = Color(uiState.selectedColor.colorArgb),
                    onClick = { onSelectWidth(widthPreset) },
                )
            }

            ToolbarDivider()

            ToolbarHoverTooltip(label = "復原 (Undo)") {
                IconButton(onClick = onUndo, enabled = uiState.canUndo, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = "復原 (Undo)",
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            ToolbarHoverTooltip(label = "重做 (Redo)") {
                IconButton(onClick = onRedo, enabled = uiState.canRedo, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = "重做 (Redo)",
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            ToolbarHoverTooltip(label = "清除本頁") {
                IconButton(
                    onClick = onRequestClearPage,
                    enabled = uiState.currentPageHasContent,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "清除本頁",
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LassoActionBar(
    isRecognizingMath: Boolean,
    isRecognizingText: Boolean,
    onConvertToMath: () -> Unit,
    onConvertToText: () -> Unit,
    onDelete: () -> Unit,
    onDeselect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = isRecognizingMath || isRecognizingText
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TextButton(
                onClick = onConvertToMath,
                enabled = !isBusy,
            ) {
                if (isRecognizingMath) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("辨識公式…")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Functions,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("公式 (Math)")
                }
            }

            ToolbarDivider()

            TextButton(
                onClick = onConvertToText,
                enabled = !isBusy,
            ) {
                if (isRecognizingText) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("辨識文字…")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Title,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("文字 (Text)")
                }
            }

            ToolbarDivider()

            IconButton(onClick = onDelete, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "刪除選取筆畫",
                    tint = MaterialTheme.colorScheme.error,
                )
            }

            IconButton(onClick = onDeselect, enabled = !isBusy) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "取消選取",
                )
            }
        }
    }
}

/**
 * Shows a Material 3 [PlainTooltip] directly below the toolbar control when the user hovers
 * with S Pen (`PointerType.Stylus` / `PointerType.Eraser`), mouse, or long-presses with a finger.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolbarHoverTooltip(
    label: String,
    content: @Composable () -> Unit,
) {
    val tooltipState = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            positioning = TooltipAnchorPosition.Below,
        ),
        tooltip = {
            PlainTooltip {
                Text(text = label, style = MaterialTheme.typography.labelMedium)
            }
        },
        state = tooltipState,
    ) {
        Box(
            modifier = Modifier.pointerInput(tooltipState) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val isStylusOrMouse = event.changes.any {
                            it.type == PointerType.Stylus ||
                                it.type == PointerType.Eraser ||
                                it.type == PointerType.Mouse
                        }
                        if (!isStylusOrMouse) continue
                        when (event.type) {
                            PointerEventType.Enter -> {
                                scope.launch {
                                    tooltipState.show(MutatePriority.UserInput)
                                }
                            }
                            PointerEventType.Exit,
                            PointerEventType.Press,
                            -> {
                                tooltipState.dismiss()
                            }
                        }
                    }
                }
            },
        ) {
            content()
        }
    }
}

private fun InkColorPreset.chineseDisplayName(): String = when (this) {
    InkColorPreset.BLACK -> "黑色"
    InkColorPreset.BLUE -> "藍色"
    InkColorPreset.RED -> "紅色"
    InkColorPreset.GREEN -> "綠色"
    InkColorPreset.YELLOW -> "黃色"
}

private fun StrokeWidthPreset.chineseDisplayName(): String = when (this) {
    StrokeWidthPreset.FINE -> "細筆 (Fine)"
    StrokeWidthPreset.MEDIUM -> "中筆 (Medium)"
    StrokeWidthPreset.THICK -> "粗筆 (Thick)"
}

@Composable
private fun ToolToggleButton(
    icon: ImageVector,
    tooltipLabel: String,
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

    ToolbarHoverTooltip(label = tooltipLabel) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltipLabel,
                tint = contentColor,
                modifier = Modifier.size(21.dp),
            )
        }
    }
}

@Composable
private fun ColorSwatchButton(
    color: Color,
    tooltipLabel: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ToolbarHoverTooltip(label = tooltipLabel) {
        Box(
            modifier = Modifier
                .size(32.dp)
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
}

@Composable
private fun StrokeWidthButton(
    widthPreset: StrokeWidthPreset,
    tooltipLabel: String,
    selected: Boolean,
    tintColor: Color,
    onClick: () -> Unit,
) {
    val dotDiameter = when (widthPreset) {
        StrokeWidthPreset.FINE -> 6.dp
        StrokeWidthPreset.MEDIUM -> 10.dp
        StrokeWidthPreset.THICK -> 14.dp
    }
    ToolbarHoverTooltip(label = tooltipLabel) {
        Box(
            modifier = Modifier
                .size(34.dp)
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
}

@Composable
private fun ToolbarDivider() {
    Spacer(modifier = Modifier.width(2.dp))
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(22.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    )
    Spacer(modifier = Modifier.width(2.dp))
}
