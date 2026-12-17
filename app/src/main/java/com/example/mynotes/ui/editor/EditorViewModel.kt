package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.EraserSettingsStore
import com.example.mynotes.data.local.HighlighterSettingsStore
import com.example.mynotes.data.local.InMemoryEraserSettingsStore
import com.example.mynotes.data.local.InMemoryHighlighterSettingsStore
import com.example.mynotes.data.local.InMemoryInkColorPaletteStore
import com.example.mynotes.data.local.InMemoryPenSettingsStore
import com.example.mynotes.data.local.InMemoryStrokeThicknessStore
import com.example.mynotes.data.local.InkColorPaletteStore
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookThumbnailManager
import com.example.mynotes.data.local.PenSettingsStore
import com.example.mynotes.data.local.StrokeThicknessStore
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSizePreset
import com.example.mynotes.engine.ink.HighlighterSettings
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkEraserEngine
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.PageStrokeClipper
import com.example.mynotes.engine.ink.PageThumbnailCache
import com.example.mynotes.engine.ink.PenSettings
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.StrokeClipboardStore
import com.example.mynotes.engine.ink.StrokePastePlacement
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import com.example.mynotes.engine.ink.UndoRedoManager
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import com.example.mynotes.engine.ocr.HandwrittenTextRecognizer
import com.example.mynotes.engine.ocr.OnnxMathRecognizer
import com.example.mynotes.engine.ocr.StrokeBitmapRenderer
import com.example.mynotes.engine.ocr.TextRecognitionLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Multi-page continuous-scroll Editor ViewModel managing:
 * - Vertically stacked A4 document viewport & fit-to-width layout
 * - Lazily loaded per-page strokes & MathBlocks with per-page Undo/Redo history
 * - Async LRU-cached page thumbnails for the collapsible 2-column sidebar
 * - Bookmarks, multi-page select mode (batch delete & reorder), and insert-after-current page
 * - Debounced (~500ms) and lifecycle-safe atomic auto-save
 * - Lasso selection & offline Pix2Text ONNX Math-to-LaTeX recognition
 */
