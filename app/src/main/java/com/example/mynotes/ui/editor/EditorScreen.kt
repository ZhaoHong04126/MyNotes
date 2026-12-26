package com.example.mynotes.ui.editor

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AddToPhotos
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ai.TutorMode
import com.example.mynotes.engine.elements.ElementStrokeBinder
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSizePreset
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.LaserPointerColorMode
import com.example.mynotes.engine.ink.LaserPointerSettings
import com.example.mynotes.engine.ink.LaserPointerStyle
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.ResizePreviewTransform
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import com.example.mynotes.engine.ink.WorldBounds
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
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    @Suppress("SpellCheckingInspection")
    val snackbarHostState = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showClearPageConfirmation by remember { mutableStateOf(false) }
    var showAiTutorSettingsDialog by remember { mutableStateOf(false) }
    var isLaserPopoverOpen by remember { mutableStateOf(false) }
    var isEditingTitle by remember { mutableStateOf(false) }
    val titleDraftState = rememberTextFieldState("")

    fun startTitleEdit() {
        val current = uiState.notebookTitle
        titleDraftState.edit {
            replace(0, length, current)
            selection = TextRange(0, current.length)
        }
        isEditingTitle = true
    }

    fun commitTitleEdit() {
        val trimmed = titleDraftState.text.toString().trim()
        if (trimmed.isNotEmpty() && trimmed != uiState.notebookTitle) {
            viewModel.renameNotebook(trimmed)
        }
        isEditingTitle = false
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    fun cancelTitleEdit() {
        isEditingTitle = false
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    BackHandler(enabled = uiState.isFullscreen) {
        viewModel.setFullscreen(false)
    }

    BackHandler(enabled = isEditingTitle) {
        cancelTitleEdit()
    }

    BackHandler(enabled = uiState.isInlineTextEditing) {
        viewModel.commitInlineTextEdit()
        keyboardController?.hide()
        focusManager.clearFocus(force = true)
    }

    LaunchedEffect(uiState.isInlineTextEditing) {
        if (!uiState.isInlineTextEditing) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }

    LaunchedEffect(uiState.isFullscreen) {
        if (uiState.isFullscreen && isEditingTitle) {
            commitTitleEdit()
        }
    }

    LaunchedEffect(uiState.isReadingMode, uiState.isLaserPointerActive) {
        if (!uiState.isReadingMode || !uiState.isLaserPointerActive) {
            isLaserPopoverOpen = false
        }
    }

    LaunchedEffect(view, uiState.isFullscreen, isWindowFocused) {
        if (!isWindowFocused) return@LaunchedEffect
        var ctx = view.context
        while (ctx is ContextWrapper && ctx !is Activity) {
            ctx = ctx.baseContext
        }
        val window = (ctx as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (uiState.isFullscreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
    }

    DisposableEffect(view) {
        onDispose {
            var ctx = view.context
            while (ctx is ContextWrapper && ctx !is Activity) {
                ctx = ctx.baseContext
            }
            val window = (ctx as? Activity)?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, view)
            controller.show(WindowInsetsCompat.Type.statusBars())
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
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
        // Row 1: Top Notebook Title Bar (collapses smoothly in Fullscreen mode)
        AnimatedVisibility(
            visible = !uiState.isFullscreen,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            EditorTopTitleBar(
                title = uiState.notebookTitle,
                isEditingTitle = isEditingTitle,
                titleDraftState = titleDraftState,
                onStartEditingTitle = ::startTitleEdit,
                onCommitTitleEdit = ::commitTitleEdit,
                onCancelTitleEdit = ::cancelTitleEdit,
                saveStatus = uiState.saveStatus,
                isReadingMode = uiState.isReadingMode,
                isLaserPointerActive = uiState.isLaserPointerActive,
                laserPointerSettings = uiState.laserPointerSettings,
                isLaserPopoverOpen = isLaserPopoverOpen,
                onBack = {
                    if (isEditingTitle) commitTitleEdit()
                    onNavigateBack()
                },
                onToggleReadingMode = {
                    if (isEditingTitle) commitTitleEdit()
                    viewModel.toggleReadingMode()
                },
                onActivateLaserAndOpenPopover = {
                    if (isEditingTitle) commitTitleEdit()
                    viewModel.setLaserPointerActive(true)
                    isLaserPopoverOpen = true
                },
                onDeactivateLaser = {
                    isLaserPopoverOpen = false
                    viewModel.setLaserPointerActive(false)
                },
                onDismissLaserPopover = { isLaserPopoverOpen = false },
                onSelectLaserStyle = viewModel::setLaserPointerStyle,
                onSelectLaserColorMode = viewModel::setLaserPointerColorMode,
                onSelectLaserSingleColor = viewModel::setLaserPointerSingleColor,
                onEnterFullscreen = {
                    if (isEditingTitle) commitTitleEdit()
                    viewModel.setFullscreen(true)
                },
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
        // Row 2: Writing Toolbar with far-left Sidebar Toggle button (hides cleanly in Reading Mode)
        AnimatedVisibility(
            visible = !uiState.isReadingMode,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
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
                onAdjustTextFontSize = viewModel::adjustActiveOrDefaultTextFontSize,
                onPasteClipboard = { viewModel.pasteClipboardStrokes() },
                onUndo = viewModel::undo,
                onRedo = viewModel::redo,
                loadElementBitmap = viewModel::loadElementBitmap,
                getCachedElementBitmap = viewModel::getCachedElementBitmap,
                onInsertElementAsset = viewModel::insertElementAsset,
                onImportElementImageUri = viewModel::importCustomElementImage,
                onCreateElementCollection = viewModel::createElementCollection,
                onDeleteCustomElementAsset = viewModel::deleteCustomElementAsset,
            )
        }

        if (!uiState.isFullscreen || !uiState.isReadingMode) {
            HorizontalDivider(color = Color(0x1F000000))
        }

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
                val context = LocalContext.current
                val viewportWidthPx = constraints.maxWidth.toFloat()
                val viewportHeightPx = constraints.maxHeight.toFloat()
                val topPaddingPx = with(density) { 24.dp.toPx() }
                var liveSelectionDragOffsetLocal by remember { mutableStateOf(Offset.Zero) }
                var liveBlockDragOffsetLocal by remember { mutableStateOf(Offset.Zero) }
                var liveBlockResizePreview by remember { mutableStateOf<ResizePreviewTransform?>(null) }
                var liveElementDragOffsetLocal by remember { mutableStateOf(Offset.Zero) }
                var liveElementResizePreview by remember { mutableStateOf<ResizePreviewTransform?>(null) }
                var liveLassoResizePreview by remember { mutableStateOf<ResizePreviewTransform?>(null) }
                var isEditingSelectedBlock by remember { mutableStateOf(false) }
                var activeEditorSizeLocal by remember { mutableStateOf(Size(220f, 64f)) }

                LaunchedEffect(uiState.selectionPageId, uiState.selectionBoundsLocal) {
                    liveSelectionDragOffsetLocal = Offset.Zero
                    liveLassoResizePreview = null
                }
                LaunchedEffect(uiState.selectedBlock) {
                    liveBlockDragOffsetLocal = Offset.Zero
                    liveBlockResizePreview = null
                    if (uiState.selectedBlock == null) {
                        isEditingSelectedBlock = false
                    }
                }
                LaunchedEffect(uiState.selectedElement) {
                    liveElementDragOffsetLocal = Offset.Zero
                    liveElementResizePreview = null
                }

                // React immediately whenever the right-pane width changes (e.g., sidebar opens/closes)
                LaunchedEffect(viewportWidthPx, viewportHeightPx, topPaddingPx) {
                    if (viewportWidthPx > 0f && viewportHeightPx > 0f) {
                        viewModel.onViewportSizeChanged(viewportWidthPx, viewportHeightPx, topPaddingPx)
                    }
                }

                val selectedElementRef = uiState.selectedElement
                val selectedElementStrokeIndices = remember(
                    selectedElementRef,
                    uiState.elementBlocksByPageId,
                    uiState.strokesByPageId,
                ) {
                    val ref = selectedElementRef ?: return@remember emptySet()
                    val strokeCount = uiState.strokesByPageId[ref.pageId]?.size ?: 0
                    ElementStrokeBinder.attachedIndicesForElementId(
                        elements = uiState.elementBlocksByPageId[ref.pageId].orEmpty(),
                        elementId = ref.blockId,
                        strokeCount = strokeCount,
                    )
                }

                InkCanvasContainer(
                    pages = uiState.pages,
                    strokesByPageId = uiState.strokesByPageId,
                    selectionPageId = uiState.selectionPageId,
                    selectedStrokeIndices = uiState.selectedStrokeIndices,
                    selectionBoundsLocal = uiState.selectionBoundsLocal,
                    selectionResizePreview = liveLassoResizePreview,
                    activeTool = uiState.selectedTool,
                    activeBrush = uiState.activeBrush,
                    eraserRadiusWorld = uiState.eraserSettings.radiusWorld,
                    penStraightLine = uiState.penSettings.straightLine,
                    highlighterStraightLine = uiState.highlighterSettings.straightLine,
                    isReadingMode = uiState.isReadingMode,
                    viewport = uiState.viewport,
                    onTransformGesture = viewModel::onTransformGesture,
                    onActivePageTouched = viewModel::onActivePageTouched,
                    onStrokesFinished = viewModel::onStrokesFinished,
                    onEraseDragStarted = viewModel::onEraseDragStarted,
                    onEraseSegment = viewModel::onEraseSegment,
                    onEraseDragEnded = viewModel::onEraseDragEnded,
                    onTempEraserChanged = viewModel::onTempEraserChanged,
                    onLassoCompleted = viewModel::onLassoCompleted,
                    onLassoEmptyTap = viewModel::onLassoEmptyTap,
                    onClearSelection = viewModel::clearSelection,
                    onFingerTapPage = viewModel::onFingerTapPage,
                    onTextToolTap = viewModel::onTextToolTap,
                    onSelectionDragPreview = { dxLocal, dyLocal ->
                        liveSelectionDragOffsetLocal = Offset(dxLocal, dyLocal)
                    },
                    onMoveSelectedStrokes = viewModel::moveSelectedStrokes,
                    movingElementPageId = selectedElementRef?.pageId,
                    movingElementStrokeIndices = selectedElementStrokeIndices,
                    movingElementDragOffsetLocal = liveElementDragOffsetLocal,
                    movingElementResizePreview = liveElementResizePreview,
                    highlightedPageId = uiState.highlightedPageId,
                    highlightedWorldBounds = uiState.highlightedWorldBounds,
                    highlightTriggerId = uiState.highlightTriggerId,
                    elementOverlayContent = {
                        ElementBlockCanvasLayer(
                            pages = uiState.pages,
                            elementBlocksByPageId = uiState.elementBlocksByPageId,
                            selectedElementPageId = uiState.selectedElement?.pageId,
                            selectedElementBlockId = uiState.selectedElement?.blockId,
                            liveDragOffsetLocal = liveElementDragOffsetLocal,
                            liveResizePreview = liveElementResizePreview,
                            viewport = uiState.viewport,
                            viewportHeightPx = viewportHeightPx,
                            loadBitmap = viewModel::loadElementBitmap,
                            getCachedBitmap = viewModel::getCachedElementBitmap,
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                // Native JLatexMath overlay layer across all visible pages
                MathBlockOverlayLayer(
                    pages = uiState.pages,
                    mathBlocksByPageId = uiState.mathBlocksByPageId,
                    selectedBlock = uiState.selectedBlock,
                    activeTool = uiState.effectiveTool,
                    isReadingMode = uiState.isReadingMode,
                    lassoSelectionPageId = uiState.selectionPageId,
                    lassoSelectedBlockIds = uiState.selectedMathBlockIds,
                    liveSelectionDragOffsetLocal = liveSelectionDragOffsetLocal,
                    liveSingleBlockResize = liveBlockResizePreview,
                    liveLassoResize = liveLassoResizePreview,
                    viewport = uiState.viewport,
                    viewportHeightPx = viewportHeightPx,
                    onSelectMathBlock = viewModel::selectMathBlock,
                    onMoveMathBlock = viewModel::moveMathBlock,
                    onLiveDragOffsetLocal = { liveBlockDragOffsetLocal = it },
                    modifier = Modifier.fillMaxSize(),
                )

                // Printed TextBlock overlay layer across all visible pages
                TextBlockOverlayLayer(
                    pages = uiState.pages,
                    textBlocksByPageId = uiState.textBlocksByPageId,
                    selectedBlock = uiState.selectedBlock,
                    activeTool = uiState.effectiveTool,
                    isReadingMode = uiState.isReadingMode,
                    lassoSelectionPageId = uiState.selectionPageId,
                    lassoSelectedBlockIds = uiState.selectedTextBlockIds,
                    liveSelectionDragOffsetLocal = liveSelectionDragOffsetLocal,
                    liveSingleBlockResize = liveBlockResizePreview,
                    liveLassoResize = liveLassoResizePreview,
                    viewport = uiState.viewport,
                    viewportHeightPx = viewportHeightPx,
                    onSelectTextBlock = viewModel::selectTextBlock,
                    onMoveTextBlock = viewModel::moveTextBlock,
                    activeTextEditor = uiState.activeTextEditor,
                    onEditTextBlock = viewModel::startEditingTextBlock,
                    onActiveTextDraftChange = viewModel::updateActiveTextDraft,
                    onActiveEditorMeasuredSizeLocal = { w, h ->
                        activeEditorSizeLocal = Size(w, h)
                    },
                    onLiveDragOffsetLocal = { liveBlockDragOffsetLocal = it },
                    onMeasuredSizeLocal = viewModel::syncTextBlockMeasuredSize,
                    modifier = Modifier.fillMaxSize(),
                )

                // Compact floating action bar for active direct on-canvas text editing
                val activeEditor = uiState.activeTextEditor
                if (activeEditor != null && !uiState.isReadingMode) {
                    val editorPageIndex = uiState.pages.indexOfFirst { it.id == activeEditor.pageId }
                    if (editorPageIndex >= 0) {
                        var editorBarSize by remember { mutableStateOf(IntSize.Zero) }
                        val barWidthPx = if (editorBarSize.width > 0) {
                            editorBarSize.width.toFloat()
                        } else {
                            with(density) { 210.dp.toPx() }
                        }
                        val barHeightPx = if (editorBarSize.height > 0) {
                            editorBarSize.height.toFloat()
                        } else {
                            with(density) { 46.dp.toPx() }
                        }
                        val marginPx = with(density) { 12.dp.toPx() }

                        InlineTextEditorActionBar(
                            fontSize = activeEditor.fontSize,
                            colorArgb = activeEditor.colorArgb,
                            paletteColors = uiState.penColors,
                            onSelectColor = viewModel::setActiveTextColor,
                            onDecreaseFontSize = { viewModel.adjustActiveOrDefaultTextFontSize(-1) },
                            onIncreaseFontSize = { viewModel.adjustActiveOrDefaultTextFontSize(1) },
                            onCancel = {
                                viewModel.cancelInlineTextEdit()
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                            },
                            onConfirm = {
                                viewModel.commitInlineTextEdit()
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                            },
                            modifier = Modifier
                                .offset {
                                    val boxW = activeEditorSizeLocal.width.coerceAtLeast(
                                        InlineTextEditorLogic.MIN_INITIAL_BOX_WIDTH_WORLD,
                                    )
                                    val boxH = activeEditorSizeLocal.height.coerceAtLeast(
                                        activeEditor.fontSize * 1.25f,
                                    )
                                    val worldTopCenter = DocumentLayout.pageLocalToWorld(
                                        localX = activeEditor.localX + boxW * 0.5f,
                                        localY = activeEditor.localY,
                                        pageIndex = editorPageIndex,
                                    )
                                    val worldBottomCenter = DocumentLayout.pageLocalToWorld(
                                        localX = activeEditor.localX + boxW * 0.5f,
                                        localY = activeEditor.localY + boxH,
                                        pageIndex = editorPageIndex,
                                    )
                                    val screenTop = uiState.viewport.worldToScreen(worldTopCenter.x, worldTopCenter.y)
                                    val screenBottom = uiState.viewport.worldToScreen(worldBottomCenter.x, worldBottomCenter.y)

                                    val clampedX = (screenTop.x - barWidthPx * 0.5f).coerceIn(
                                        marginPx,
                                        (viewportWidthPx - barWidthPx - marginPx).coerceAtLeast(marginPx),
                                    )
                                    val aboveY = screenTop.y - barHeightPx - marginPx
                                    val desiredY = if (aboveY >= marginPx) aboveY else screenBottom.y + marginPx
                                    val clampedY = desiredY.coerceIn(
                                        marginPx,
                                        (viewportHeightPx - barHeightPx - marginPx).coerceAtLeast(marginPx),
                                    )
                                    IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
                                }
                                .onSizeChanged { editorBarSize = it },
                        )
                    }
                }

                // Live fading glowing Laser Pointer overlay when active in Reading Mode
                if (uiState.isReadingMode && uiState.isLaserPointerActive) {
                    LaserPointerOverlay(
                        settings = uiState.laserPointerSettings,
                        viewport = uiState.viewport,
                        onTransformGesture = viewModel::onTransformGesture,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // Interactive selection frame, resize handles & floating pill for selected ElementBlock
                val activeElementRef = uiState.selectedElement
                val activeElementBlock = uiState.selectedElementBlock
                if (activeElementRef != null && activeElementBlock != null && !uiState.isReadingMode && activeEditor == null && !uiState.hasConversionPreview) {
                    val elementPageIndex = uiState.pages.indexOfFirst { it.id == activeElementRef.pageId }
                    if (elementPageIndex >= 0) {
                        ElementBlockSelectionOverlay(
                            element = activeElementBlock,
                            pageIndex = elementPageIndex,
                            viewport = uiState.viewport,
                            viewportWidthPx = viewportWidthPx,
                            viewportHeightPx = viewportHeightPx,
                            liveDragOffsetLocal = liveElementDragOffsetLocal,
                            liveResizePreview = liveElementResizePreview,
                            onLiveDragOffsetChange = { liveElementDragOffsetLocal = it },
                            onMoveCommit = { newX, newY ->
                                viewModel.moveElementBlock(
                                    pageId = activeElementRef.pageId,
                                    blockId = activeElementRef.blockId,
                                    newLocalX = newX,
                                    newLocalY = newY,
                                )
                            },
                            onResizePreviewChange = { liveElementResizePreview = it },
                            onResizeCommit = { transform ->
                                viewModel.resizeSelectedElementBlock(
                                    anchorX = transform.anchorX,
                                    anchorY = transform.anchorY,
                                    scale = transform.scale,
                                )
                            },
                            onDuplicate = viewModel::duplicateSelectedElementBlock,
                            onApplyScaleFactor = viewModel::scaleSelectedElementByFactor,
                            onDelete = viewModel::deleteSelectedElementBlock,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // Floating Contextual Action Bar for any tapped/selected MathBlock or TextBlock
                val activeBlockRef = uiState.selectedBlock
                val activeMathBlock = uiState.selectedMathBlock
                val activeTextBlock = uiState.selectedTextBlock
                if (activeBlockRef != null && activeEditor == null && !uiState.hasConversionPreview && (activeMathBlock != null || activeTextBlock != null)) {
                    val blockPageIndex = uiState.pages.indexOfFirst { it.id == activeBlockRef.pageId }
                    if (blockPageIndex >= 0) {
                        val blockLeft = activeMathBlock?.x ?: activeTextBlock!!.x
                        val blockTop = activeMathBlock?.y ?: activeTextBlock!!.y
                        val blockWidth = activeMathBlock?.width ?: activeTextBlock!!.width
                        val blockHeight = activeMathBlock?.height ?: activeTextBlock!!.height
                        val blockColor = activeMathBlock?.textColorArgb ?: activeTextBlock!!.color

                        var blockMenuSize by remember { mutableStateOf(IntSize.Zero) }
                        val menuWidthPx = if (blockMenuSize.width > 0) {
                            blockMenuSize.width.toFloat()
                        } else {
                            with(density) { 228.dp.toPx() }
                        }
                        val menuHeightPx = if (blockMenuSize.height > 0) {
                            blockMenuSize.height.toFloat()
                        } else {
                            with(density) { 48.dp.toPx() }
                        }
                        val marginPx = with(density) { 12.dp.toPx() }

                        val blockBoundsLocal = WorldBounds(
                            left = blockLeft,
                            top = blockTop,
                            right = blockLeft + blockWidth,
                            bottom = blockTop + blockHeight,
                        )
                        SelectionCornerHandlesOverlay(
                            boundsLocal = blockBoundsLocal,
                            pageIndex = blockPageIndex,
                            viewport = uiState.viewport,
                            liveDragOffsetLocal = liveBlockDragOffsetLocal,
                            liveResizePreview = liveBlockResizePreview,
                            boxOutsetPx = 0f,
                            minWidthLocal = 48f,
                            minHeightLocal = if (activeBlockRef.kind == SelectedBlockKind.MATH) 32f else 28f,
                            onResizePreview = { liveBlockResizePreview = it },
                            onResizeCommit = { transform ->
                                viewModel.resizeSelectedBlock(
                                    anchorX = transform.anchorX,
                                    anchorY = transform.anchorY,
                                    scale = transform.scale,
                                )
                            },
                            modifier = Modifier.fillMaxSize(),
                        )

                        BlockFloatingActionBar(
                            kind = activeBlockRef.kind,
                            hasClipboardContent = uiState.hasClipboardStrokes,
                            colorArgb = if (activeBlockRef.kind == SelectedBlockKind.TEXT) blockColor else null,
                            paletteColors = uiState.penColors,
                            onSelectColor = if (activeBlockRef.kind == SelectedBlockKind.TEXT) {
                                { chosenArgb -> viewModel.updateSelectedTextBlock(colorArgb = chosenArgb) }
                            } else {
                                null
                            },
                            canSplitText = activeBlockRef.kind == SelectedBlockKind.TEXT &&
                                activeTextBlock != null &&
                                TextUnitSplitter.canSplit(activeTextBlock.text),
                            onSplitText = viewModel::splitSelectedTextBlockIntoUnits,
                            onCut = {
                                val copied = viewModel.cutSelectedBlock()
                                if (copied != null) {
                                    copyTextToSystemClipboard(
                                        context = context,
                                        label = if (activeBlockRef.kind == SelectedBlockKind.MATH) "LaTeX" else "Text",
                                        text = copied,
                                    )
                                }
                            },
                            onCopy = {
                                val copied = viewModel.copySelectedBlock()
                                if (copied != null) {
                                    copyTextToSystemClipboard(
                                        context = context,
                                        label = if (activeBlockRef.kind == SelectedBlockKind.MATH) "LaTeX" else "Text",
                                        text = copied,
                                    )
                                }
                            },
                            onPaste = { viewModel.pasteClipboardStrokes() },
                            onEdit = {
                                if (activeBlockRef.kind == SelectedBlockKind.TEXT) {
                                    viewModel.startEditingTextBlock(activeBlockRef.pageId, activeBlockRef.blockId)
                                } else {
                                    isEditingSelectedBlock = true
                                }
                            },
                            onDelete = viewModel::deleteSelectedBlock,
                            modifier = Modifier
                                .offset {
                                    val effectiveBounds = liveBlockResizePreview?.resizedBounds
                                        ?: WorldBounds(
                                            left = blockLeft + liveBlockDragOffsetLocal.x,
                                            top = blockTop + liveBlockDragOffsetLocal.y,
                                            right = blockLeft + liveBlockDragOffsetLocal.x + blockWidth,
                                            bottom = blockTop + liveBlockDragOffsetLocal.y + blockHeight,
                                        )
                                    val worldTopCenter = DocumentLayout.pageLocalToWorld(
                                        localX = (effectiveBounds.left + effectiveBounds.right) * 0.5f,
                                        localY = effectiveBounds.top,
                                        pageIndex = blockPageIndex,
                                    )
                                    val worldBottomCenter = DocumentLayout.pageLocalToWorld(
                                        localX = (effectiveBounds.left + effectiveBounds.right) * 0.5f,
                                        localY = effectiveBounds.bottom,
                                        pageIndex = blockPageIndex,
                                    )
                                    val screenTop = uiState.viewport.worldToScreen(worldTopCenter.x, worldTopCenter.y)
                                    val screenBottom = uiState.viewport.worldToScreen(worldBottomCenter.x, worldBottomCenter.y)

                                    val clampedX = (screenTop.x - menuWidthPx * 0.5f)
                                        .coerceIn(
                                            marginPx,
                                            (viewportWidthPx - menuWidthPx - marginPx).coerceAtLeast(marginPx),
                                        )
                                    val aboveY = screenTop.y - menuHeightPx - marginPx
                                    val desiredY = if (aboveY >= marginPx) {
                                        aboveY
                                    } else {
                                        screenBottom.y + marginPx
                                    }
                                    val clampedY = desiredY.coerceIn(
                                        marginPx,
                                        (viewportHeightPx - menuHeightPx - marginPx).coerceAtLeast(marginPx),
                                    )
                                    IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
                                }
                                .onSizeChanged { blockMenuSize = it },
                        )

                        if (isEditingSelectedBlock) {
                            BlockEditDialog(
                                kind = activeBlockRef.kind,
                                initialContent = activeMathBlock?.latex ?: activeTextBlock?.text.orEmpty(),
                                colorArgb = blockColor,
                                onDismiss = { isEditingSelectedBlock = false },
                                onConfirm = { updatedText ->
                                    if (activeBlockRef.kind == SelectedBlockKind.MATH) {
                                        viewModel.updateSelectedMathBlock(latex = updatedText)
                                    } else {
                                        viewModel.updateSelectedTextBlock(text = updatedText)
                                    }
                                    isEditingSelectedBlock = false
                                },
                            )
                        }
                    }
                }

                // Floating Lasso Selection Action Bar above selected strokes (hidden while Math/Text preview card is open)
                val selPageId = uiState.selectionPageId
                val selBounds = uiState.selectionBoundsLocal
                if (uiState.hasSelection && !uiState.hasConversionPreview && selPageId != null && selBounds != null) {
                    val selPageIndex = uiState.pages.indexOfFirst { it.id == selPageId }
                    if (selPageIndex >= 0) {
                        var lassoMenuSize by remember { mutableStateOf(IntSize.Zero) }
                        val menuWidthPx = if (lassoMenuSize.width > 0) {
                            lassoMenuSize.width.toFloat()
                        } else {
                            with(density) { 312.dp.toPx() }
                        }
                        val menuHeightPx = if (lassoMenuSize.height > 0) {
                            lassoMenuSize.height.toFloat()
                        } else {
                            with(density) { 48.dp.toPx() }
                        }
                        val marginPx = with(density) { 12.dp.toPx() }

                        SelectionCornerHandlesOverlay(
                            boundsLocal = selBounds,
                            pageIndex = selPageIndex,
                            viewport = uiState.viewport,
                            liveDragOffsetLocal = liveSelectionDragOffsetLocal,
                            liveResizePreview = liveLassoResizePreview,
                            boxOutsetPx = 8f,
                            minWidthLocal = 40f,
                            minHeightLocal = 28f,
                            onResizePreview = { liveLassoResizePreview = it },
                            onResizeCommit = { transform ->
                                viewModel.scaleSelectedLassoItems(
                                    anchorX = transform.anchorX,
                                    anchorY = transform.anchorY,
                                    scale = transform.scale,
                                )
                            },
                            modifier = Modifier.fillMaxSize(),
                        )

                        val isAllHighlighters = uiState.selectionIsAllHighlighters
                        val singleBlockInLasso = uiState.singleLassoSelectedBlockRef
                        LassoActionBar(
                            hasSelectedStrokes = uiState.hasSelectedStrokes,
                            isTextOnlySelection = uiState.isTextOnlySelection,
                            hasGroupedTextSelection = uiState.hasGroupedTextSelection,
                            textSelectionColorArgb = uiState.selectedTextBlocksPrimaryColorArgb,
                            textPaletteColors = uiState.penColors,
                            singleSelectedBlockKind = singleBlockInLasso?.kind,
                            isRecognizingMath = uiState.isRecognizingMath,
                            isRecognizingText = uiState.isRecognizingText,
                            isRecognizingMixed = uiState.isRecognizingMixed,
                            isRunningTutor = uiState.isRunningTutor,
                            hasClipboardStrokes = uiState.hasClipboardStrokes,
                            selectionColorArgb = uiState.selectionPrimaryColorArgb,
                            selectionThicknessWorld = uiState.selectionAverageThicknessWorld,
                            selectionIsAllHighlighters = isAllHighlighters,
                            stylePaletteColors = if (isAllHighlighters) {
                                uiState.highlighterColors
                            } else {
                                uiState.penColors
                            },
                            styleThicknessSlots = if (isAllHighlighters) {
                                uiState.highlighterThicknessSlots
                            } else {
                                uiState.penThicknessSlots
                            },
                            onCut = viewModel::cutSelectedStrokes,
                            onCopy = viewModel::copySelectedStrokes,
                            onPaste = { viewModel.pasteClipboardStrokes() },
                            onEditSingleBlock = {
                                if (singleBlockInLasso != null) {
                                    when (singleBlockInLasso.kind) {
                                        SelectedBlockKind.MATH -> {
                                            viewModel.selectMathBlock(
                                                singleBlockInLasso.pageId,
                                                singleBlockInLasso.blockId,
                                            )
                                            isEditingSelectedBlock = true
                                        }
                                        SelectedBlockKind.TEXT -> {
                                            viewModel.startEditingTextBlock(
                                                singleBlockInLasso.pageId,
                                                singleBlockInLasso.blockId,
                                            )
                                        }
                                    }
                                }
                            },
                            onBeginStyleEdit = viewModel::beginSelectionStyleEdit,
                            onPreviewStyleColor = viewModel::previewSelectionColor,
                            onPreviewStyleThickness = viewModel::previewSelectionThickness,
                            onResetStylePreview = viewModel::resetSelectionStylePreview,
                            onCommitStyleEdit = viewModel::commitSelectionStyleEdit,
                            onConvertToMath = viewModel::convertSelectedStrokesToMath,
                            onConvertToText = { viewModel.convertSelectedStrokesToText() },
                            onConvertToMixed = viewModel::convertSelectedStrokesToMixed,
                            onRunAiTutor = viewModel::requestAiTutor,
                            onSaveAsElement = viewModel::saveSelectedStrokesAsElement,
                            onRecolorTextBlocks = viewModel::recolorSelectedTextBlocks,
                            onUngroupTextBlocks = viewModel::ungroupSelectedTextBlocks,
                            onDelete = viewModel::deleteSelectedStrokes,
                            modifier = Modifier
                                .offset {
                                    val previewBounds = liveLassoResizePreview?.resizedBounds
                                        ?: selBounds.offset(
                                            liveSelectionDragOffsetLocal.x,
                                            liveSelectionDragOffsetLocal.y,
                                        )
                                    val worldAnchor = DocumentLayout.pageLocalToWorld(
                                        localX = (previewBounds.left + previewBounds.right) * 0.5f,
                                        localY = previewBounds.top,
                                        pageIndex = selPageIndex,
                                    )
                                    val screenAnchor = uiState.viewport.worldToScreen(
                                        worldAnchor.x,
                                        worldAnchor.y,
                                    )
                                    val clampedX = (screenAnchor.x - menuWidthPx * 0.5f)
                                        .coerceIn(
                                            marginPx,
                                            (viewportWidthPx - menuWidthPx - marginPx).coerceAtLeast(marginPx),
                                        )
                                    val clampedY = (screenAnchor.y - menuHeightPx - marginPx)
                                        .coerceIn(
                                            marginPx,
                                            (viewportHeightPx - menuHeightPx - marginPx).coerceAtLeast(marginPx),
                                        )
                                    IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
                                }
                                .onSizeChanged { lassoMenuSize = it },
                        )
                    }
                }

                // Side-by-Side Non-Destructive Math Conversion Preview Popover
                val mathPreview = uiState.mathPreviewState
                if (mathPreview != null) {
                    val previewPageIndex = uiState.pages.indexOfFirst { it.id == mathPreview.pageId }
                    if (previewPageIndex >= 0) {
                        var previewCardSize by remember { mutableStateOf(IntSize.Zero) }
                        val cardWidthPx = if (previewCardSize.width > 0) {
                            previewCardSize.width.toFloat()
                        } else {
                            with(density) { 332.dp.toPx() }
                        }
                        val cardHeightPx = if (previewCardSize.height > 0) {
                            previewCardSize.height.toFloat()
                        } else {
                            with(density) { 188.dp.toPx() }
                        }
                        val gapPx = with(density) { 16.dp.toPx() }
                        val marginPx = with(density) { 12.dp.toPx() }

                        MathConversionPreviewCard(
                            previewState = mathPreview,
                            onLatexChange = viewModel::updateMathPreviewLatex,
                            onSelectColor = viewModel::updateMathPreviewColor,
                            onSelectCandidate = viewModel::selectMathPreviewCandidate,
                            onReplace = viewModel::confirmMathPreviewReplace,
                            onKeepBoth = viewModel::confirmMathPreviewKeepBoth,
                            onCancel = viewModel::dismissMathPreview,
                            modifier = Modifier
                                .offset {
                                    val dragOffset = liveSelectionDragOffsetLocal
                                    val shiftedBounds = mathPreview.targetBounds.offset(
                                        dragOffset.x,
                                        dragOffset.y,
                                    )
                                    val worldTopLeft = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.left,
                                        localY = shiftedBounds.top,
                                        pageIndex = previewPageIndex,
                                    )
                                    val worldBottomRight = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.right,
                                        localY = shiftedBounds.bottom,
                                        pageIndex = previewPageIndex,
                                    )
                                    val screenTopLeft = uiState.viewport.worldToScreen(
                                        worldTopLeft.x,
                                        worldTopLeft.y,
                                    )
                                    val screenBottomRight = uiState.viewport.worldToScreen(
                                        worldBottomRight.x,
                                        worldBottomRight.y,
                                    )
                                    val pos = MathPreviewPositioning.computeCardScreenPosition(
                                        selLeftPx = screenTopLeft.x,
                                        selTopPx = screenTopLeft.y,
                                        selRightPx = screenBottomRight.x,
                                        selBottomPx = screenBottomRight.y,
                                        cardWidthPx = cardWidthPx,
                                        cardHeightPx = cardHeightPx,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        gapPx = gapPx,
                                        marginPx = marginPx,
                                    )
                                    IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                                }
                                .onSizeChanged { previewCardSize = it },
                        )
                    }
                }

                // Side-by-Side Non-Destructive Handwritten Text Conversion Preview Popover
                val textPreview = uiState.textPreviewState
                if (textPreview != null) {
                    val previewPageIndex = uiState.pages.indexOfFirst { it.id == textPreview.pageId }
                    if (previewPageIndex >= 0) {
                        var textPreviewCardSize by remember { mutableStateOf(IntSize.Zero) }
                        val cardWidthPx = if (textPreviewCardSize.width > 0) {
                            textPreviewCardSize.width.toFloat()
                        } else {
                            with(density) { 332.dp.toPx() }
                        }
                        val cardHeightPx = if (textPreviewCardSize.height > 0) {
                            textPreviewCardSize.height.toFloat()
                        } else {
                            with(density) { 220.dp.toPx() }
                        }
                        val gapPx = with(density) { 16.dp.toPx() }
                        val marginPx = with(density) { 12.dp.toPx() }

                        TextConversionPreviewCard(
                            previewState = textPreview,
                            onTextChange = viewModel::updateTextPreviewContent,
                            onSelectLanguage = viewModel::reRecognizeTextPreviewWithLanguage,
                            onReplace = viewModel::confirmTextPreviewReplace,
                            onKeepBoth = viewModel::confirmTextPreviewKeepBoth,
                            onCancel = viewModel::dismissTextPreview,
                            modifier = Modifier
                                .offset {
                                    val dragOffset = liveSelectionDragOffsetLocal
                                    val shiftedBounds = textPreview.targetBounds.offset(
                                        dragOffset.x,
                                        dragOffset.y,
                                    )
                                    val worldTopLeft = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.left,
                                        localY = shiftedBounds.top,
                                        pageIndex = previewPageIndex,
                                    )
                                    val worldBottomRight = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.right,
                                        localY = shiftedBounds.bottom,
                                        pageIndex = previewPageIndex,
                                    )
                                    val screenTopLeft = uiState.viewport.worldToScreen(
                                        worldTopLeft.x,
                                        worldTopLeft.y,
                                    )
                                    val screenBottomRight = uiState.viewport.worldToScreen(
                                        worldBottomRight.x,
                                        worldBottomRight.y,
                                    )
                                    val pos = MathPreviewPositioning.computeCardScreenPosition(
                                        selLeftPx = screenTopLeft.x,
                                        selTopPx = screenTopLeft.y,
                                        selRightPx = screenBottomRight.x,
                                        selBottomPx = screenBottomRight.y,
                                        cardWidthPx = cardWidthPx,
                                        cardHeightPx = cardHeightPx,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        gapPx = gapPx,
                                        marginPx = marginPx,
                                    )
                                    IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                                }
                                .onSizeChanged { textPreviewCardSize = it },
                        )
                    }
                }

                // Side-by-Side Non-Destructive Hybrid Mixed Text + Inline Math ("T+Σ") Preview Popover
                val mixedPreview = uiState.mixedPreviewState
                if (mixedPreview != null) {
                    val previewPageIndex = uiState.pages.indexOfFirst { it.id == mixedPreview.pageId }
                    if (previewPageIndex >= 0) {
                        var mixedPreviewCardSize by remember { mutableStateOf(IntSize.Zero) }
                        val cardWidthPx = if (mixedPreviewCardSize.width > 0) {
                            mixedPreviewCardSize.width.toFloat()
                        } else {
                            with(density) { 344.dp.toPx() }
                        }
                        val cardHeightPx = if (mixedPreviewCardSize.height > 0) {
                            mixedPreviewCardSize.height.toFloat()
                        } else {
                            with(density) { 236.dp.toPx() }
                        }
                        val gapPx = with(density) { 16.dp.toPx() }
                        val marginPx = with(density) { 12.dp.toPx() }

                        MixedConversionPreviewCard(
                            previewState = mixedPreview,
                            onContentChange = viewModel::updateMixedPreviewContent,
                            onToggleSegmentKind = viewModel::toggleMixedSegmentKind,
                            onReplace = viewModel::confirmMixedPreviewReplace,
                            onKeepBoth = viewModel::confirmMixedPreviewKeepBoth,
                            onCancel = viewModel::dismissMixedPreview,
                            modifier = Modifier
                                .offset {
                                    val dragOffset = liveSelectionDragOffsetLocal
                                    val shiftedBounds = mixedPreview.targetBounds.offset(
                                        dragOffset.x,
                                        dragOffset.y,
                                    )
                                    val worldTopLeft = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.left,
                                        localY = shiftedBounds.top,
                                        pageIndex = previewPageIndex,
                                    )
                                    val worldBottomRight = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.right,
                                        localY = shiftedBounds.bottom,
                                        pageIndex = previewPageIndex,
                                    )
                                    val screenTopLeft = uiState.viewport.worldToScreen(
                                        worldTopLeft.x,
                                        worldTopLeft.y,
                                    )
                                    val screenBottomRight = uiState.viewport.worldToScreen(
                                        worldBottomRight.x,
                                        worldBottomRight.y,
                                    )
                                    val pos = MathPreviewPositioning.computeCardScreenPosition(
                                        selLeftPx = screenTopLeft.x,
                                        selTopPx = screenTopLeft.y,
                                        selRightPx = screenBottomRight.x,
                                        selBottomPx = screenBottomRight.y,
                                        cardWidthPx = cardWidthPx,
                                        cardHeightPx = cardHeightPx,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        gapPx = gapPx,
                                        marginPx = marginPx,
                                    )
                                    IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                                }
                                .onSizeChanged { mixedPreviewCardSize = it },
                        )
                    }
                }

                // Floating AI Proof Tutor Feedback Card
                val tutorCard = uiState.tutorCardState
                if (tutorCard != null) {
                    val tutorPageIndex = uiState.pages.indexOfFirst { it.id == tutorCard.pageId }
                    if (tutorPageIndex >= 0) {
                        var tutorCardSize by remember { mutableStateOf(IntSize.Zero) }
                        val cardWidthPx = if (tutorCardSize.width > 0) {
                            tutorCardSize.width.toFloat()
                        } else {
                            with(density) { 376.dp.toPx() }
                        }
                        val cardHeightPx = if (tutorCardSize.height > 0) {
                            tutorCardSize.height.toFloat()
                        } else {
                            with(density) { 420.dp.toPx() }
                        }
                        val gapPx = with(density) { 16.dp.toPx() }
                        val marginPx = with(density) { 12.dp.toPx() }

                        TutorFeedbackCard(
                            cardState = tutorCard,
                            onHighlightLine = viewModel::highlightTutorLine,
                            onKeepFeedback = viewModel::keepTutorFeedbackOnPage,
                            onDismiss = viewModel::dismissTutorCard,
                            onRetry = { viewModel.runAiTutor(tutorCard.mode) },
                            onOpenSettings = { showAiTutorSettingsDialog = true },
                            modifier = Modifier
                                .offset {
                                    val dragOffset = liveSelectionDragOffsetLocal
                                    val shiftedBounds = tutorCard.targetBounds.offset(
                                        dragOffset.x,
                                        dragOffset.y,
                                    )
                                    val worldTopLeft = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.left,
                                        localY = shiftedBounds.top,
                                        pageIndex = tutorPageIndex,
                                    )
                                    val worldBottomRight = DocumentLayout.pageLocalToWorld(
                                        localX = shiftedBounds.right,
                                        localY = shiftedBounds.bottom,
                                        pageIndex = tutorPageIndex,
                                    )
                                    val screenTopLeft = uiState.viewport.worldToScreen(
                                        worldTopLeft.x,
                                        worldTopLeft.y,
                                    )
                                    val screenBottomRight = uiState.viewport.worldToScreen(
                                        worldBottomRight.x,
                                        worldBottomRight.y,
                                    )
                                    val pos = MathPreviewPositioning.computeCardScreenPosition(
                                        selLeftPx = screenTopLeft.x,
                                        selTopPx = screenTopLeft.y,
                                        selRightPx = screenBottomRight.x,
                                        selBottomPx = screenBottomRight.y,
                                        cardWidthPx = cardWidthPx,
                                        cardHeightPx = cardHeightPx,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        gapPx = gapPx,
                                        marginPx = marginPx,
                                    )
                                    IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
                                }
                                .onSizeChanged { tutorCardSize = it },
                        )
                    }
                }

                // Floating Tap-to-Paste Pill when user taps an empty page spot in Lasso mode with clipboard content
                val anchorPageId = uiState.pasteAnchorPageId
                val anchorLocal = uiState.pasteAnchorLocal
                if (!uiState.hasSelection && uiState.hasPasteAnchor && anchorPageId != null && anchorLocal != null) {
                    val anchorPageIndex = uiState.pages.indexOfFirst { it.id == anchorPageId }
                    if (anchorPageIndex >= 0) {
                        var pastePillSize by remember { mutableStateOf(IntSize.Zero) }
                        val pillWidthPx = if (pastePillSize.width > 0) {
                            pastePillSize.width.toFloat()
                        } else {
                            with(density) { 96.dp.toPx() }
                        }
                        val pillHeightPx = if (pastePillSize.height > 0) {
                            pastePillSize.height.toFloat()
                        } else {
                            with(density) { 46.dp.toPx() }
                        }
                        val marginPx = with(density) { 12.dp.toPx() }
                        val worldAnchor = DocumentLayout.pageLocalToWorld(
                            localX = anchorLocal.x,
                            localY = anchorLocal.y,
                            pageIndex = anchorPageIndex,
                        )
                        val screenAnchor = uiState.viewport.worldToScreen(worldAnchor.x, worldAnchor.y)
                        val clampedX = (screenAnchor.x - pillWidthPx * 0.5f)
                            .coerceIn(marginPx, (viewportWidthPx - pillWidthPx - marginPx).coerceAtLeast(marginPx))
                        val clampedY = (screenAnchor.y - pillHeightPx - marginPx)
                            .coerceIn(marginPx, (viewportHeightPx - pillHeightPx - marginPx).coerceAtLeast(marginPx))

                        FloatingPasteAnchorBar(
                            onPasteHere = viewModel::pasteAtAnchor,
                            onDismiss = viewModel::dismissPasteAnchor,
                            modifier = Modifier
                                .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                                .onSizeChanged { pastePillSize = it },
                        )
                    }
                }

                // Top-Right Floating Exit Fullscreen Control (matches Samsung Notes Screenshot 2;
                // also surfaces Reading Mode & Laser Pointer when presenting in Fullscreen + Reading Mode)
                androidx.compose.animation.AnimatedVisibility(
                    visible = uiState.isFullscreen,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 12.dp, end = 14.dp),
                ) {
                    if (uiState.isReadingMode) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White.copy(alpha = 0.94f),
                            shadowElevation = 4.dp,
                            border = BorderStroke(0.75.dp, Color(0x1F000000)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                ReadingModeToggleButton(
                                    isReadingMode = true,
                                    onClick = viewModel::toggleReadingMode,
                                )
                                LaserPointerToolButton(
                                    isActive = uiState.isLaserPointerActive,
                                    settings = uiState.laserPointerSettings,
                                    isPopoverOpen = isLaserPopoverOpen,
                                    onActivateAndOpenPopover = {
                                        viewModel.setLaserPointerActive(true)
                                        isLaserPopoverOpen = true
                                    },
                                    onDeactivate = {
                                        isLaserPopoverOpen = false
                                        viewModel.setLaserPointerActive(false)
                                    },
                                    onDismissPopover = { isLaserPopoverOpen = false },
                                    onSelectStyle = viewModel::setLaserPointerStyle,
                                    onSelectColorMode = viewModel::setLaserPointerColorMode,
                                    onSelectSingleColor = viewModel::setLaserPointerSingleColor,
                                )
                                ToolbarHoverTooltip(label = "關閉") {
                                    IconButton(
                                        onClick = { viewModel.setFullscreen(false) },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.FullscreenExit,
                                            contentDescription = "離開全螢幕",
                                            tint = Color(0xFF1F2229),
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        ToolbarHoverTooltip(label = "關閉") {
                            Surface(
                                onClick = { viewModel.setFullscreen(false) },
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.95f),
                                shadowElevation = 4.dp,
                                border = BorderStroke(0.75.dp, Color(0x1F000000)),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.FullscreenExit,
                                        contentDescription = "離開全螢幕",
                                        tint = Color(0xFF1F2229),
                                        modifier = Modifier.size(21.dp),
                                    )
                                }
                            }
                        }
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

            if (isEditingTitle) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                commitTitleEdit()
                            }
                        },
                )
            }
        }
    }

    if (showClearPageConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearPageConfirmation = false },
            title = { Text("清除整頁內容？") },
            text = {
                Text(
                    "第 ${uiState.currentPageIndex + 1} 頁的所有手寫筆跡、公式、文字區塊與素材將被清除，仍可透過「復原」還原。",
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

    val pendingPrivacyMode = uiState.pendingTutorModeForPrivacy
    if (pendingPrivacyMode != null) {
        val privacyBody = if (uiState.isAiDemoMode) {
            "目前未設定後端網址，將使用本機離線示範資料演示「${pendingPrivacyMode.titleZh}」流程，不會上傳任何圖片或文字。\n\n日後若接上 FastAPI 後端，僅在您手動點擊時，才會將選取區塊圖片與本地辨識轉錄文字傳送至該後端 AI 模型。"
        } else {
            "執行「${pendingPrivacyMode.titleZh}」時，僅會將您目前圈選區域的圖片與本地 OCR 轉錄文字傳送至已設定的後端 AI 模型進行分析；其餘筆記內容維持 100% 離線儲存。"
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissAiPrivacyNotice,
            title = { Text("AI 證明輔導隱私說明") },
            text = { Text(privacyBody) },
            confirmButton = {
                TextButton(onClick = viewModel::acceptAiPrivacyNoticeAndRun) {
                    Text("同意並繼續")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showAiTutorSettingsDialog = true }) {
                        Text("設定後端")
                    }
                    TextButton(onClick = viewModel::dismissAiPrivacyNotice) {
                        Text("取消")
                    }
                }
            },
        )
    }

    if (showAiTutorSettingsDialog) {
        AiTutorSettingsDialog(
            initialBaseUrl = uiState.aiBackendBaseUrl,
            onTestConnection = viewModel::testAiTutorBackendConnection,
            onSave = { url ->
                viewModel.saveAiTutorBackendUrl(url)
                showAiTutorSettingsDialog = false
            },
            onDismiss = { showAiTutorSettingsDialog = false },
        )
    }
}

