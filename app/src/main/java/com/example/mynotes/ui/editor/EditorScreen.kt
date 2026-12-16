package com.example.mynotes.ui.editor

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSizePreset
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.StrokeThicknessSlots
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
    val view = LocalView.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showClearPageConfirmation by remember { mutableStateOf(false) }

    LaunchedEffect(view) {
        var ctx = view.context
        while (ctx is ContextWrapper && ctx !is Activity) {
            ctx = ctx.baseContext
        }
        val window = (ctx as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.navigationBars())
    }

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
            saveStatus = uiState.saveStatus,
            onBack = onNavigateBack,
        )

        // Row 2: Writing Toolbar with far-left Sidebar Toggle button
        EditorWritingToolbarRow(
            uiState = uiState,
            onToggleSidebar = viewModel::toggleSidebar,
            onSelectTool = viewModel::selectTool,
            onSelectPenStyle = viewModel::selectPenStyle,
            onPenThicknessChange = viewModel::setPenThickness,
            onPenStraightLineChange = viewModel::setPenStraightLine,
            onHighlighterWidthChange = viewModel::setHighlighterWidth,
            onHighlighterOpacityChange = viewModel::setHighlighterOpacity,
            onHighlighterStraightLineChange = viewModel::setHighlighterStraightLine,
            onSelectEraserMode = viewModel::setEraserMode,
            onSelectEraserSize = viewModel::setEraserSize,
            onToggleEraseHighlighterOnly = viewModel::setEraseHighlighterOnly,
            onRequestClearPage = {
                if (uiState.currentPageHasContent) {
                    showClearPageConfirmation = true
                }
            },
            onSelectColorSlot = viewModel::selectColorSlot,
            onUpdateColorSlot = viewModel::updateColorSlot,
            onResetDefaultColorSlot = viewModel::resetDefaultColorSlot,
            onAddCustomColor = viewModel::addCustomColor,
            onRemoveCustomColorSlot = viewModel::removeCustomColorSlot,
            onSelectThicknessSlot = viewModel::selectThicknessSlot,
            onUpdateThicknessSlot = viewModel::updateThicknessSlot,
            onResetThicknessSlot = viewModel::resetThicknessSlot,
            onUndo = viewModel::undo,
            onRedo = viewModel::redo,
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
                    currentTemplate = uiState.currentTemplate,
                    thumbnailRevisions = uiState.thumbnailRevisions,
                    isSelectMode = uiState.isSelectMode,
                    selectedPageIds = uiState.selectedPageIds,
                    isBookmarkFilterActive = uiState.isBookmarkFilterActive,
                    onLoadThumbnail = viewModel::loadThumbnail,
                    onSelectPage = viewModel::scrollToPage,
                    onSelectTemplate = viewModel::updateCurrentPageTemplate,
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
                    eraserRadiusWorld = uiState.eraserSettings.radiusWorld,
                    penStraightLine = uiState.penSettings.straightLine,
                    highlighterStraightLine = uiState.highlighterSettings.straightLine,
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
                        .padding(bottom = 24.dp, start = 24.dp, end = 24.dp),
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

    if (showClearPageConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearPageConfirmation = false },
            title = { Text("清除整頁內容？") },
            text = {
                Text(
                    "第 ${uiState.currentPageIndex + 1} 頁的所有手寫筆跡、公式與文字區塊將被清除，仍可透過「復原」還原。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearCurrentPage()
                        showClearPageConfirmation = false
                    },
                ) {
                    Text("清除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearPageConfirmation = false }) {
                    Text("取消")
                }
            },
        )
    }
}

@Composable
private fun EditorTopTitleBar(
    title: String,
    saveStatus: SaveStatus,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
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
}