class EditorViewModel(
    private val notebookId: String,
    private val initialPageIndex: Int,
    private val repository: NotebookRepository,
    private val mathRecognizer: OnnxMathRecognizer,
    private val persistenceScope: CoroutineScope,
    private val textRecognizer: HandwrittenTextRecognizer? = null,
    private val thumbnailManager: NotebookThumbnailManager? = null,
    private val thicknessStore: StrokeThicknessStore = InMemoryStrokeThicknessStore(),
    private val colorPaletteStore: InkColorPaletteStore = InMemoryInkColorPaletteStore(),
    private val eraserSettingsStore: EraserSettingsStore = InMemoryEraserSettingsStore(),
    private val highlighterSettingsStore: HighlighterSettingsStore = InMemoryHighlighterSettingsStore(),
    private val penSettingsStore: PenSettingsStore = InMemoryPenSettingsStore(),
) : ViewModel() {

    private val historiesByPageId = HashMap<String, UndoRedoManager<PageContentSnapshot>>()
    private val loadedPageIds = HashSet<String>()
    private val loadingPageIds = HashSet<String>()
    private val dirtyPageIds = LinkedHashSet<String>()
    private val thumbnailCache = PageThumbnailCache()

    private var preErasePageId: String? = null
    private var preEraseSnapshot: PageContentSnapshot? = null
    private var preStyleEditPageId: String? = null
    private var preStyleEditSnapshot: PageContentSnapshot? = null
    private var debouncedSaveJob: Job? = null

    private var viewportWidthPx: Float = 0f
    private var viewportHeightPx: Float = 0f
    private var topPaddingPx: Float = DocumentLayout.DEFAULT_TOP_PADDING_PX
    private var hasAppliedInitialViewport: Boolean = false
    private var pendingScrollToPageIndex: Int? = initialPageIndex

    private val initialThicknessPrefs = thicknessStore.load()
    private val initialColorPrefs = colorPaletteStore.load()
    private val initialEraserSettings = eraserSettingsStore.load()
    private val initialHighlighterSettings = highlighterSettingsStore.load()
    private val initialPenSettings = penSettingsStore.load()
    private val initialSyncedHighlighterSlots = initialThicknessPrefs.highlighterSlots.withSlot(
        initialThicknessPrefs.selectedHighlighterSlot,
        initialHighlighterSettings.widthWorld,
    )
    private val _uiState = MutableStateFlow(
        EditorUiState(
            penColors = initialColorPrefs.penColors,
            selectedPenColorIndex = initialColorPrefs.selectedPenColorIndex,
            highlighterColors = initialColorPrefs.highlighterColors,
            selectedHighlighterColorIndex = initialColorPrefs.selectedHighlighterColorIndex,
            penThicknessSlots = initialThicknessPrefs.penSlots,
            highlighterThicknessSlots = initialSyncedHighlighterSlots,
            selectedPenSlotIndex = initialThicknessPrefs.selectedPenSlot,
            selectedHighlighterSlotIndex = initialThicknessPrefs.selectedHighlighterSlot,
            penSettings = initialPenSettings,
            highlighterSettings = initialHighlighterSettings,
            eraserSettings = initialEraserSettings,
        ),
    )
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val notebook = repository.getNotebook(notebookId)
            if (notebook != null) {
                _uiState.update { it.copy(notebookTitle = notebook.title) }
            }
        }

        viewModelScope.launch {
            StrokeClipboardStore.payload.collect { payload ->
                val hasStrokes = payload?.strokes?.isNotEmpty() == true
                _uiState.update { state ->
                    if (state.hasClipboardStrokes == hasStrokes && (hasStrokes || !state.hasPasteAnchor)) {
                        state
                    } else {
                        state.copy(
                            hasClipboardStrokes = hasStrokes,
                            pasteAnchorPageId = if (hasStrokes) state.pasteAnchorPageId else null,
                            pasteAnchorLocal = if (hasStrokes) state.pasteAnchorLocal else null,
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            repository.observePages(notebookId).collect { latestPages ->
                if (latestPages.isEmpty()) return@collect

                val validPageIds = latestPages.map { it.id }.toSet()
                // Clean up stale caches for deleted pages
                val removedIds = loadedPageIds.filter { it !in validPageIds }
                removedIds.forEach { removedId ->
                    loadedPageIds.remove(removedId)
                    historiesByPageId.remove(removedId)
                    dirtyPageIds.remove(removedId)
                    thumbnailCache.invalidatePage(removedId)
                }

                val currentIdx = _uiState.value.currentPageIndex.coerceIn(0, latestPages.lastIndex)
                val activeId = latestPages[currentIdx].id
                val activeHistory = historiesByPageId[activeId]

                _uiState.update { state ->
                    state.copy(
                        pages = latestPages,
                        currentPageIndex = currentIdx,
                        selectedPageIds = state.selectedPageIds.intersect(validPageIds),
                        strokesByPageId = state.strokesByPageId.filterKeys { it in validPageIds },
                        mathBlocksByPageId = state.mathBlocksByPageId.filterKeys { it in validPageIds },
                        textBlocksByPageId = state.textBlocksByPageId.filterKeys { it in validPageIds },
                        isLoadingInitialPages = false,
                        canUndo = activeHistory?.canUndo ?: false,
                        canRedo = activeHistory?.canRedo ?: false,
                    )
                }

                applyInitialViewportIfReady(latestPages)
                ensureVisiblePagesLoaded()
            }
        }
    }

    // --- Viewport & Continuous Scroll ---

    fun onViewportSizeChanged(widthPx: Float, heightPx: Float, topPaddingPx: Float) {
        if (widthPx <= 0f || heightPx <= 0f) return
        val oldWidth = viewportWidthPx
        val changed = viewportWidthPx != widthPx || viewportHeightPx != heightPx
        viewportWidthPx = widthPx
        viewportHeightPx = heightPx
        this.topPaddingPx = topPaddingPx

        val newFitScale = DocumentLayout.fitWidthScale(widthPx)
        val pages = _uiState.value.pages

        if (!hasAppliedInitialViewport && pages.isNotEmpty()) {
            applyInitialViewportIfReady(pages)
        } else if (changed && pages.isNotEmpty()) {
            // Preserve the user's relative zoom percentage and smoothly re-center when the
            // left sidebar opens or closes (changing right-pane width).
            val state = _uiState.value
            val oldFitScale = if (oldWidth > 0f) DocumentLayout.fitWidthScale(oldWidth) else state.fitWidthScale
            val relativeZoom = (state.viewport.scale / oldFitScale).coerceIn(
                EditorUiState.MIN_ZOOM,
                EditorUiState.MAX_ZOOM,
            )
            val adjustedScale = newFitScale * relativeZoom
            val adjustedViewport = DocumentLayout.clampViewport(
                viewport = state.viewport.copy(scale = adjustedScale),
                viewportWidthPx = widthPx,
                viewportHeightPx = heightPx,
                pageCount = pages.size,
                topPaddingPx = topPaddingPx,
            )
            _uiState.update {
                it.copy(
                    fitWidthScale = newFitScale,
                    viewport = adjustedViewport,
                )
            }
            ensureVisiblePagesLoaded()
        } else {
            _uiState.update { it.copy(fitWidthScale = newFitScale) }
        }
    }

    private fun applyInitialViewportIfReady(pages: List<NotePage>) {
        if (hasAppliedInitialViewport || viewportWidthPx <= 0f || pages.isEmpty()) return
        hasAppliedInitialViewport = true
        val targetIdx = (pendingScrollToPageIndex ?: 0).coerceIn(0, pages.lastIndex)
        pendingScrollToPageIndex = null
        val fitScale = DocumentLayout.fitWidthScale(viewportWidthPx)
        val initialViewport = DocumentLayout.viewportForPage(
            pageIndex = targetIdx,
            viewportWidthPx = viewportWidthPx,
            scale = fitScale,
            topPaddingPx = topPaddingPx,
            viewportHeightPx = viewportHeightPx,
            pageCount = pages.size,
        )
        _uiState.update {
            it.copy(
                currentPageIndex = targetIdx,
                fitWidthScale = fitScale,
                viewport = initialViewport,
            )
        }
        ensureVisiblePagesLoaded()
    }

    fun onTransformGesture(centroid: Offset, pan: Offset, zoom: Float) {
        val pages = _uiState.value.pages
        if (pages.isEmpty()) return

        _uiState.update { state ->
            val fitScale = state.fitWidthScale.coerceAtLeast(0.25f)
            val raw = state.viewport.applyGesture(
                centroid = centroid,
                pan = pan,
                zoom = zoom,
                minScale = fitScale * EditorUiState.MIN_ZOOM,
                maxScale = fitScale * EditorUiState.MAX_ZOOM,
            )
            val clamped = DocumentLayout.clampViewport(
                viewport = raw,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                pageCount = pages.size,
                topPaddingPx = topPaddingPx,
            )
            val activeIdx = if (viewportHeightPx > 0f) {
                DocumentLayout.activePageIndexForViewport(clamped, viewportHeightPx, pages.size)
            } else {
                state.currentPageIndex
            }
            val activePageId = pages.getOrNull(activeIdx)?.id
            val activeHistory = activePageId?.let { historiesByPageId[it] }
            state.copy(
                viewport = clamped,
                currentPageIndex = activeIdx,
                canUndo = activeHistory?.canUndo ?: false,
                canRedo = activeHistory?.canRedo ?: false,
            )
        }
        ensureVisiblePagesLoaded()
    }

    fun resetZoom() {
        val state = _uiState.value
        if (state.pages.isEmpty()) return
        val fitScale = if (viewportWidthPx > 0f) {
            DocumentLayout.fitWidthScale(viewportWidthPx)
        } else {
            state.fitWidthScale
        }
        val resetViewport = DocumentLayout.viewportForPage(
            pageIndex = state.currentPageIndex,
            viewportWidthPx = viewportWidthPx,
            scale = fitScale,
            topPaddingPx = topPaddingPx,
            viewportHeightPx = viewportHeightPx,
            pageCount = state.pages.size,
        )
        _uiState.update {
            it.copy(
                fitWidthScale = fitScale,
                viewport = resetViewport,
            )
        }
        ensureVisiblePagesLoaded()
    }

    fun scrollToPage(pageIndex: Int) {
        val state = _uiState.value
        if (state.pages.isEmpty()) return
        val targetIndex = pageIndex.coerceIn(0, state.pages.lastIndex)
        val targetViewport = DocumentLayout.viewportForPage(
            pageIndex = targetIndex,
            viewportWidthPx = viewportWidthPx,
            scale = state.viewport.scale,
            topPaddingPx = topPaddingPx,
            viewportHeightPx = viewportHeightPx,
            pageCount = state.pages.size,
        )
        val targetPageId = state.pages[targetIndex].id
        val history = historiesByPageId[targetPageId]
        _uiState.update {
            it.copy(
                currentPageIndex = targetIndex,
                viewport = targetViewport,
                canUndo = history?.canUndo ?: false,
                canRedo = history?.canRedo ?: false,
            )
        }
        ensureVisiblePagesLoaded()
    }

    fun onActivePageTouched(pageIndex: Int) {
        val state = _uiState.value
        val clamped = pageIndex.coerceIn(0, (state.pages.size - 1).coerceAtLeast(0))
        val targetPage = state.pages.getOrNull(clamped) ?: return
        val history = historiesByPageId[targetPage.id]
        if (state.currentPageIndex != clamped) {
            _uiState.update {
                it.copy(
                    currentPageIndex = clamped,
                    canUndo = history?.canUndo ?: false,
                    canRedo = history?.canRedo ?: false,
                )
            }
        }
        ensurePageLoaded(targetPage)
    }

    // --- Sidebar & Page Management ---

    fun toggleSidebar() {
        _uiState.update { state ->
            val opening = !state.isSidebarOpen
            state.copy(
                isSidebarOpen = opening,
                isSelectMode = if (!opening) false else state.isSelectMode,
                selectedPageIds = if (!opening) emptySet() else state.selectedPageIds,
            )
        }
    }

    fun toggleSelectMode() {
        _uiState.update { state ->
            val next = !state.isSelectMode
            state.copy(
                isSelectMode = next,
                selectedPageIds = if (!next) emptySet() else state.selectedPageIds,
            )
        }
    }

    fun togglePageSelection(pageId: String) {
        _uiState.update { state ->
            val next = if (pageId in state.selectedPageIds) {
                state.selectedPageIds - pageId
            } else {
                state.selectedPageIds + pageId
            }
            state.copy(selectedPageIds = next)
        }
    }

    fun toggleBookmarkFilter() {
        _uiState.update { it.copy(isBookmarkFilterActive = !it.isBookmarkFilterActive) }
    }

    fun togglePageBookmark(pageId: String, currentlyBookmarked: Boolean) {
        viewModelScope.launch {
            repository.togglePageBookmark(pageId, !currentlyBookmarked)
        }
    }

    fun addPageAfterCurrent() {
        val state = _uiState.value
        val afterIndex = state.currentPageIndex
        val template = state.currentTemplate
        viewModelScope.launch {
            debouncedSaveJob?.cancel()
            persistDirtyPagesSuspend()
            val newPage = repository.insertPageAfter(
                notebookId = notebookId,
                afterPageIndex = afterIndex,
                template = template,
            )
            // Pre-populate empty snapshot so user can write immediately
            loadedPageIds.add(newPage.id)
            historiesByPageId[newPage.id] = UndoRedoManager(PageContentSnapshot())
            _uiState.update { s ->
                s.copy(
                    strokesByPageId = s.strokesByPageId + (newPage.id to emptyList()),
                    mathBlocksByPageId = s.mathBlocksByPageId + (newPage.id to emptyList()),
                    textBlocksByPageId = s.textBlocksByPageId + (newPage.id to emptyList()),
                )
            }
            scrollToPage(newPage.pageIndex)
        }
    }

    fun deleteSelectedPages() {
        val selected = _uiState.value.selectedPageIds
        if (selected.isEmpty()) return
        viewModelScope.launch {
            debouncedSaveJob?.cancel()
            persistDirtyPagesSuspend()
            repository.deletePages(notebookId, selected)
            thumbnailManager?.scheduleRefreshFromRepository(notebookId, repository)
            _uiState.update {
                it.copy(
                    isSelectMode = false,
                    selectedPageIds = emptySet(),
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            }
        }
    }

    fun moveSelectedPageUp() {
        moveSelectedPageBy(-1)
    }

    fun moveSelectedPageDown() {
        moveSelectedPageBy(+1)
    }

    private fun moveSelectedPageBy(delta: Int) {
        val state = _uiState.value
        val targetId = state.selectedPageIds.singleOrNull() ?: return
        val pages = state.pages
        val currentIdx = pages.indexOfFirst { it.id == targetId }
        val newIdx = currentIdx + delta
        if (currentIdx < 0 || newIdx !in pages.indices) return

        val mutableOrder = pages.map { it.id }.toMutableList()
        val moved = mutableOrder.removeAt(currentIdx)
        mutableOrder.add(newIdx, moved)

        viewModelScope.launch {
            repository.reorderPages(notebookId, mutableOrder)
            if (currentIdx == 0 || newIdx == 0) {
                thumbnailManager?.scheduleRefreshFromRepository(notebookId, repository)
            }
        }
    }

    fun updateCurrentPageTemplate(template: PageTemplate) {
        val page = _uiState.value.currentPage ?: return
        if (page.templateType == template) return
        thumbnailCache.invalidatePage(page.id)
        viewModelScope.launch {
            repository.updatePageTemplate(page.id, template)
            bumpThumbnailRevision(page.id)
            if (page.pageIndex == 0) {
                val updatedPage = page.copy(templateType = template)
                val strokes = if (page.id in loadedPageIds) {
                    _uiState.value.strokesByPageId[page.id].orEmpty()
                } else {
                    repository.loadPageStrokes(updatedPage)
                }
                val mathBlocks = if (page.id in loadedPageIds) {
                    _uiState.value.mathBlocksByPageId[page.id].orEmpty()
                } else {
                    repository.loadPageMathBlocks(updatedPage)
                }
                val textBlocks = if (page.id in loadedPageIds) {
                    _uiState.value.textBlocksByPageId[page.id].orEmpty()
                } else {
                    repository.loadPageTextBlocks(updatedPage)
                }
                thumbnailManager?.generateAndSave(
                    notebookId = notebookId,
                    firstPage = updatedPage,
                    strokes = strokes,
                    mathBlocks = mathBlocks,
                    textBlocks = textBlocks,
                )
            }
        }
    }

    /**
     * Loads or renders an async cached A4 thumbnail for [page] without blocking the main thread.
     */
    suspend fun loadThumbnail(page: NotePage): Bitmap? {
        val revision = _uiState.value.thumbnailRevisions[page.id] ?: 0L
        thumbnailCache.getCached(page, revision)?.let { return it }

        val strokes: List<Stroke>
        val mathBlocks: List<MathBlock>
        val textBlocks: List<TextBlock>
        if (page.id in loadedPageIds) {
            val state = _uiState.value
            strokes = state.strokesByPageId[page.id].orEmpty()
            mathBlocks = state.mathBlocksByPageId[page.id].orEmpty()
            textBlocks = state.textBlocksByPageId[page.id].orEmpty()
        } else {
            strokes = repository.loadPageStrokes(page)
            mathBlocks = repository.loadPageMathBlocks(page)
            textBlocks = repository.loadPageTextBlocks(page)
        }
        return thumbnailCache.getOrRender(
            page = page,
            strokes = strokes,
            mathBlocks = mathBlocks,
            textBlocks = textBlocks,
            revision = revision,
        )
    }

    // --- Tool Selection ---

    fun selectTool(tool: ToolType) {
        commitSelectionStyleEdit()
        _uiState.update { state ->
            val clearSel = tool != ToolType.LASSO
            state.copy(
                selectedTool = tool,
                selectionPageId = if (clearSel) null else state.selectionPageId,
                selectedStrokeIndices = if (clearSel) emptySet() else state.selectedStrokeIndices,
                selectionBoundsLocal = if (clearSel) null else state.selectionBoundsLocal,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
            )
        }
    }

    fun selectColorSlot(slotIndex: Int) {
        selectColorSlotForTool(_uiState.value.activePaletteTool, slotIndex)
    }

    fun selectColorSlotForTool(toolType: ToolType, slotIndex: Int) {
        val targetTool = if (toolType == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN
        _uiState.update { state ->
            val palette = if (targetTool == ToolType.HIGHLIGHTER) state.highlighterColors else state.penColors
            if (slotIndex !in palette.indices) return@update state
            colorPaletteStore.saveSelectedColorIndex(targetTool, slotIndex)
            val nextTool = when {
                targetTool == ToolType.HIGHLIGHTER -> ToolType.HIGHLIGHTER
                state.selectedTool == ToolType.ERASER || state.selectedTool == ToolType.LASSO -> ToolType.PEN
                else -> state.selectedTool
            }
            if (targetTool == ToolType.HIGHLIGHTER) {
                state.copy(
                    selectedHighlighterColorIndex = slotIndex,
                    selectedTool = nextTool,
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            } else {
                state.copy(
                    selectedPenColorIndex = slotIndex,
                    selectedTool = nextTool,
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            }
        }
    }

    fun updateColorSlot(slotIndex: Int, newColorArgb: Int) {
        updateColorSlotForTool(_uiState.value.activePaletteTool, slotIndex, newColorArgb)
    }

    fun updateColorSlotForTool(toolType: ToolType, slotIndex: Int, newColorArgb: Int) {
        val targetTool = if (toolType == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN
        val opaque = InkColorPalette.toOpaqueArgb(newColorArgb)
        _uiState.update { state ->
            val palette = if (targetTool == ToolType.HIGHLIGHTER) state.highlighterColors else state.penColors
            if (slotIndex !in palette.indices) return@update state
            val updatedPalette = palette.toMutableList().apply {
                this[slotIndex] = opaque
            }
            colorPaletteStore.savePalette(targetTool, updatedPalette)
            colorPaletteStore.saveSelectedColorIndex(targetTool, slotIndex)
            val nextTool = when {
                targetTool == ToolType.HIGHLIGHTER -> ToolType.HIGHLIGHTER
                state.selectedTool == ToolType.ERASER || state.selectedTool == ToolType.LASSO -> ToolType.PEN
                else -> state.selectedTool
            }
            if (targetTool == ToolType.HIGHLIGHTER) {
                state.copy(
                    highlighterColors = updatedPalette,
                    selectedHighlighterColorIndex = slotIndex,
                    selectedTool = nextTool,
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            } else {
                state.copy(
                    penColors = updatedPalette,
                    selectedPenColorIndex = slotIndex,
                    selectedTool = nextTool,
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            }
        }
    }

    fun resetDefaultColorSlot(slotIndex: Int) {
        val targetTool = _uiState.value.activePaletteTool
        val defaults = InkColorPalette.defaultColorsFor(targetTool)
        if (slotIndex !in defaults.indices) return
        updateColorSlotForTool(targetTool, slotIndex, defaults[slotIndex])
    }

    fun addCustomColor(colorArgb: Int) {
        addCustomColorForTool(_uiState.value.activePaletteTool, colorArgb)
    }

    fun addCustomColorForTool(toolType: ToolType, colorArgb: Int) {
        val targetTool = if (toolType == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN
        val opaque = InkColorPalette.toOpaqueArgb(colorArgb)
        _uiState.update { state ->
            val palette = if (targetTool == ToolType.HIGHLIGHTER) state.highlighterColors else state.penColors
            val existingIdx = palette.indexOf(opaque)
            val (updatedPalette, nextIndex) = if (existingIdx >= 0) {
                palette to existingIdx
            } else {
                val appended = palette + opaque
                colorPaletteStore.savePalette(targetTool, appended)
                appended to appended.lastIndex
            }
            colorPaletteStore.saveSelectedColorIndex(targetTool, nextIndex)
            val nextTool = when {
                targetTool == ToolType.HIGHLIGHTER -> ToolType.HIGHLIGHTER
                state.selectedTool == ToolType.ERASER || state.selectedTool == ToolType.LASSO -> ToolType.PEN
                else -> state.selectedTool
            }
            if (targetTool == ToolType.HIGHLIGHTER) {
                state.copy(
                    highlighterColors = updatedPalette,
                    selectedHighlighterColorIndex = nextIndex,
                    selectedTool = nextTool,
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            } else {
                state.copy(
                    penColors = updatedPalette,
                    selectedPenColorIndex = nextIndex,
                    selectedTool = nextTool,
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                )
            }
        }
    }

    fun removeCustomColorSlot(slotIndex: Int) {
        removeCustomColorSlotForTool(_uiState.value.activePaletteTool, slotIndex)
    }

    fun removeCustomColorSlotForTool(toolType: ToolType, slotIndex: Int) {
        val targetTool = if (toolType == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN
        val minCount = InkColorPalette.defaultColorCountFor(targetTool)
        _uiState.update { state ->
            val palette = if (targetTool == ToolType.HIGHLIGHTER) state.highlighterColors else state.penColors
            val currentSelected = if (targetTool == ToolType.HIGHLIGHTER) {
                state.selectedHighlighterColorIndex
            } else {
                state.selectedPenColorIndex
            }
            if (slotIndex < minCount || slotIndex !in palette.indices) {
                return@update state
            }
            val updatedPalette = palette.filterIndexed { i, _ -> i != slotIndex }
            colorPaletteStore.savePalette(targetTool, updatedPalette)

            val nextIndex = when {
                currentSelected == slotIndex -> (slotIndex - 1).coerceIn(0, updatedPalette.lastIndex)
                currentSelected > slotIndex -> (currentSelected - 1).coerceIn(0, updatedPalette.lastIndex)
                else -> currentSelected.coerceIn(0, updatedPalette.lastIndex)
            }
            colorPaletteStore.saveSelectedColorIndex(targetTool, nextIndex)
            if (targetTool == ToolType.HIGHLIGHTER) {
                state.copy(
                    highlighterColors = updatedPalette,
                    selectedHighlighterColorIndex = nextIndex,
                )
            } else {
                state.copy(
                    penColors = updatedPalette,
                    selectedPenColorIndex = nextIndex,
                )
            }
        }
    }

    fun selectThicknessSlot(slotIndex: Int) {
        val clampedSlot = slotIndex.coerceIn(0, StrokeThicknessSlots.SLOT_COUNT - 1)
        _uiState.update { state ->
            val targetTool = if (state.selectedTool == ToolType.HIGHLIGHTER) {
                ToolType.HIGHLIGHTER
            } else {
                ToolType.PEN
            }
            thicknessStore.saveSelectedSlot(targetTool, clampedSlot)
            val switchingFromNonDrawingTool =
                state.selectedTool == ToolType.ERASER || state.selectedTool == ToolType.LASSO
            val updatedHighlighterSettings = if (targetTool == ToolType.HIGHLIGHTER) {
                state.highlighterSettings.copy(
                    widthWorld = HighlighterSettings.clampWidth(state.highlighterThicknessSlots[clampedSlot]),
                ).also(highlighterSettingsStore::save)
            } else {
                state.highlighterSettings
            }
            val updatedPenSettings = if (targetTool == ToolType.PEN) {
                state.penSettings.withThicknessFor(
                    state.penSettings.activeStyle,
                    state.penThicknessSlots[clampedSlot],
                ).also(penSettingsStore::save)
            } else {
                state.penSettings
            }
            state.copy(
                selectedTool = if (switchingFromNonDrawingTool) ToolType.PEN else state.selectedTool,
                selectedPenSlotIndex = if (targetTool == ToolType.PEN) clampedSlot else state.selectedPenSlotIndex,
                selectedHighlighterSlotIndex = if (targetTool == ToolType.HIGHLIGHTER) {
                    clampedSlot
                } else {
                    state.selectedHighlighterSlotIndex
                },
                penSettings = updatedPenSettings,
                highlighterSettings = updatedHighlighterSettings,
                selectionPageId = if (switchingFromNonDrawingTool) null else state.selectionPageId,
                selectedStrokeIndices = if (switchingFromNonDrawingTool) emptySet() else state.selectedStrokeIndices,
                selectionBoundsLocal = if (switchingFromNonDrawingTool) null else state.selectionBoundsLocal,
            )
        }
    }

    fun updateThicknessSlot(slotIndex: Int, thickness: Float) {
        if (slotIndex !in 0 until StrokeThicknessSlots.SLOT_COUNT) return
        _uiState.update { state ->
            val targetTool = state.activeThicknessTool
            val clamped = StrokeThicknessSlots.clampThickness(targetTool, thickness)
            thicknessStore.saveSlotThickness(targetTool, slotIndex, clamped)
            if (targetTool == ToolType.HIGHLIGHTER) {
                val updatedSettings = if (slotIndex == state.selectedHighlighterSlotIndex) {
                    state.highlighterSettings.copy(widthWorld = clamped).also(highlighterSettingsStore::save)
                } else {
                    state.highlighterSettings
                }
                state.copy(
                    highlighterThicknessSlots = state.highlighterThicknessSlots.withSlot(slotIndex, clamped),
                    highlighterSettings = updatedSettings,
                )
            } else {
                val updatedPenSettings = if (slotIndex == state.selectedPenSlotIndex) {
                    state.penSettings.withThicknessFor(state.penSettings.activeStyle, clamped)
                        .also(penSettingsStore::save)
                } else {
                    state.penSettings
                }
                state.copy(
                    penThicknessSlots = state.penThicknessSlots.withSlot(slotIndex, clamped),
                    penSettings = updatedPenSettings,
                )
            }
        }
    }

    fun resetThicknessSlot(slotIndex: Int) {
        if (slotIndex !in 0 until StrokeThicknessSlots.SLOT_COUNT) return
        val targetTool = _uiState.value.activeThicknessTool
        val defaultThickness = StrokeThicknessSlots.defaultForSlot(targetTool, slotIndex)
        updateThicknessSlot(slotIndex, defaultThickness)
    }

    // --- Multi-Style Pen Settings ---

    fun selectPenStyle(style: PenStyle) {
        _uiState.update { state ->
            val styleThickness = state.penSettings.thicknessFor(style)
            val updatedPenSettings = state.penSettings.copy(activeStyle = style)
            penSettingsStore.save(updatedPenSettings)
            val activeSlot = state.selectedPenSlotIndex
            thicknessStore.saveSlotThickness(ToolType.PEN, activeSlot, styleThickness)
            state.copy(
                selectedTool = ToolType.PEN,
                penSettings = updatedPenSettings,
                penThicknessSlots = state.penThicknessSlots.withSlot(activeSlot, styleThickness),
                selectionPageId = null,
                selectedStrokeIndices = emptySet(),
                selectionBoundsLocal = null,
            )
        }
    }

    fun setPenThickness(thicknessWorld: Float) {
        val clamped = PenSettings.clampThickness(thicknessWorld)
        _uiState.update { state ->
            val updatedPenSettings = state.penSettings.withThicknessFor(state.penSettings.activeStyle, clamped)
            penSettingsStore.save(updatedPenSettings)
            val activeSlot = state.selectedPenSlotIndex
            thicknessStore.saveSlotThickness(ToolType.PEN, activeSlot, clamped)
            state.copy(
                penSettings = updatedPenSettings,
                penThicknessSlots = state.penThicknessSlots.withSlot(activeSlot, clamped),
            )
        }
    }

    fun setPenStraightLine(enabled: Boolean) {
        _uiState.update { state ->
            val updatedPenSettings = state.penSettings.copy(straightLine = enabled)
            penSettingsStore.save(updatedPenSettings)
            state.copy(penSettings = updatedPenSettings)
        }
    }

    // --- Independent Highlighter Settings ---

    fun setHighlighterWidth(widthWorld: Float) {
        val clamped = HighlighterSettings.clampWidth(widthWorld)
        _uiState.update { state ->
            val updatedSettings = state.highlighterSettings.copy(widthWorld = clamped)
            highlighterSettingsStore.save(updatedSettings)
            val activeSlot = state.selectedHighlighterSlotIndex
            thicknessStore.saveSlotThickness(ToolType.HIGHLIGHTER, activeSlot, clamped)
            state.copy(
                highlighterSettings = updatedSettings,
                highlighterThicknessSlots = state.highlighterThicknessSlots.withSlot(activeSlot, clamped),
            )
        }
    }

    fun setHighlighterOpacity(opacity: Float) {
        val clamped = HighlighterSettings.clampOpacity(opacity)
        _uiState.update { state ->
            val updatedSettings = state.highlighterSettings.copy(opacity = clamped)
            highlighterSettingsStore.save(updatedSettings)
            state.copy(highlighterSettings = updatedSettings)
        }
    }

    fun setHighlighterStraightLine(enabled: Boolean) {
        _uiState.update { state ->
            val updatedSettings = state.highlighterSettings.copy(straightLine = enabled)
            highlighterSettingsStore.save(updatedSettings)
            state.copy(highlighterSettings = updatedSettings)
        }
    }

    fun setEraserMode(mode: EraserMode) {
        _uiState.update { state ->
            val updated = state.eraserSettings.copy(mode = mode)
            eraserSettingsStore.save(updated)
            state.copy(eraserSettings = updated)
        }
    }

    fun setEraserSize(sizePreset: EraserSizePreset) {
        _uiState.update { state ->
            val updated = state.eraserSettings.copy(sizePreset = sizePreset)
            eraserSettingsStore.save(updated)
            state.copy(eraserSettings = updated)
        }
    }

    fun setEraseHighlighterOnly(enabled: Boolean) {
        _uiState.update { state ->
            val updated = state.eraserSettings.copy(eraseHighlighterOnly = enabled)
            eraserSettingsStore.save(updated)
            state.copy(eraserSettings = updated)
        }
    }

    fun onTempEraserChanged(active: Boolean) {
        _uiState.update { state ->
            if (state.isTempEraserActive == active) state else state.copy(isTempEraserActive = active)
        }
    }

    // --- Drawing & Erasing ---

    fun onStrokesFinished(pageId: String, newlyFinished: List<Stroke>) {
        if (newlyFinished.isEmpty() || pageId.isEmpty()) return
        val trimmed = newlyFinished.flatMap { PageStrokeClipper.trimStrokeToPage(it) }
        if (trimmed.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val updated = history.commit(
            history.currentState.copy(strokes = history.currentState.strokes + trimmed),
        )
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = true)
    }

    fun onEraseDragStarted(pageId: String) {
        if (pageId.isEmpty()) return
        preErasePageId = pageId
        preEraseSnapshot = getOrCreateHistory(pageId).currentState
    }

    fun onEraseSegment(
        pageId: String,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        radiusWorld: Float,
    ) {
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val remaining = InkEraserEngine.eraseSegment(
            strokes = current.strokes,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            settings = _uiState.value.eraserSettings,
            radiusOverrideWorld = radiusWorld,
        )
        if (remaining !== current.strokes) {
            val transient = current.copy(strokes = remaining)
            history.updateTransient(transient)
            _uiState.update { state ->
                state.copy(
                    strokesByPageId = state.strokesByPageId + (pageId to remaining),
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                    saveStatus = SaveStatus.UNSAVED,
                )
            }
        }
    }

    fun onEraseDragEnded(pageId: String) {
        val snapshot = preEraseSnapshot ?: return
        val targetPageId = preErasePageId ?: pageId
        preEraseSnapshot = null
        preErasePageId = null

        val history = getOrCreateHistory(targetPageId)
        val changed = snapshot != history.currentState
        val finalContent = history.commitFromSnapshot(snapshot, history.currentState)
        applyPageSnapshot(targetPageId, finalContent, markDirty = changed, clearSelection = true)
    }

    // --- Lasso Selection, Clipboard, Restyling & Math OCR ---

    fun onLassoCompleted(pageId: String, polygonLocal: List<WorldPoint>) {
        commitSelectionStyleEdit()
        val strokes = getOrCreateHistory(pageId).currentState.strokes
        val selected = LassoSelectionManager.findSelectedStrokeIndices(strokes, polygonLocal)
        val bounds = LassoSelectionManager.computeUnionBounds(strokes, selected)
        _uiState.update {
            it.copy(
                selectionPageId = if (selected.isNotEmpty() && bounds != null) pageId else null,
                selectedStrokeIndices = selected,
                selectionBoundsLocal = bounds,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
            )
        }
    }

    fun onLassoEmptyTap(pageId: String, tapLocal: WorldPoint) {
        commitSelectionStyleEdit()
        val state = _uiState.value
        when {
            state.hasSelection -> clearSelection()
            state.hasPasteAnchor -> dismissPasteAnchor()
            state.hasClipboardStrokes && pageId.isNotEmpty() -> {
                _uiState.update {
                    it.copy(
                        pasteAnchorPageId = pageId,
                        pasteAnchorLocal = tapLocal,
                    )
                }
            }
        }
    }

    fun dismissPasteAnchor() {
        _uiState.update { state ->
            if (state.pasteAnchorPageId == null && state.pasteAnchorLocal == null) {
                state
            } else {
                state.copy(pasteAnchorPageId = null, pasteAnchorLocal = null)
            }
        }
    }

    fun clearSelection() {
        commitSelectionStyleEdit()
        _uiState.update {
            if (
                it.selectionPageId == null &&
                it.selectedStrokeIndices.isEmpty() &&
                it.pasteAnchorPageId == null
            ) {
                it
            } else {
                it.copy(
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsLocal = null,
                    pasteAnchorPageId = null,
                    pasteAnchorLocal = null,
                )
            }
        }
    }

    fun moveSelectedStrokes(dxLocal: Float, dyLocal: Float) {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selected = state.selectedStrokeIndices
        if (selected.isEmpty()) return

        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val newStrokes = ArrayList<Stroke>(current.strokes.size)
        val newSelectedIndices = LinkedHashSet<Int>()

        current.strokes.forEachIndexed { idx, stroke ->
            if (idx in selected) {
                val moved = LassoSelectionManager.translateStroke(stroke, dxLocal, dyLocal)
                // Permanently cut/delete any portion moved outside the white page sheet
                val trimmedPieces = PageStrokeClipper.trimStrokeToPage(moved)
                for (piece in trimmedPieces) {
                    newSelectedIndices.add(newStrokes.size)
                    newStrokes.add(piece)
                }
            } else {
                newStrokes.add(stroke)
            }
        }

        val updatedBounds = LassoSelectionManager.computeUnionBounds(newStrokes, newSelectedIndices)
        val updated = history.commit(current.copy(strokes = newStrokes))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = newSelectedIndices.isEmpty())
        if (newSelectedIndices.isNotEmpty() && updatedBounds != null) {
            _uiState.update {
                it.copy(
                    selectionPageId = pageId,
                    selectedStrokeIndices = newSelectedIndices,
                    selectionBoundsLocal = updatedBounds,
                )
            }
        }
    }

    fun copySelectedStrokes() {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val bounds = state.selectionBoundsLocal ?: return
        val selectedStrokes = state.selectedStrokes
        if (selectedStrokes.isEmpty()) return

        StrokeClipboardStore.put(
            strokes = selectedStrokes,
            boundsLocal = bounds,
            sourcePageId = pageId,
            wasCut = false,
        )
        _uiState.update {
            it.copy(
                hasClipboardStrokes = true,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                statusMessage = "已複製選取筆畫",
            )
        }
    }

    fun cutSelectedStrokes() {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val bounds = state.selectionBoundsLocal ?: return
        val selected = state.selectedStrokeIndices
        val selectedStrokes = state.selectedStrokes
        if (selected.isEmpty() || selectedStrokes.isEmpty()) return

        StrokeClipboardStore.put(
            strokes = selectedStrokes,
            boundsLocal = bounds,
            sourcePageId = pageId,
            wasCut = true,
        )
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val remaining = current.strokes.filterIndexed { index, _ -> index !in selected }
        val updated = history.commit(current.copy(strokes = remaining))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                hasClipboardStrokes = true,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                statusMessage = "已剪下選取筆畫",
            )
        }
    }

    fun pasteClipboardStrokes(
        targetPageId: String? = null,
        targetCenterLocal: WorldPoint? = null,
    ) {
        commitSelectionStyleEdit()
        val payload = StrokeClipboardStore.current ?: return
        if (payload.strokes.isEmpty()) return

        val state = _uiState.value
        val resolvedPageId = when {
            !targetPageId.isNullOrEmpty() && state.pages.any { it.id == targetPageId } -> targetPageId
            !state.selectionPageId.isNullOrEmpty() && state.pages.any { it.id == state.selectionPageId } -> state.selectionPageId
            state.currentPageId.isNotEmpty() -> state.currentPageId
            else -> return
        }
        val targetPageIndex = state.pages.indexOfFirst { it.id == resolvedPageId }
        if (targetPageIndex < 0) return

        val translation = if (targetCenterLocal != null) {
            StrokePastePlacement.computeTranslationToCenter(
                sourceBounds = payload.boundsLocal,
                targetCenterLocal = targetCenterLocal,
            )
        } else {
            val samePage = resolvedPageId == payload.sourcePageId
            val samePageVisible = samePage && isLocalBoundsVisibleOnScreen(
                pageIndex = targetPageIndex,
                boundsLocal = payload.boundsLocal,
                viewport = state.viewport,
            )
            val fallbackCenterLocal = computeViewportCenterLocalForPage(
                pageIndex = targetPageIndex,
                viewport = state.viewport,
            )
            StrokePastePlacement.computeAutoPasteTranslation(
                sourceBounds = payload.boundsLocal,
                samePageVisible = samePageVisible,
                wasCut = payload.wasCut,
                pasteCount = payload.pasteCount,
                fallbackCenterLocal = fallbackCenterLocal,
            )
        }

        val history = getOrCreateHistory(resolvedPageId)
        val current = history.currentState
        val newStrokes = ArrayList<Stroke>(current.strokes.size + payload.strokes.size)
        newStrokes.addAll(current.strokes)

        val pastedIndices = LinkedHashSet<Int>()
        for (stroke in payload.strokes) {
            val moved = LassoSelectionManager.translateStroke(stroke, translation.x, translation.y)
            val trimmed = PageStrokeClipper.trimStrokeToPage(moved)
            for (piece in trimmed) {
                pastedIndices.add(newStrokes.size)
                newStrokes.add(piece)
            }
        }
        if (pastedIndices.isEmpty()) return

        StrokeClipboardStore.incrementPasteCount()
        val pastedBounds = LassoSelectionManager.computeUnionBounds(newStrokes, pastedIndices)
        val updated = history.commit(current.copy(strokes = newStrokes))
        applyPageSnapshot(resolvedPageId, updated, markDirty = true, clearSelection = false)

        _uiState.update {
            it.copy(
                selectedTool = ToolType.LASSO,
                selectionPageId = resolvedPageId,
                selectedStrokeIndices = pastedIndices,
                selectionBoundsLocal = pastedBounds,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
            )
        }
    }

    fun pasteAtAnchor() {
        val state = _uiState.value
        val pageId = state.pasteAnchorPageId ?: return
        val point = state.pasteAnchorLocal ?: return
        pasteClipboardStrokes(targetPageId = pageId, targetCenterLocal = point)
    }

    // --- Selected Stroke Style Editing (Color & Thickness) ---

    fun beginSelectionStyleEdit() {
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        if (state.selectedStrokeIndices.isEmpty()) return
        if (preStyleEditPageId == pageId && preStyleEditSnapshot != null) return
        preStyleEditPageId = pageId
        preStyleEditSnapshot = getOrCreateHistory(pageId).currentState
    }

    fun previewSelectionColor(colorArgb: Int) {
        previewSelectionStyle(colorArgb = colorArgb, thicknessWorld = null)
    }

    fun previewSelectionThickness(thicknessWorld: Float) {
        previewSelectionStyle(colorArgb = null, thicknessWorld = thicknessWorld)
    }

    private fun previewSelectionStyle(colorArgb: Int?, thicknessWorld: Float?) {
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selected = state.selectedStrokeIndices
        if (selected.isEmpty()) return

        beginSelectionStyleEdit()

        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val restyled = LassoSelectionManager.restyleSelectedStrokes(
            strokes = current.strokes,
            selectedIndices = selected,
            colorArgb = colorArgb,
            sizeWorld = thicknessWorld,
        )
        if (restyled === current.strokes) return

        val transient = current.copy(strokes = restyled)
        history.updateTransient(transient)
        val updatedBounds = LassoSelectionManager.computeUnionBounds(restyled, selected)
            ?: state.selectionBoundsLocal
        _uiState.update {
            it.copy(
                strokesByPageId = it.strokesByPageId + (pageId to restyled),
                selectionBoundsLocal = updatedBounds,
                saveStatus = SaveStatus.UNSAVED,
            )
        }
    }

    fun resetSelectionStylePreview() {
        val pageId = preStyleEditPageId ?: return
        val snapshot = preStyleEditSnapshot ?: return
        val history = getOrCreateHistory(pageId)
        history.updateTransient(snapshot)
        val selected = _uiState.value.selectedStrokeIndices
        val restoredBounds = LassoSelectionManager.computeUnionBounds(snapshot.strokes, selected)
            ?: _uiState.value.selectionBoundsLocal
        _uiState.update {
            it.copy(
                strokesByPageId = it.strokesByPageId + (pageId to snapshot.strokes),
                selectionBoundsLocal = restoredBounds,
            )
        }
    }

    fun commitSelectionStyleEdit() {
        val snapshot = preStyleEditSnapshot ?: return
        val targetPageId = preStyleEditPageId ?: return
        preStyleEditSnapshot = null
        preStyleEditPageId = null

        val history = getOrCreateHistory(targetPageId)
        val changed = snapshot != history.currentState
        val finalContent = history.commitFromSnapshot(snapshot, history.currentState)
        applyPageSnapshot(targetPageId, finalContent, markDirty = changed, clearSelection = false)
    }

    private fun isLocalBoundsVisibleOnScreen(
        pageIndex: Int,
        boundsLocal: WorldBounds,
        viewport: CanvasViewportTransform,
    ): Boolean {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return true
        val centerWorld = DocumentLayout.pageLocalToWorld(
            localX = (boundsLocal.left + boundsLocal.right) * 0.5f,
            localY = (boundsLocal.top + boundsLocal.bottom) * 0.5f,
            pageIndex = pageIndex,
        )
        val screen = viewport.worldToScreen(centerWorld.x, centerWorld.y)
        return screen.x in 0f..viewportWidthPx && screen.y in 0f..viewportHeightPx
    }

    private fun computeViewportCenterLocalForPage(
        pageIndex: Int,
        viewport: CanvasViewportTransform,
    ): WorldPoint {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
            return WorldPoint(
                x = DocumentLayout.PAGE_WIDTH_WORLD * 0.5f,
                y = DocumentLayout.PAGE_HEIGHT_WORLD * 0.35f,
            )
        }
        val worldCenter = viewport.screenToWorld(viewportWidthPx * 0.5f, viewportHeightPx * 0.5f)
        val local = DocumentLayout.worldToPageLocal(worldCenter.x, worldCenter.y, pageIndex)
        return WorldPoint(
            x = local.x.coerceIn(
                StrokePastePlacement.PAGE_MARGIN_WORLD,
                DocumentLayout.PAGE_WIDTH_WORLD - StrokePastePlacement.PAGE_MARGIN_WORLD,
            ),
            y = local.y.coerceIn(
                StrokePastePlacement.PAGE_MARGIN_WORLD,
                DocumentLayout.PAGE_HEIGHT_WORLD - StrokePastePlacement.PAGE_MARGIN_WORLD,
            ),
        )
    }

    fun deleteSelectedStrokes() {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selected = state.selectedStrokeIndices
        if (selected.isEmpty()) return

        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val remaining = current.strokes.filterIndexed { index, _ -> index !in selected }
        val updated = history.commit(current.copy(strokes = remaining))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = true)
    }

    fun convertSelectedStrokesToMath() {
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selectedIndices = state.selectedStrokeIndices
        val bounds = state.selectionBoundsLocal ?: return
        if (selectedIndices.isEmpty() || state.isRecognizingAny) return

        val history = getOrCreateHistory(pageId)
        val currentSnapshot = history.currentState
        val selectedStrokes = selectedIndices.sorted().mapNotNull { currentSnapshot.strokes.getOrNull(it) }
        if (selectedStrokes.isEmpty()) return

        _uiState.update { it.copy(isRecognizingMath = true) }

        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    val bitmap = StrokeBitmapRenderer.renderToOcrBitmap(selectedStrokes)
                        ?: return@withContext null
                    try {
                        mathRecognizer.recognize(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                }

                if (result == null || result.latex.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isRecognizingMath = false,
                            statusMessage = "Could not recognize math formula. Try circling the expression more clearly.",
                        )
                    }
                    return@launch
                }

                val remainingStrokes = currentSnapshot.strokes.filterIndexed { index, _ ->
                    index !in selectedIndices
                }
                val blockWidth = bounds.width.coerceAtLeast(120f)
                val blockHeight = bounds.height.coerceAtLeast(64f)
                val newMathBlock = MathBlock(
                    id = UUID.randomUUID().toString(),
                    pageId = pageId,
                    latex = result.latex,
                    x = bounds.left,
                    y = bounds.top,
                    width = blockWidth,
                    height = blockHeight,
                    fontSize = (blockHeight * 0.72f).coerceIn(48f, 96f),
                )

                val updatedSnapshot = history.commit(
                    currentSnapshot.copy(
                        strokes = remainingStrokes,
                        mathBlocks = currentSnapshot.mathBlocks + newMathBlock,
                    ),
                )
                applyPageSnapshot(pageId, updatedSnapshot, markDirty = true, clearSelection = true)

                val infoMsg = if (result.usedMockFallback) {
                    "Converted using offline mock fallback (ONNX model unavailable)."
                } else {
                    "Converted to LaTeX (${(result.confidence * 100).toInt()}% confidence). Tap formula to edit."
                }
                _uiState.update {
                    it.copy(
                        isRecognizingMath = false,
                        statusMessage = infoMsg,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRecognizingMath = false,
                        statusMessage = "Math OCR failed: ${t.message ?: "unexpected error"}",
                    )
                }
            }
        }
    }

    fun convertSelectedStrokesToText() {
        val recognizer = textRecognizer ?: return
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selectedIndices = state.selectedStrokeIndices
        val bounds = state.selectionBoundsLocal ?: return
        if (selectedIndices.isEmpty() || state.isRecognizingAny) return

        val history = getOrCreateHistory(pageId)
        val currentSnapshot = history.currentState
        val selectedStrokes = selectedIndices.sorted().mapNotNull { currentSnapshot.strokes.getOrNull(it) }
        if (selectedStrokes.isEmpty()) return

        _uiState.update { it.copy(isRecognizingText = true) }

        viewModelScope.launch {
            try {
                val result = recognizer.recognize(
                    strokes = selectedStrokes,
                    language = state.textRecognitionLanguage,
                )

                if (result.text.isBlank()) {
                    _uiState.update {
                        it.copy(
                            isRecognizingText = false,
                            statusMessage = "無法辨識選取的文字，請重新圈選清晰筆跡。",
                        )
                    }
                    return@launch
                }

                val remainingStrokes = currentSnapshot.strokes.filterIndexed { index, _ ->
                    index !in selectedIndices
                }
                val blockWidth = bounds.width.coerceAtLeast(100f)
                val blockHeight = bounds.height.coerceAtLeast(44f)
                val lineCount = result.text.lines().count { it.isNotBlank() }.coerceAtLeast(1)
                val strokeHeights = selectedStrokes
                    .filterNot { InkEraserEngine.isHighlighterStroke(it) }
                    .ifEmpty { selectedStrokes }
                    .mapNotNull { stroke ->
                        stroke.shape.computeBoundingBox()?.let { (it.yMax - it.yMin).coerceAtLeast(1f) }
                    }
                    .sorted()
                val medianStrokeHeight = if (strokeHeights.isNotEmpty()) {
                    strokeHeights[strokeHeights.size / 2]
                } else {
                    blockHeight / lineCount
                }
                val estimatedLineHeight = kotlin.math.min(
                    blockHeight / lineCount,
                    medianStrokeHeight * 1.45f,
                )
                val resolvedColor = resolvePrintableInkColor(selectedStrokes.first().brush.colorIntArgb)
                val newTextBlock = TextBlock(
                    id = UUID.randomUUID().toString(),
                    pageId = pageId,
                    text = result.text,
                    x = bounds.left,
                    y = bounds.top,
                    width = blockWidth,
                    height = blockHeight,
                    fontSize = (estimatedLineHeight * 0.72f).coerceIn(26f, 72f),
                    color = resolvedColor,
                )

                val updatedSnapshot = history.commit(
                    currentSnapshot.copy(
                        strokes = remainingStrokes,
                        textBlocks = currentSnapshot.textBlocks + newTextBlock,
                    ),
                )
                applyPageSnapshot(pageId, updatedSnapshot, markDirty = true, clearSelection = true)

                val infoMsg = if (result.downloadedModelNow) {
                    "已下載離線語系模型並轉換為文字，點擊文字可編輯或切換候選詞。"
                } else {
                    "已轉換為文字，點擊文字區塊可編輯、切換候選詞或調整字體。"
                }
                _uiState.update {
                    it.copy(
                        isRecognizingText = false,
                        textCandidatesByBlockId = if (result.candidates.size > 1) {
                            it.textCandidatesByBlockId + (newTextBlock.id to result.candidates)
                        } else {
                            it.textCandidatesByBlockId
                        },
                        statusMessage = infoMsg,
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isRecognizingText = false,
                        statusMessage = t.message ?: "文字辨識失敗，請稍後再試。",
                    )
                }
            }
        }
    }

    // --- TextBlock Interactions ---

    fun setTextRecognitionLanguage(language: TextRecognitionLanguage) {
        _uiState.update { it.copy(textRecognitionLanguage = language) }
    }

    fun openTextBlockEditor(block: TextBlock) {
        _uiState.update { it.copy(editingTextBlock = block) }
    }

    fun dismissTextBlockEditor() {
        _uiState.update { it.copy(editingTextBlock = null) }
    }

    fun updateTextBlock(blockId: String, updatedText: String, updatedFontSize: Float) {
        val block = _uiState.value.editingTextBlock ?: return
        val clean = updatedText.trim()
        if (clean.isEmpty()) return

        val history = getOrCreateHistory(block.pageId)
        val current = history.currentState
        val updatedBlocks = current.textBlocks.map {
            if (it.id == blockId) {
                it.copy(
                    text = clean,
                    fontSize = updatedFontSize.coerceIn(20f, 96f),
                )
            } else {
                it
            }
        }
        val updated = history.commit(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(block.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(editingTextBlock = null) }
    }

    fun moveTextBlock(pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) {
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val updatedBlocks = current.textBlocks.map {
            if (it.id == blockId) it.copy(x = newLocalX, y = newLocalY) else it
        }
        val updated = history.commit(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)
    }

    fun deleteTextBlock(blockId: String) {
        val block = _uiState.value.editingTextBlock ?: return
        val history = getOrCreateHistory(block.pageId)
        val current = history.currentState
        val updatedBlocks = current.textBlocks.filterNot { it.id == blockId }
        val updated = history.commit(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(block.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(editingTextBlock = null) }
    }

    // --- MathBlock Interactions ---

    fun openMathBlockEditor(block: MathBlock) {
        _uiState.update { it.copy(editingMathBlock = block) }
    }

    fun dismissMathBlockEditor() {
        _uiState.update { it.copy(editingMathBlock = null) }
    }

    fun updateMathBlockLatex(blockId: String, updatedLatex: String) {
        val block = _uiState.value.editingMathBlock ?: return
        val clean = updatedLatex.trim()
        if (clean.isEmpty()) return

        val history = getOrCreateHistory(block.pageId)
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.map {
            if (it.id == blockId) it.copy(latex = clean) else it
        }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        applyPageSnapshot(block.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(editingMathBlock = null) }
    }

    fun moveMathBlock(pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) {
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.map {
            if (it.id == blockId) it.copy(x = newLocalX, y = newLocalY) else it
        }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)
    }

    fun deleteMathBlock(blockId: String) {
        val block = _uiState.value.editingMathBlock ?: return
        val history = getOrCreateHistory(block.pageId)
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.filterNot { it.id == blockId }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        applyPageSnapshot(block.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(editingMathBlock = null) }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // --- Undo / Redo / Clear Current Page ---

    fun undo() {
        commitSelectionStyleEdit()
        val pageId = _uiState.value.currentPageId
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val previous = history.undo() ?: return
        applyPageSnapshot(pageId, previous, markDirty = true, clearSelection = true)
    }

    fun redo() {
        commitSelectionStyleEdit()
        val pageId = _uiState.value.currentPageId
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val next = history.redo() ?: return
        applyPageSnapshot(pageId, next, markDirty = true, clearSelection = true)
    }

    fun clearCurrentPage() {
        commitSelectionStyleEdit()
        val pageId = _uiState.value.currentPageId
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        if (current.strokes.isEmpty() && current.mathBlocks.isEmpty() && current.textBlocks.isEmpty()) return
        val cleared = history.commit(PageContentSnapshot())
        applyPageSnapshot(pageId, cleared, markDirty = true, clearSelection = true)
    }

    // --- Lazy Page Loading & Auto-Save ---

    private fun ensureVisiblePagesLoaded() {
        val state = _uiState.value
        val pages = state.pages
        if (pages.isEmpty()) return
        val range = if (viewportHeightPx > 0f) {
            DocumentLayout.visiblePageRange(
                viewport = state.viewport,
                viewportHeightPx = viewportHeightPx,
                pageCount = pages.size,
                prefetchMarginPages = 1,
            )
        } else {
            val idx = state.currentPageIndex.coerceIn(0, pages.lastIndex)
            idx..idx
        }
        for (idx in range) {
            pages.getOrNull(idx)?.let(::ensurePageLoaded)
        }
    }

    private fun ensurePageLoaded(page: NotePage) {
        if (page.id in loadedPageIds || page.id in loadingPageIds) return
        loadingPageIds.add(page.id)
        viewModelScope.launch {
            try {
                val strokes = repository.loadPageStrokes(page)
                val mathBlocks = repository.loadPageMathBlocks(page)
                val textBlocks = repository.loadPageTextBlocks(page)
                loadedPageIds.add(page.id)
                val snapshot = PageContentSnapshot(
                    strokes = strokes,
                    mathBlocks = mathBlocks,
                    textBlocks = textBlocks,
                )
                if (page.id !in historiesByPageId) {
                    historiesByPageId[page.id] = UndoRedoManager(snapshot)
                }
                _uiState.update { state ->
                    val activeHistory = historiesByPageId[state.currentPageId]
                    state.copy(
                        strokesByPageId = state.strokesByPageId + (page.id to strokes),
                        mathBlocksByPageId = state.mathBlocksByPageId + (page.id to mathBlocks),
                        textBlocksByPageId = state.textBlocksByPageId + (page.id to textBlocks),
                        canUndo = activeHistory?.canUndo ?: state.canUndo,
                        canRedo = activeHistory?.canRedo ?: state.canRedo,
                    )
                }
            } finally {
                loadingPageIds.remove(page.id)
            }
        }
    }

    private fun getOrCreateHistory(pageId: String): UndoRedoManager<PageContentSnapshot> =
        historiesByPageId.getOrPut(pageId) {
            val state = _uiState.value
            UndoRedoManager(
                PageContentSnapshot(
                    strokes = state.strokesByPageId[pageId].orEmpty(),
                    mathBlocks = state.mathBlocksByPageId[pageId].orEmpty(),
                    textBlocks = state.textBlocksByPageId[pageId].orEmpty(),
                ),
            )
        }

    private fun applyPageSnapshot(
        pageId: String,
        snapshot: PageContentSnapshot,
        markDirty: Boolean,
        clearSelection: Boolean,
    ) {
        if (markDirty) {
            dirtyPageIds.add(pageId)
            thumbnailCache.invalidatePage(pageId)
        }
        val activePageId = _uiState.value.currentPageId
        val activeHistory = historiesByPageId[activePageId]

        _uiState.update { state ->
            val nextRev = (state.thumbnailRevisions[pageId] ?: 0L) + if (markDirty) 1L else 0L
            state.copy(
                strokesByPageId = state.strokesByPageId + (pageId to snapshot.strokes),
                mathBlocksByPageId = state.mathBlocksByPageId + (pageId to snapshot.mathBlocks),
                textBlocksByPageId = state.textBlocksByPageId + (pageId to snapshot.textBlocks),
                thumbnailRevisions = if (markDirty) {
                    state.thumbnailRevisions + (pageId to nextRev)
                } else {
                    state.thumbnailRevisions
                },
                selectionPageId = if (clearSelection) null else state.selectionPageId,
                selectedStrokeIndices = if (clearSelection) emptySet() else state.selectedStrokeIndices,
                selectionBoundsLocal = if (clearSelection) null else state.selectionBoundsLocal,
                pasteAnchorPageId = if (clearSelection) null else state.pasteAnchorPageId,
                pasteAnchorLocal = if (clearSelection) null else state.pasteAnchorLocal,
                canUndo = activeHistory?.canUndo ?: false,
                canRedo = activeHistory?.canRedo ?: false,
                saveStatus = if (markDirty) SaveStatus.UNSAVED else state.saveStatus,
            )
        }

        if (markDirty) {
            scheduleDebouncedAutoSave()
        }
    }

    private fun bumpThumbnailRevision(pageId: String) {
        _uiState.update { state ->
            val nextRev = (state.thumbnailRevisions[pageId] ?: 0L) + 1L
            state.copy(thumbnailRevisions = state.thumbnailRevisions + (pageId to nextRev))
        }
    }

    private data class PendingPageSave(
        val page: NotePage,
        val strokes: List<Stroke>,
        val mathBlocks: List<MathBlock>,
        val textBlocks: List<TextBlock>,
    )

    fun flushSaveImmediate() {
        commitSelectionStyleEdit()
        debouncedSaveJob?.cancel()
        if (dirtyPageIds.isEmpty()) return

        val pagesById = _uiState.value.pages.associateBy { it.id }
        val toSave = dirtyPageIds.mapNotNull { id ->
            val page = pagesById[id] ?: return@mapNotNull null
            val snap = historiesByPageId[id]?.currentState ?: return@mapNotNull null
            PendingPageSave(
                page = page,
                strokes = snap.strokes.toList(),
                mathBlocks = snap.mathBlocks.toList(),
                textBlocks = snap.textBlocks.toList(),
            )
        }
        dirtyPageIds.clear()
        if (toSave.isEmpty()) return

        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }

        persistenceScope.launch {
            try {
                for (item in toSave) {
                    repository.savePageContent(item.page, item.strokes, item.mathBlocks, item.textBlocks)
                    if (item.page.pageIndex == 0) {
                        thumbnailManager?.generateAndSave(
                            notebookId = notebookId,
                            firstPage = item.page,
                            strokes = item.strokes,
                            mathBlocks = item.mathBlocks,
                            textBlocks = item.textBlocks,
                        )
                    }
                }
                if (dirtyPageIds.isEmpty()) {
                    _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
                }
            } catch (t: Throwable) {
                toSave.forEach { dirtyPageIds.add(it.page.id) }
                _uiState.update {
                    it.copy(
                        saveStatus = SaveStatus.UNSAVED,
                        statusMessage = "Auto-save failed: ${t.message ?: "I/O error"}",
                    )
                }
            }
        }
    }

    private suspend fun persistDirtyPagesSuspend() {
        if (dirtyPageIds.isEmpty()) return
        val pagesById = _uiState.value.pages.associateBy { it.id }
        val toSave = dirtyPageIds.mapNotNull { id ->
            val page = pagesById[id] ?: return@mapNotNull null
            val snap = historiesByPageId[id]?.currentState ?: return@mapNotNull null
            PendingPageSave(
                page = page,
                strokes = snap.strokes.toList(),
                mathBlocks = snap.mathBlocks.toList(),
                textBlocks = snap.textBlocks.toList(),
            )
        }
        dirtyPageIds.clear()
        if (toSave.isEmpty()) return

        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        try {
            withContext(NonCancellable) {
                for (item in toSave) {
                    repository.savePageContent(item.page, item.strokes, item.mathBlocks, item.textBlocks)
                    if (item.page.pageIndex == 0) {
                        thumbnailManager?.generateAndSave(
                            notebookId = notebookId,
                            firstPage = item.page,
                            strokes = item.strokes,
                            mathBlocks = item.mathBlocks,
                            textBlocks = item.textBlocks,
                        )
                    }
                }
            }
            if (dirtyPageIds.isEmpty()) {
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            }
        } catch (t: Throwable) {
            toSave.forEach { dirtyPageIds.add(it.page.id) }
            _uiState.update {
                it.copy(
                    saveStatus = SaveStatus.UNSAVED,
                    statusMessage = "Auto-save failed: ${t.message ?: "I/O error"}",
                )
            }
        }
    }

    private fun resolvePrintableInkColor(colorArgb: Int): Int {
        val opaque = colorArgb or (0xFF shl 24)
        val r = (opaque shr 16) and 0xFF
        val g = (opaque shr 8) and 0xFF
        val b = opaque and 0xFF
        val luma = (0.299f * r + 0.587f * g + 0.114f * b)
        // Avoid near-invisible light yellow highlighter ink for printed text blocks
        return if (luma > 185f) 0xFF1C1F26.toInt() else opaque
    }

    private fun scheduleDebouncedAutoSave() {
        debouncedSaveJob?.cancel()
        debouncedSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            persistDirtyPagesSuspend()
        }
    }

    override fun onCleared() {
        flushSaveImmediate()
        thumbnailCache.clear()
        super.onCleared()
    }

    companion object {
        const val AUTO_SAVE_DEBOUNCE_MS = 500L

        fun provideFactory(
            notebookId: String,
            initialPageIndex: Int,
            repository: NotebookRepository,
            mathRecognizer: OnnxMathRecognizer,
            persistenceScope: CoroutineScope,
            textRecognizer: HandwrittenTextRecognizer? = null,
            thumbnailManager: NotebookThumbnailManager? = null,
            thicknessStore: StrokeThicknessStore = InMemoryStrokeThicknessStore(),
            colorPaletteStore: InkColorPaletteStore = InMemoryInkColorPaletteStore(),
            eraserSettingsStore: EraserSettingsStore = InMemoryEraserSettingsStore(),
            highlighterSettingsStore: HighlighterSettingsStore = InMemoryHighlighterSettingsStore(),
            penSettingsStore: PenSettingsStore = InMemoryPenSettingsStore(),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                EditorViewModel(
                    notebookId = notebookId,
                    initialPageIndex = initialPageIndex,
                    repository = repository,
                    mathRecognizer = mathRecognizer,
                    persistenceScope = persistenceScope,
                    textRecognizer = textRecognizer,
                    thumbnailManager = thumbnailManager,
                    thicknessStore = thicknessStore,
                    colorPaletteStore = colorPaletteStore,
                    eraserSettingsStore = eraserSettingsStore,
                    highlighterSettingsStore = highlighterSettingsStore,
                    penSettingsStore = penSettingsStore,
                ) as T
        }
    }
}