@Composable
private fun EditorTopTitleBar(
    title: String,
    isEditingTitle: Boolean,
    titleDraftState: TextFieldState,
    onStartEditingTitle: () -> Unit,
    onCommitTitleEdit: () -> Unit,
    onCancelTitleEdit: () -> Unit,
    saveStatus: SaveStatus,
    isReadingMode: Boolean,
    isLaserPointerActive: Boolean,
    laserPointerSettings: LaserPointerSettings,
    isLaserPopoverOpen: Boolean,
    onBack: () -> Unit,
    onToggleReadingMode: () -> Unit,
    onActivateLaserAndOpenPopover: () -> Unit,
    onDeactivateLaser: () -> Unit,
    onDismissLaserPopover: () -> Unit,
    onSelectLaserStyle: (LaserPointerStyle) -> Unit,
    onSelectLaserColorMode: (LaserPointerColorMode) -> Unit,
    onSelectLaserSingleColor: (Int) -> Unit,
    onEnterFullscreen: () -> Unit,
) {
    val titleFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isEditingTitle) {
        if (isEditingTitle) {
            titleFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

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

        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    enabled = isEditingTitle,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCommitTitleEdit,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isEditingTitle) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .widthIn(min = 140.dp, max = 360.dp)
                        .height(34.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            titleFocusRequester.requestFocus()
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            state = titleDraftState,
                            inputTransformation = InputTransformation {
                                val current = asCharSequence()
                                for (index in current.indices) {
                                    val ch = current[index]
                                    if (ch == '\n' || ch == '\r') {
                                        replace(index, index + 1, " ")
                                    }
                                }
                            },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            onKeyboardAction = { onCommitTitleEdit() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(titleFocusRequester)
                                .onPreviewKeyEvent { keyEvent ->
                                    when (keyEvent.key) {
                                        Key.Enter, Key.NumPadEnter -> {
                                            if (keyEvent.type == KeyEventType.KeyUp) {
                                                onCommitTitleEdit()
                                            }
                                            true
                                        }
                                        Key.Escape -> {
                                            if (keyEvent.type == KeyEventType.KeyUp) {
                                                onCancelTitleEdit()
                                            }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                            decorator = { innerTextField ->
                                if (titleDraftState.text.isEmpty()) {
                                    Text(
                                        text = "輸入筆記本名稱",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.width(4.dp))

                ToolbarHoverTooltip(label = "儲存名稱") {
                    IconButton(
                        onClick = onCommitTitleEdit,
                        enabled = titleDraftState.text.isNotBlank(),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "儲存名稱",
                            tint = if (titleDraftState.text.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                ToolbarHoverTooltip(label = "取消") {
                    IconButton(
                        onClick = onCancelTitleEdit,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "取消",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            } else {
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    ToolbarHoverTooltip(label = "變更筆記本名稱") {
                        Text(
                            text = title.ifEmpty { "Notebook" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onStartEditingTitle)
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                val statusLabel = when (saveStatus) {
                    SaveStatus.SAVED -> "Saved"
                    SaveStatus.SAVING -> "Saving…"
                    SaveStatus.UNSAVED -> "Edited"
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        // Reading Mode toggle button (Book icon)
        ReadingModeToggleButton(
            isReadingMode = isReadingMode,
            onClick = onToggleReadingMode,
        )

        // Laser Pointer button appears directly beside Reading Mode when Reading Mode is active
        AnimatedVisibility(
            visible = isReadingMode,
            enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
            LaserPointerToolButton(
                isActive = isLaserPointerActive,
                settings = laserPointerSettings,
                isPopoverOpen = isLaserPopoverOpen,
                onActivateAndOpenPopover = onActivateLaserAndOpenPopover,
                onDeactivate = onDeactivateLaser,
                onDismissPopover = onDismissLaserPopover,
                onSelectStyle = onSelectLaserStyle,
                onSelectColorMode = onSelectLaserColorMode,
                onSelectSingleColor = onSelectLaserSingleColor,
            )
        }

        // Fullscreen toggle button
        ToolbarHoverTooltip(label = "全螢幕") {
            IconButton(
                onClick = onEnterFullscreen,
                modifier = Modifier.size(38.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fullscreen,
                    contentDescription = "全螢幕",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun ReadingModeToggleButton(
    isReadingMode: Boolean,
    onClick: () -> Unit,
) {
    val label = if (isReadingMode) "關閉 [閱讀模式]" else "開啟 [閱讀模式]"
    val containerColor = if (isReadingMode) Color(0xFFE0E3E8) else Color.Transparent
    ToolbarHoverTooltip(label = label) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(containerColor)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(21.dp),
            )
        }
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
    onAdjustTextFontSize: (deltaSteps: Int) -> Unit,
    onPasteClipboard: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    loadElementBitmap: suspend (String?) -> Bitmap?,
    getCachedElementBitmap: (String?) -> Bitmap?,
    onInsertElementAsset: (ElementAsset) -> Unit,
    onImportElementImageUri: (Uri, String) -> Unit,
    onCreateElementCollection: (String, String?) -> Unit,
    onDeleteCustomElementAsset: (String) -> Unit,
) {
    var openThicknessPopoverSlot by remember { mutableStateOf<Int?>(null) }
    var openEditColorSlot by remember { mutableStateOf<Int?>(null) }
    var isAddColorPickerOpen by remember { mutableStateOf(false) }
    var isPenPopoverOpen by remember { mutableStateOf(false) }
    var isHighlighterPopoverOpen by remember { mutableStateOf(false) }
    var isEraserPopoverOpen by remember { mutableStateOf(false) }
    var isElementsPopoverOpen by remember { mutableStateOf(false) }

    LaunchedEffect(uiState.selectedTool) {
        if (uiState.selectedTool != ToolType.PEN &&
            uiState.selectedTool != ToolType.HIGHLIGHTER &&
            uiState.selectedTool != ToolType.SHAPE &&
            uiState.selectedTool != ToolType.TEXT
        ) {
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
            ToolToggleButton(
                tooltipLabel = "文字工具 (點選頁面輸入)",
                selected = uiState.effectiveTool == ToolType.TEXT,
                onClick = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = false
                    onSelectTool(ToolType.TEXT)
                },
            ) { tint ->
                TextToolIcon(
                    tint = tint,
                    contentDescription = "文字工具 (點選頁面輸入)",
                    modifier = Modifier.size(24.dp),
                )
            }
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
                tooltipLabel = "套索選取 / 轉公式或文字",
                selected = uiState.effectiveTool == ToolType.LASSO,
                onClick = { onSelectTool(ToolType.LASSO) },
            ) { tint ->
                LassoToolIcon(
                    tint = tint,
                    contentDescription = "套索選取 / 轉公式或文字",
                    modifier = Modifier.size(24.dp),
                )
            }
            ToolToggleButton(
                tooltipLabel = "幾何圖形辨識",
                selected = uiState.effectiveTool == ToolType.SHAPE,
                onClick = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = false
                    onSelectTool(ToolType.SHAPE)
                },
            ) { tint ->
                ShapeToolIcon(
                    tint = tint,
                    contentDescription = "幾何圖形辨識",
                    modifier = Modifier.size(24.dp),
                )
            }
            // GoodNotes-style Elements (素材 / 貼紙 / 數學圖表) button right next to Shape tool
            ElementsToolButton(
                isPopoverOpen = isElementsPopoverOpen,
                recentAssets = uiState.recentElementAssets,
                customAssets = uiState.customElementAssets,
                elementCollections = uiState.elementCollections,
                loadBitmap = loadElementBitmap,
                getCachedBitmap = getCachedElementBitmap,
                onOpenPopover = {
                    openThicknessPopoverSlot = null
                    openEditColorSlot = null
                    isAddColorPickerOpen = false
                    isPenPopoverOpen = false
                    isHighlighterPopoverOpen = false
                    isEraserPopoverOpen = false
                    isElementsPopoverOpen = true
                },
                onDismissPopover = { isElementsPopoverOpen = false },
                onInsertAsset = onInsertElementAsset,
                onImportImageUri = onImportElementImageUri,
                onCreateCollection = onCreateElementCollection,
                onDeleteCustomAsset = onDeleteCustomElementAsset,
            )
            if (uiState.hasClipboardStrokes) {
                ToolbarHoverTooltip(label = "貼上") {
                    IconButton(
                        onClick = onPasteClipboard,
                        modifier = Modifier.size(38.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = "貼上",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            ToolbarDivider()

            val isDrawingToolActive = uiState.effectiveTool == ToolType.PEN ||
                uiState.effectiveTool == ToolType.HIGHLIGHTER ||
                uiState.effectiveTool == ToolType.SHAPE ||
                uiState.effectiveTool == ToolType.TEXT
            val paletteTool = uiState.activePaletteTool
            val defaultColorsForTool = InkColorPalette.defaultColorsFor(paletteTool)

            uiState.colorPalette.forEachIndexed { index, colorArgb ->
                val isDefaultSlot = InkColorPalette.isDefaultColorIndex(paletteTool, index)
                ToolbarColorSwatchButton(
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

            if (uiState.effectiveTool == ToolType.TEXT) {
                TextFontSizeToolbarControl(
                    fontSize = uiState.activeTextEditor?.fontSize ?: uiState.textFontSize,
                    onDecreaseFontSize = { onAdjustTextFontSize(-1) },
                    onIncreaseFontSize = { onAdjustTextFontSize(1) },
                )
            } else {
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
    hasSelectedStrokes: Boolean,
    isTextOnlySelection: Boolean,
    hasGroupedTextSelection: Boolean,
    textSelectionColorArgb: Int,
    textPaletteColors: List<Int>,
    singleSelectedBlockKind: SelectedBlockKind?,
    isRecognizingMath: Boolean,
    isRecognizingText: Boolean,
    isRecognizingMixed: Boolean,
    isRunningTutor: Boolean,
    hasClipboardStrokes: Boolean,
    selectionColorArgb: Int,
    selectionThicknessWorld: Float,
    selectionIsAllHighlighters: Boolean,
    stylePaletteColors: List<Int>,
    styleThicknessSlots: StrokeThicknessSlots,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onEditSingleBlock: () -> Unit,
    onBeginStyleEdit: () -> Unit,
    onPreviewStyleColor: (Int) -> Unit,
    onPreviewStyleThickness: (Float) -> Unit,
    onResetStylePreview: () -> Unit,
    onCommitStyleEdit: () -> Unit,
    onConvertToMath: () -> Unit,
    onConvertToText: () -> Unit,
    onConvertToMixed: () -> Unit,
    onRunAiTutor: (TutorMode) -> Unit,
    onSaveAsElement: () -> Unit,
    onRecolorTextBlocks: (Int) -> Unit,
    onUngroupTextBlocks: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBusy = isRecognizingMath || isRecognizingText || isRecognizingMixed || isRunningTutor
    val mathLabel = if (isRecognizingMath) "辨識公式…" else "公式 (Math)"
    val textLabel = if (isRecognizingText) "辨識文字…" else "文字 (Text)"
    val mixedLabel = if (isRecognizingMixed) "辨識混合內容…" else "混合文字與公式 (T+Σ)"
    var isStylePopoverOpen by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            onCommitStyleEdit()
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // Cut
            ToolbarHoverTooltip(
                label = "剪下",
                showAbove = true,
            ) {
                IconButton(
                    onClick = {
                        if (isStylePopoverOpen) {
                            isStylePopoverOpen = false
                            onCommitStyleEdit()
                        }
                        onCut()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = "剪下",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Copy
            ToolbarHoverTooltip(
                label = "複製",
                showAbove = true,
            ) {
                IconButton(
                    onClick = {
                        if (isStylePopoverOpen) {
                            isStylePopoverOpen = false
                            onCommitStyleEdit()
                        }
                        onCopy()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "複製",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Paste
            ToolbarHoverTooltip(
                label = "貼上",
                showAbove = true,
            ) {
                IconButton(
                    onClick = {
                        if (isStylePopoverOpen) {
                            isStylePopoverOpen = false
                            onCommitStyleEdit()
                        }
                        onPaste()
                    },
                    enabled = !isBusy && hasClipboardStrokes,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = "貼上",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Change Style & OCR actions are shown when handwritten strokes are part of the selection
            if (hasSelectedStrokes) {
                // Change Style (Color & Thickness) with live preview popover
                Box {
                    ToolbarHoverTooltip(
                        label = "變更模式 (粗細與顏色)",
                        hoverEnabled = !isStylePopoverOpen,
                        showAbove = true,
                    ) {
                        IconButton(
                            onClick = {
                                if (isStylePopoverOpen) {
                                    isStylePopoverOpen = false
                                    onCommitStyleEdit()
                                } else {
                                    onBeginStyleEdit()
                                    isStylePopoverOpen = true
                                }
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isStylePopoverOpen) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                ),
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = if (isStylePopoverOpen) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = "變更模式 (粗細與顏色)",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = isStylePopoverOpen,
                        onDismissRequest = {
                            isStylePopoverOpen = false
                            onCommitStyleEdit()
                        },
                        offset = DpOffset(x = (-108).dp, y = 8.dp),
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        shadowElevation = 10.dp,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                        ),
                    ) {
                        LassoStylePopoverContent(
                            currentColorArgb = selectionColorArgb,
                            currentThicknessWorld = selectionThicknessWorld,
                            isAllHighlighters = selectionIsAllHighlighters,
                            paletteColors = stylePaletteColors,
                            thicknessSlots = styleThicknessSlots,
                            onSelectColor = onPreviewStyleColor,
                            onChangeThickness = onPreviewStyleThickness,
                            onResetStyle = onResetStylePreview,
                        )
                    }
                }

                ToolbarDivider()

                ToolbarHoverTooltip(
                    label = mathLabel,
                    showAbove = true,
                ) {
                    IconButton(
                        onClick = {
                            if (isStylePopoverOpen) {
                                isStylePopoverOpen = false
                                onCommitStyleEdit()
                            }
                            onConvertToMath()
                        },
                        enabled = !isBusy,
                        modifier = Modifier.size(38.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        if (isRecognizingMath) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Functions,
                                contentDescription = mathLabel,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                ToolbarHoverTooltip(
                    label = textLabel,
                    showAbove = true,
                ) {
                    IconButton(
                        onClick = {
                            if (isStylePopoverOpen) {
                                isStylePopoverOpen = false
                                onCommitStyleEdit()
                            }
                            onConvertToText()
                        },
                        enabled = !isBusy,
                        modifier = Modifier.size(38.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        if (isRecognizingText) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Title,
                                contentDescription = textLabel,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // Hybrid Mixed Text + Inline Math ("T+Σ") button
                ToolbarHoverTooltip(
                    label = mixedLabel,
                    showAbove = true,
                ) {
                    Box(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !isBusy) {
                                if (isStylePopoverOpen) {
                                    isStylePopoverOpen = false
                                    onCommitStyleEdit()
                                }
                                onConvertToMixed()
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isRecognizingMixed) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text(
                                text = "T+Σ",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!isBusy) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }

                ToolbarDivider()

                // Opt-in AI Proof Tutor actions: 批改 / 解釋 / 驗算
                val tutorModes = listOf(
                    TutorMode.CHECK_PROOF,
                    TutorMode.EXPLAIN,
                    TutorMode.CALCULATE,
                )
                tutorModes.forEach { tutorMode ->
                    ToolbarHoverTooltip(
                        label = tutorMode.titleZh,
                        showAbove = true,
                    ) {
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    MaterialTheme.colorScheme.primaryContainer.copy(
                                        alpha = if (!isBusy) 0.72f else 0.3f,
                                    ),
                                )
                                .clickable(enabled = !isBusy) {
                                    if (isStylePopoverOpen) {
                                        isStylePopoverOpen = false
                                        onCommitStyleEdit()
                                    }
                                    onRunAiTutor(tutorMode)
                                }
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isRunningTutor && tutorMode == TutorMode.CHECK_PROOF) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Text(
                                    text = tutorMode.shortLabelZh,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (!isBusy) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                ToolbarDivider()

                // Bonus: Save lasso-selected strokes as reusable custom element ("存為素材")
                ToolbarHoverTooltip(
                    label = "存為素材",
                    showAbove = true,
                ) {
                    IconButton(
                        onClick = {
                            if (isStylePopoverOpen) {
                                isStylePopoverOpen = false
                                onCommitStyleEdit()
                            }
                            onSaveAsElement()
                        },
                        enabled = !isBusy,
                        modifier = Modifier.size(38.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AddToPhotos,
                            contentDescription = "存為素材",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            } else if (isTextOnlySelection) {
                ToolbarDivider()
                if (singleSelectedBlockKind == SelectedBlockKind.TEXT) {
                    ToolbarHoverTooltip(
                        label = "編輯文字",
                        showAbove = true,
                    ) {
                        IconButton(
                            onClick = onEditSingleBlock,
                            modifier = Modifier.size(38.dp),
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "編輯文字",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
                BlockColorPickerButton(
                    currentColorArgb = textSelectionColorArgb,
                    paletteColors = textPaletteColors,
                    tooltipLabel = "文字顏色",
                    onSelectColor = onRecolorTextBlocks,
                )
                if (hasGroupedTextSelection) {
                    ToolbarHoverTooltip(
                        label = "取消群組",
                        showAbove = true,
                    ) {
                        IconButton(
                            onClick = onUngroupTextBlocks,
                            modifier = Modifier.size(38.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LinkOff,
                                contentDescription = "取消群組",
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            } else if (singleSelectedBlockKind != null) {
                val editLabel = if (singleSelectedBlockKind == SelectedBlockKind.MATH) "編輯公式語法" else "編輯文字"
                ToolbarDivider()
                ToolbarHoverTooltip(
                    label = editLabel,
                    showAbove = true,
                ) {
                    IconButton(
                        onClick = onEditSingleBlock,
                        modifier = Modifier.size(38.dp),
                        colors = IconButtonDefaults.iconButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = editLabel,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            ToolbarDivider()

            ToolbarHoverTooltip(
                label = "刪除選取內容",
                showAbove = true,
            ) {
                IconButton(
                    onClick = {
                        if (isStylePopoverOpen) {
                            isStylePopoverOpen = false
                            onCommitStyleEdit()
                        }
                        onDelete()
                    },
                    enabled = !isBusy,
                    modifier = Modifier.size(38.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "刪除選取內容",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingPasteAnchorBar(
    onPasteHere: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ToolbarHoverTooltip(
                label = "貼上到此處",
                showAbove = true,
            ) {
                IconButton(
                    onClick = onPasteHere,
                    modifier = Modifier.size(38.dp),
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = "貼上到此處",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            ToolbarHoverTooltip(
                label = "取消",
                showAbove = true,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "取消",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

/**
 * Shows a Material 3 [PlainTooltip] adjacent to the control when the user hovers
 * with S Pen (`PointerType.Stylus` / `PointerType.Eraser`), mouse, or long-presses with a finger.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolbarHoverTooltip(
    label: String,
    enableUserInput: Boolean = true,
    hoverEnabled: Boolean = true,
    showAbove: Boolean = false,
    content: @Composable () -> Unit,
) {
    val tooltipState = rememberTooltipState(isPersistent = false)
    val scope = rememberCoroutineScope()

    LaunchedEffect(hoverEnabled) {
        if (!hoverEnabled) {
            tooltipState.dismiss()
        }
    }

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            positioning = if (showAbove) {
                TooltipAnchorPosition.Above
            } else {
                TooltipAnchorPosition.Below
            },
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
    ToolToggleButton(
        tooltipLabel = tooltipLabel,
        selected = selected,
        highlightAsTemp = highlightAsTemp,
        onClick = onClick,
    ) { contentColor ->
        Icon(
            imageVector = icon,
            contentDescription = tooltipLabel,
            tint = contentColor,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun ToolToggleButton(
    tooltipLabel: String,
    selected: Boolean,
    highlightAsTemp: Boolean = false,
    onClick: () -> Unit,
    iconContent: @Composable (tint: Color) -> Unit,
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
            iconContent(contentColor)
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

private fun copyTextToSystemClipboard(
    context: Context,
    label: String,
    text: String,
) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    // ClipboardManager.primaryClip is a read-only val in Kotlin because getPrimaryClip() is
    // @Nullable while setPrimaryClip() is @NonNull, so property assignment does not compile.
    @Suppress("UsePropertyAccessSyntax")
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}