@Composable
private fun EditorWritingToolbarRow(
    uiState: EditorUiState,
    onToggleSidebar: () -> Unit,
    onSelectTool: (ToolType) -> Unit,
    onSelectPenStyle: (PenStyle) -> Unit,
    onPenThicknessChange: (Float) -> Unit,
    onPenStraightLineChange: (Boolean) -> Unit,
    onHighlighterWidthChange: (Float) -> Unit,
    onHighlighterOpacityChange: (Float) -> Unit,
    onHighlighterStraightLineChange: (Boolean) -> Unit,
    onSelectEraserMode: (EraserMode) -> Unit,
    onSelectEraserSize: (EraserSizePreset) -> Unit,
    onToggleEraseHighlighterOnly: (Boolean) -> Unit,
    onRequestClearPage: () -> Unit,
    onSelectColorSlot: (Int) -> Unit,
    onUpdateColorSlot: (slotIndex: Int, newColorArgb: Int) -> Unit,
    onResetDefaultColorSlot: (Int) -> Unit,
    onAddCustomColor: (Int) -> Unit,
    onRemoveCustomColorSlot: (Int) -> Unit,
    onSelectThicknessSlot: (Int) -> Unit,
    onUpdateThicknessSlot: (slotIndex: Int, thickness: Float) -> Unit,
    onResetThicknessSlot: (Int) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
) {
    var openThicknessPopoverSlot by remember { mutableStateOf<Int?>(null) }
    var openEditColorSlot by remember { mutableStateOf<Int?>(null) }
    var isAddColorPickerOpen by remember { mutableStateOf(false) }
    var isPenPopoverOpen by remember { mutableStateOf(false) }
    var isHighlighterPopoverOpen by remember { mutableStateOf(false) }
    var isEraserPopoverOpen by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.selectedTool) {
        if (uiState.selectedTool != ToolType.PEN && uiState.selectedTool != ToolType.HIGHLIGHTER) {
            openThicknessPopoverSlot = null
            openEditColorSlot = null
            isAddColorPickerOpen = false
        }
        if (uiState.selectedTool != ToolType.PEN) {
            isPenPopoverOpen = false
        }
        if (uiState.selectedTool != ToolType.HIGHLIGHTER) {
            isHighlighterPopoverOpen = false
        }
        if (uiState.selectedTool != ToolType.ERASER) {
            isEraserPopoverOpen = false
        }
    }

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
            PenToolButton(
                selected = uiState.effectiveTool == ToolType.PEN,
                settings = uiState.penSettings,
                activeThicknessWorld = uiState.activePenThicknessWorld,
                activeColorArgb = uiState.selectedPenColorArgb,
                isPopoverOpen = isPenPopoverOpen,
                onSelectPen = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = false
                    onSelectTool(ToolType.PEN)
                },
                onOpenPopover = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = false
                    isPenPopoverOpen = true
                },
                onDismissPopover = { isPenPopoverOpen = false },
                onSelectPenStyle = onSelectPenStyle,
                onThicknessChange = onPenThicknessChange,
                onStraightLineChange = onPenStraightLineChange,
            )
            HighlighterToolButton(
                selected = uiState.effectiveTool == ToolType.HIGHLIGHTER,
                settings = uiState.highlighterSettings,
                activeColorArgb = uiState.selectedHighlighterColorArgb,
                isPopoverOpen = isHighlighterPopoverOpen,
                onSelectHighlighter = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isEraserPopoverOpen = false
                    onSelectTool(ToolType.HIGHLIGHTER)
                },
                onOpenPopover = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isEraserPopoverOpen = false
                    isHighlighterPopoverOpen = true
                },
                onDismissPopover = { isHighlighterPopoverOpen = false },
                onWidthChange = onHighlighterWidthChange,
                onOpacityChange = onHighlighterOpacityChange,
                onStraightLineChange = onHighlighterStraightLineChange,
            )
            EraserToolButton(
                selected = uiState.effectiveTool == ToolType.ERASER,
                highlightAsTemp = uiState.isTempEraserActive,
                settings = uiState.eraserSettings,
                currentPageHasContent = uiState.currentPageHasContent,
                isPopoverOpen = isEraserPopoverOpen,
                onSelectEraser = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isHighlighterPopoverOpen = false
                    onSelectTool(ToolType.ERASER)
                },
                onOpenPopover = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = true
                },
                onDismissPopover = { isEraserPopoverOpen = false },
                onSelectMode = onSelectEraserMode,
                onSelectSize = onSelectEraserSize,
                onToggleHighlighterOnly = onToggleEraseHighlighterOnly,
                onRequestClearPage = onRequestClearPage,
            )
            ToolToggleButton(
                icon = Icons.Rounded.Gesture,
                tooltipLabel = "套索選取 / 轉公式或文字",
                selected = uiState.effectiveTool == ToolType.LASSO,
                onClick = { onSelectTool(ToolType.LASSO) },
            )

            ToolbarDivider()

            val isDrawingToolActive = uiState.effectiveTool == ToolType.PEN ||
                uiState.effectiveTool == ToolType.HIGHLIGHTER
            val paletteTool = uiState.activePaletteTool
            val defaultColorsForTool = InkColorPalette.defaultColorsFor(paletteTool)

            uiState.colorPalette.forEachIndexed { index, colorArgb ->
                val isDefaultSlot = InkColorPalette.isDefaultColorIndex(paletteTool, index)
                ToolbarColorSwatchButton(
                    slotIndex = index,
                    colorArgb = colorArgb,
                    defaultColorForSlot = defaultColorsForTool.getOrNull(index),
                    selected = uiState.selectedColorIndex == index && isDrawingToolActive,
                    isDrawingToolActive = isDrawingToolActive,
                    canDelete = !isDefaultSlot,
                    isEditPopoverOpen = openEditColorSlot == index,
                    onSelect = {
                        openEditColorSlot = null
                        isAddColorPickerOpen = false
                        isPenPopoverOpen = false
                        isHighlighterPopoverOpen = false
                        onSelectColorSlot(index)
                    },
                    onOpenEditPopover = {
                        openThicknessPopoverSlot = null
                        isAddColorPickerOpen = false
                        isPenPopoverOpen = false
                        isHighlighterPopoverOpen = false
                        isEraserPopoverOpen = false
                        openEditColorSlot = index
                    },
                    onDismissEditPopover = {
                        if (openEditColorSlot == index) {
                            openEditColorSlot = null
                        }
                    },
                    onUpdateColor = { updatedArgb ->
                        onUpdateColorSlot(index, updatedArgb)
                    },
                    onResetDefaultColor = if (isDefaultSlot) {
                        { onResetDefaultColorSlot(index) }
                    } else {
                        null
                    },
                    onRemove = {
                        if (openEditColorSlot == index) {
                            openEditColorSlot = null
                        }
                        onRemoveCustomColorSlot(index)
                    },
                )
            }

            AddCustomColorButton(
                currentColorArgb = uiState.selectedColorArgb,
                isPopoverOpen = isAddColorPickerOpen,
                onOpenPopover = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isPenPopoverOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = false
                    isAddColorPickerOpen = true
                },
                onDismissPopover = { isAddColorPickerOpen = false },
                onConfirmAddColor = onAddCustomColor,
            )

            ToolbarDivider()

            val activeThicknessTool = uiState.activeThicknessTool
            val activeSlots = uiState.activeThicknessSlots
            val activeTintColor = Color(uiState.selectedColorArgb)

            for (slotIndex in 0 until StrokeThicknessSlots.SLOT_COUNT) {
                StrokeThicknessSlotButton(
                    slotIndex = slotIndex,
                    thickness = activeSlots[slotIndex],
                    toolType = activeThicknessTool,
                    selected = uiState.activeThicknessSlotIndex == slotIndex && isDrawingToolActive,
                    isDrawingToolActive = isDrawingToolActive,
                    tintColor = activeTintColor,
                    isPopoverOpen = openThicknessPopoverSlot == slotIndex,
                    onSelectSlot = {
                        openThicknessPopoverSlot = null
                        onSelectThicknessSlot(slotIndex)
                    },
                    onOpenPopover = {
                        openEditColorSlot = null
                        isAddColorPickerOpen = false
                        isPenPopoverOpen = false
                        isHighlighterPopoverOpen = false
                        isEraserPopoverOpen = false
                        openThicknessPopoverSlot = slotIndex
                    },
                    onDismissPopover = {
                        if (openThicknessPopoverSlot == slotIndex) {
                            openThicknessPopoverSlot = null
                        }
                    },
                    onThicknessChange = { updated ->
                        onUpdateThicknessSlot(slotIndex, updated)
                    },
                    onResetToDefault = {
                        onResetThicknessSlot(slotIndex)
                    },
                    penStyle = uiState.activePenStyle,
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
internal fun ToolbarHoverTooltip(
    label: String,
    enableUserInput: Boolean = true,
    hoverEnabled: Boolean = true,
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
        enableUserInput = enableUserInput,
    ) {
        Box(
            modifier = Modifier.pointerInput(tooltipState, hoverEnabled) {
                if (!hoverEnabled) return@pointerInput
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
