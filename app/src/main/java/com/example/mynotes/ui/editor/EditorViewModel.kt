package com.example.mynotes.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.geometry.Offset
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.AiTutorSettingsStore
import com.example.mynotes.data.local.ElementLibraryStorage
import com.example.mynotes.data.local.EraserSettingsStore
import com.example.mynotes.data.local.HighlighterSettingsStore
import com.example.mynotes.data.local.InMemoryAiTutorSettingsStore
import com.example.mynotes.data.local.InMemoryEraserSettingsStore
import com.example.mynotes.data.local.InMemoryHighlighterSettingsStore
import com.example.mynotes.data.local.InMemoryInkColorPaletteStore
import com.example.mynotes.data.local.InMemoryLaserPointerSettingsStore
import com.example.mynotes.data.local.InMemoryPenSettingsStore
import com.example.mynotes.data.local.InMemoryStrokeThicknessStore
import com.example.mynotes.data.local.InkColorPaletteStore
import com.example.mynotes.data.local.LaserPointerSettingsStore
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookThumbnailManager
import com.example.mynotes.data.local.PenSettingsStore
import com.example.mynotes.data.local.StrokeThicknessStore
import com.example.mynotes.domain.model.ElementAsset
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.engine.ai.AiTutorClient
import com.example.mynotes.engine.ai.AiTutorHealthResult
import com.example.mynotes.engine.ai.AiTutorLineGrouper
import com.example.mynotes.engine.ai.HttpAiTutorClient
import com.example.mynotes.engine.ai.OfflineMockAiTutorClient
import com.example.mynotes.engine.ai.TutorInkLine
import com.example.mynotes.engine.ai.TutorLinePayload
import com.example.mynotes.engine.ai.TutorMode
import com.example.mynotes.engine.ai.TutorRequest
import com.example.mynotes.engine.elements.ElementStrokeBinder
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.RichTextMathBlock
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.BlockClipboardStore
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.ClipboardContentKind
import com.example.mynotes.engine.ink.CopiedBlockPayload
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSizePreset
import com.example.mynotes.engine.ink.HighlighterSettings
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkEraserEngine
import com.example.mynotes.engine.ink.LaserPointerColorMode
import com.example.mynotes.engine.ink.LaserPointerStyle
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.PageStrokeClipper
import com.example.mynotes.engine.ink.PageThumbnailCache
import com.example.mynotes.engine.ink.PenSettings
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.StrokeClipboardStore
import com.example.mynotes.engine.ink.StrokeColorAnalyzer
import com.example.mynotes.engine.ink.StrokePastePlacement
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import com.example.mynotes.engine.ink.UndoRedoManager
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import com.example.mynotes.engine.ocr.HandwrittenTextRecognizer
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import com.example.mynotes.engine.ocr.MathRecognitionCandidate
import com.example.mynotes.engine.ocr.MixedContentSegmenter
import com.example.mynotes.engine.ocr.MixedRecognizedPiece
import com.example.mynotes.engine.ocr.MixedSegmentKind
import com.example.mynotes.engine.ocr.OnnxMathRecognizer
import com.example.mynotes.engine.ocr.StrokeBitmapRenderer
import com.example.mynotes.engine.ocr.TextRecognitionLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/**
 * Multipage continuous-scroll Editor ViewModel managing:
 * - Vertically stacked A4 document viewport & fit-to-width layout
 * - Lazily loaded per-page strokes & MathBlocks with per-page Undo/Redo history
 * - Async LRU-cached page thumbnails for the collapsible 2-column sidebar
 * - Bookmarks, multipage select mode (batch delete & reorder), and insert-after-current page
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
    private val elementLibraryStorage: ElementLibraryStorage? = null,
    private val thicknessStore: StrokeThicknessStore = InMemoryStrokeThicknessStore(),
    private val colorPaletteStore: InkColorPaletteStore = InMemoryInkColorPaletteStore(),
    private val eraserSettingsStore: EraserSettingsStore = InMemoryEraserSettingsStore(),
    private val highlighterSettingsStore: HighlighterSettingsStore = InMemoryHighlighterSettingsStore(),
    private val penSettingsStore: PenSettingsStore = InMemoryPenSettingsStore(),
    private val laserPointerSettingsStore: LaserPointerSettingsStore = InMemoryLaserPointerSettingsStore(),
    private val aiTutorClient: AiTutorClient = OfflineMockAiTutorClient(),
    private val aiTutorSettingsStore: AiTutorSettingsStore = InMemoryAiTutorSettingsStore(),
    private val onSaveAiTutorBackendUrl: ((String) -> AiTutorClient)? = null,
    private val tutorLineGrouper: (List<Stroke>, Set<Int>) -> List<TutorInkLine> = AiTutorLineGrouper::groupLines,
    private val tutorComputeDispatcher: CoroutineDispatcher = Dispatchers.Default,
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
    private var mathPreviewJob: Job? = null
    private var textPreviewJob: Job? = null
    private var mixedPreviewJob: Job? = null
    private var tutorJob: Job? = null
    private var highlightClearJob: Job? = null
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
    private val initialLaserPointerSettings = laserPointerSettingsStore.load()
    private val initialAiTutorSettings = aiTutorSettingsStore.load()
    private var activeAiTutorClient: AiTutorClient = aiTutorClient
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
            laserPointerSettings = initialLaserPointerSettings,
            hasAcceptedAiPrivacyNotice = initialAiTutorSettings.hasAcceptedPrivacyNotice,
            isAiDemoMode = aiTutorClient.isOfflineDemo,
            aiBackendBaseUrl = initialAiTutorSettings.backendBaseUrl,
        ),
    )
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    init {
        if (elementLibraryStorage != null) {
            viewModelScope.launch {
                elementLibraryStorage.ensureLoaded()
                combine(
                    elementLibraryStorage.customAssets,
                    elementLibraryStorage.recentAssetIds,
                    elementLibraryStorage.customCollections,
                ) { custom, recentIds, collections ->
                    Triple(
                        custom,
                        elementLibraryStorage.resolveRecentAssets(custom, recentIds),
                        collections,
                    )
                }.collect { [custom, recents, collections] ->
                    _uiState.update { state ->
                        state.copy(
                            customElementAssets = custom,
                            recentElementAssets = recents,
                            elementCollections = collections,
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            val notebook = repository.getNotebook(notebookId)
            if (notebook != null) {
                _uiState.update { it.copy(notebookTitle = notebook.title) }
            }
        }

        viewModelScope.launch {
            combine(
                StrokeClipboardStore.payload,
                BlockClipboardStore.payload,
            ) { strokesPayload, blockPayload ->
                (strokesPayload?.isNotEmpty == true) || (blockPayload != null)
            }.collect { hasAnyClipboard ->
                _uiState.update { state ->
                    if (state.hasClipboardStrokes == hasAnyClipboard && (hasAnyClipboard || !state.hasPasteAnchor)) {
                        state
                    } else {
                        state.copy(
                            hasClipboardStrokes = hasAnyClipboard,
                            pasteAnchorPageId = if (hasAnyClipboard) state.pasteAnchorPageId else null,
                            pasteAnchorLocal = if (hasAnyClipboard) state.pasteAnchorLocal else null,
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
                        elementBlocksByPageId = state.elementBlocksByPageId.filterKeys { it in validPageIds },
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

    fun renameNotebook(newTitle: String) {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty() || cleanTitle == _uiState.value.notebookTitle) return
        _uiState.update { it.copy(notebookTitle = cleanTitle) }
        persistenceScope.launch {
            runCatching {
                repository.renameNotebook(notebookId, cleanTitle)
            }.onFailure { error ->
                Log.w("EditorViewModel", "Failed to rename notebook $notebookId", error)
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
                isSelectMode = opening && state.isSelectMode,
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
                    elementBlocksByPageId = s.elementBlocksByPageId + (newPage.id to emptyList()),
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
                val elementBlocks = if (page.id in loadedPageIds) {
                    _uiState.value.elementBlocksByPageId[page.id].orEmpty()
                } else {
                    repository.loadPageElementBlocks(updatedPage)
                }
                thumbnailManager?.generateAndSave(
                    notebookId = notebookId,
                    firstPage = updatedPage,
                    strokes = strokes,
                    mathBlocks = mathBlocks,
                    textBlocks = textBlocks,
                    elementBlocks = elementBlocks,
                )
            }
        }
    }

    /**
     * Loads or renders an async cached A4 thumbnail for [page] without blocking the main thread.
     */
    suspend fun loadThumbnail(page: NotePage): Bitmap {
        val revision = _uiState.value.thumbnailRevisions[page.id] ?: 0L
        thumbnailCache.getCached(page, revision)?.let { return it }

        val strokes: List<Stroke>
        val mathBlocks: List<MathBlock>
        val textBlocks: List<TextBlock>
        val elementBlocks: List<ElementBlock>
        if (page.id in loadedPageIds) {
            val state = _uiState.value
            strokes = state.strokesByPageId[page.id].orEmpty()
            mathBlocks = state.mathBlocksByPageId[page.id].orEmpty()
            textBlocks = state.textBlocksByPageId[page.id].orEmpty()
            elementBlocks = state.elementBlocksByPageId[page.id].orEmpty()
        } else {
            strokes = repository.loadPageStrokes(page)
            mathBlocks = repository.loadPageMathBlocks(page)
            textBlocks = repository.loadPageTextBlocks(page)
            elementBlocks = repository.loadPageElementBlocks(page)
        }
        return thumbnailCache.getOrRender(
            page = page,
            strokes = strokes,
            mathBlocks = mathBlocks,
            textBlocks = textBlocks,
            elementBlocks = elementBlocks,
            elementBitmapLoader = elementLibraryStorage?.let { it::loadBitmapBlockingForBackground },
            revision = revision,
        )
    }

    // --- Tool Selection ---

    fun selectTool(tool: ToolType) {
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        if (tool != ToolType.LASSO) {
            cancelConversionPreviewsInternal()
        }
        _uiState.update { state ->
            val clearSel = tool != ToolType.LASSO
            state.copy(
                selectedTool = tool,
                selectionPageId = if (clearSel) null else state.selectionPageId,
                selectedStrokeIndices = if (clearSel) emptySet() else state.selectedStrokeIndices,
                selectionBoundsLocal = if (clearSel) null else state.selectionBoundsLocal,
                selectedBlock = if (clearSel) null else state.selectedBlock,
                selectedElement = if (clearSel) null else state.selectedElement,
                mathPreviewState = if (clearSel) null else state.mathPreviewState,
                isRecognizingMath = !clearSel && state.isRecognizingMath,
                textPreviewState = if (clearSel) null else state.textPreviewState,
                isRecognizingText = !clearSel && state.isRecognizingText,
                mixedPreviewState = if (clearSel) null else state.mixedPreviewState,
                isRecognizingMixed = !clearSel && state.isRecognizingMixed,
                tutorCardState = if (clearSel) null else state.tutorCardState,
                isRunningTutor = !clearSel && state.isRunningTutor,
                highlightedPageId = if (clearSel) null else state.highlightedPageId,
                highlightedWorldBounds = if (clearSel) null else state.highlightedWorldBounds,
                pendingTutorModeForPrivacy = if (clearSel) null else state.pendingTutorModeForPrivacy,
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
            val selectedArgb = palette[slotIndex]
            val nextTool = when {
                targetTool == ToolType.HIGHLIGHTER -> ToolType.HIGHLIGHTER
                state.selectedTool == ToolType.TEXT -> ToolType.TEXT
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
                val updatedEditor = state.activeTextEditor?.copy(colorArgb = selectedArgb)
                state.copy(
                    selectedPenColorIndex = slotIndex,
                    selectedTool = nextTool,
                    activeTextEditor = updatedEditor,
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
                state.selectedTool == ToolType.TEXT -> ToolType.TEXT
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
                val updatedEditor = state.activeTextEditor?.copy(colorArgb = opaque)
                state.copy(
                    penColors = updatedPalette,
                    selectedPenColorIndex = slotIndex,
                    selectedTool = nextTool,
                    activeTextEditor = updatedEditor,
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
            val [updatedPalette, nextIndex] = if (existingIdx >= 0) {
                palette to existingIdx
            } else {
                val appended = palette + opaque
                colorPaletteStore.savePalette(targetTool, appended)
                appended to appended.lastIndex
            }
            colorPaletteStore.saveSelectedColorIndex(targetTool, nextIndex)
            val nextTool = when {
                targetTool == ToolType.HIGHLIGHTER -> ToolType.HIGHLIGHTER
                state.selectedTool == ToolType.TEXT -> ToolType.TEXT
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
                val updatedEditor = state.activeTextEditor?.copy(colorArgb = opaque)
                state.copy(
                    penColors = updatedPalette,
                    selectedPenColorIndex = nextIndex,
                    selectedTool = nextTool,
                    activeTextEditor = updatedEditor,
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
                state.selectedTool == ToolType.ERASER ||
                    state.selectedTool == ToolType.LASSO ||
                    state.selectedTool == ToolType.TEXT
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
            val effective = active && !state.isReadingMode
            if (state.isTempEraserActive == effective) state else state.copy(isTempEraserActive = effective)
        }
    }

    // --- Fullscreen, Reading Mode & Laser Pointer ---

    fun setFullscreen(enabled: Boolean) {
        _uiState.update { state ->
            if (state.isFullscreen == enabled) state else state.copy(isFullscreen = enabled)
        }
    }

    fun toggleReadingMode() {
        setReadingMode(!_uiState.value.isReadingMode)
    }

    fun setReadingMode(enabled: Boolean) {
        if (_uiState.value.isReadingMode == enabled) return
        if (enabled) {
            clearSelection()
            flushSaveImmediate()
        }
        _uiState.update { state ->
            state.copy(
                isReadingMode = enabled,
                isLaserPointerActive = enabled && state.isLaserPointerActive,
                isTempEraserActive = !enabled && state.isTempEraserActive,
            )
        }
    }

    fun setLaserPointerActive(active: Boolean) {
        _uiState.update { state ->
            val effective = active && state.isReadingMode
            if (state.isLaserPointerActive == effective) {
                state
            } else {
                state.copy(isLaserPointerActive = effective)
            }
        }
    }

    fun setLaserPointerStyle(style: LaserPointerStyle) {
        _uiState.update { state ->
            val updated = state.laserPointerSettings.copy(style = style)
            laserPointerSettingsStore.save(updated)
            state.copy(laserPointerSettings = updated)
        }
    }

    fun setLaserPointerColorMode(colorMode: LaserPointerColorMode) {
        _uiState.update { state ->
            val updated = state.laserPointerSettings.copy(colorMode = colorMode)
            laserPointerSettingsStore.save(updated)
            state.copy(laserPointerSettings = updated)
        }
    }

    fun setLaserPointerSingleColor(colorArgb: Int) {
        _uiState.update { state ->
            val updated = state.laserPointerSettings.copy(
                colorMode = LaserPointerColorMode.SINGLE_COLOR,
                singleColorArgb = colorArgb or (0xFF shl 24),
            )
            laserPointerSettingsStore.save(updated)
            state.copy(laserPointerSettings = updated)
        }
    }

    // --- Drawing & Erasing ---

    fun onStrokesFinished(pageId: String, newlyFinished: List<Stroke>) {
        if (newlyFinished.isEmpty() || pageId.isEmpty()) return
        val trimmed = newlyFinished.flatMap { PageStrokeClipper.trimStrokeToPage(it) }
        if (trimmed.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val startIndex = current.strokes.size
        val updatedElements = ElementStrokeBinder.attachNewStrokes(
            elements = current.elementBlocks,
            newStrokes = trimmed,
            startIndex = startIndex,
        )
        val updated = history.commit(
            current.copy(
                strokes = current.strokes + trimmed,
                elementBlocks = updatedElements,
            ),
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
            val remappedElements = ElementStrokeBinder.remapAfterStrokeListChange(
                oldStrokes = current.strokes,
                oldElements = current.elementBlocks,
                newStrokes = remaining,
                allowRebindNewPieces = true,
            )
            val transient = current.copy(
                strokes = remaining,
                elementBlocks = remappedElements,
            )
            history.updateTransient(transient)
            _uiState.update { state ->
                state.copy(
                    strokesByPageId = state.strokesByPageId + (pageId to remaining),
                    elementBlocksByPageId = state.elementBlocksByPageId + (pageId to remappedElements),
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
        cancelConversionPreviewsInternal()
        val snapshot = getOrCreateHistory(pageId).currentState
        val selectedStrokes = LassoSelectionManager.findSelectedStrokeIndices(snapshot.strokes, polygonLocal)
        val selectedMathIds = LassoSelectionManager.findSelectedMathBlockIds(snapshot.mathBlocks, polygonLocal)
        val selectedTextIds = LassoSelectionManager.findSelectedTextBlockIds(snapshot.textBlocks, polygonLocal)
        val hasAny = selectedStrokes.isNotEmpty() || selectedMathIds.isNotEmpty() || selectedTextIds.isNotEmpty()
        val bounds = if (hasAny) {
            LassoSelectionManager.computeCombinedUnionBounds(
                strokes = snapshot.strokes,
                selectedStrokeIndices = selectedStrokes,
                mathBlocks = snapshot.mathBlocks,
                selectedMathBlockIds = selectedMathIds,
                textBlocks = snapshot.textBlocks,
                selectedTextBlockIds = selectedTextIds,
            )
        } else {
            null
        }
        _uiState.update {
            it.copy(
                selectionPageId = if (hasAny && bounds != null) pageId else null,
                selectedStrokeIndices = selectedStrokes,
                selectedMathBlockIds = selectedMathIds,
                selectedTextBlockIds = selectedTextIds,
                selectionBoundsLocal = bounds,
                selectedBlock = null,
                mathPreviewState = null,
                isRecognizingMath = false,
                textPreviewState = null,
                isRecognizingText = false,
                mixedPreviewState = null,
                isRecognizingMixed = false,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
            )
        }
    }

    fun onLassoEmptyTap(pageId: String, tapLocal: WorldPoint) {
        commitSelectionStyleEdit()
        val state = _uiState.value
        when {
            state.mathPreviewState != null -> dismissMathPreview()
            state.textPreviewState != null -> dismissTextPreview()
            state.mixedPreviewState != null -> dismissMixedPreview()
            state.hasSelectedBlock -> clearSelection()
            state.hasSelection -> clearSelection()
            state.hasPasteAnchor -> dismissPasteAnchor()
            pageId.isNotEmpty() -> {
                // Allow S Pen tap in Lasso mode to directly select a tapped TextBlock (or its whole group) or MathBlock
                val hitText = InlineTextEditorLogic.hitTestTextBlock(
                    state.textBlocksByPageId[pageId].orEmpty(),
                    tapLocal,
                )
                if (hitText != null) {
                    selectTextBlock(pageId, hitText.id)
                    return
                }
                val hitMath = state.mathBlocksByPageId[pageId].orEmpty().lastOrNull { b ->
                    tapLocal.x in b.x..(b.x + b.width.coerceAtLeast(48f)) &&
                        tapLocal.y in b.y..(b.y + b.height.coerceAtLeast(32f))
                }
                if (hitMath != null) {
                    selectMathBlock(pageId, hitMath.id)
                    return
                }
                val hitElement = state.elementBlocksByPageId[pageId].orEmpty().lastOrNull { el ->
                    tapLocal.x in el.x..(el.x + el.width.coerceAtLeast(32f)) &&
                        tapLocal.y in el.y..(el.y + el.height.coerceAtLeast(32f))
                }
                if (hitElement != null) {
                    selectElementBlock(pageId, hitElement.id)
                    return
                }
                if (state.hasClipboardStrokes) {
                    _uiState.update {
                        it.copy(
                            pasteAnchorPageId = pageId,
                            pasteAnchorLocal = tapLocal,
                        )
                    }
                }
            }
        }
    }

    fun onFingerTapPage(pageId: String, tapLocal: WorldPoint) {
        val state = _uiState.value
        if (state.isReadingMode) return
        // Tapping outside while typing commits the active inline text block cleanly.
        if (state.activeTextEditor != null) {
            commitInlineTextEdit()
            return
        }
        // In Text tool mode, tapping an existing TextBlock opens inline edit; empty space starts a new block.
        if (state.effectiveTool == ToolType.TEXT && pageId.isNotEmpty() && !state.hasConversionPreview) {
            onTextToolTap(pageId, tapLocal)
            return
        }
        // When in Lasso mode, block overlays pass pointer input through so S Pen can lasso over
        // them cleanly; handle direct finger taps on blocks here so tapping a formula/text still
        // selects it immediately.
        if (state.effectiveTool == ToolType.LASSO && pageId.isNotEmpty() && !state.hasConversionPreview) {
            val hitText = InlineTextEditorLogic.hitTestTextBlock(
                state.textBlocksByPageId[pageId].orEmpty(),
                tapLocal,
            )
            if (hitText != null) {
                selectTextBlock(pageId, hitText.id)
                return
            }
            val hitMath = state.mathBlocksByPageId[pageId].orEmpty().lastOrNull { b ->
                tapLocal.x in b.x..(b.x + b.width.coerceAtLeast(48f)) &&
                    tapLocal.y in b.y..(b.y + b.height.coerceAtLeast(32f))
            }
            if (hitMath != null) {
                selectMathBlock(pageId, hitMath.id)
                return
            }
        }
        if (pageId.isNotEmpty() && !state.hasConversionPreview && state.effectiveTool != ToolType.ERASER) {
            val hitElement = state.elementBlocksByPageId[pageId].orEmpty().lastOrNull { el ->
                tapLocal.x in el.x..(el.x + el.width.coerceAtLeast(32f)) &&
                    tapLocal.y in el.y..(el.y + el.height.coerceAtLeast(32f))
            }
            if (hitElement != null) {
                selectElementBlock(pageId, hitElement.id)
                return
            }
        }
        clearSelection()
    }

    fun onTextToolTap(pageId: String, tapLocal: WorldPoint) {
        val state = _uiState.value
        if (state.isReadingMode || pageId.isEmpty() || state.hasConversionPreview) return
        if (state.activeTextEditor != null) {
            commitInlineTextEdit()
            return
        }
        val pageBlocks = state.textBlocksByPageId[pageId].orEmpty()
        val hitText = InlineTextEditorLogic.hitTestTextBlock(pageBlocks, tapLocal)
        if (hitText != null) {
            val groupMembers = TextBlockGroupManager.getGroupMembers(pageBlocks, hitText.id)
            if (groupMembers.size >= 2) {
                selectTextBlock(pageId, hitText.id)
            } else {
                startEditingTextBlock(pageId, hitText.id)
            }
        } else {
            startNewTextAt(pageId, tapLocal)
        }
    }

    fun startNewTextAt(pageId: String, tapLocal: WorldPoint) {
        val state = _uiState.value
        if (state.isReadingMode || pageId.isEmpty()) return
        if (state.pages.none { it.id == pageId }) return
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        val fontSize = InlineTextEditorLogic.clampFontSize(_uiState.value.textFontSize)
        val clampedPoint = InlineTextEditorLogic.clampInsertionPoint(
            localX = tapLocal.x,
            localY = tapLocal.y,
            fontSize = fontSize,
        )
        val colorArgb = InkColorPalette.toOpaqueArgb(_uiState.value.selectedPenColorArgb)
        val pageIndex = _uiState.value.pages.indexOfFirst { it.id == pageId }
        _uiState.update { s ->
            s.copy(
                currentPageIndex = if (pageIndex >= 0) pageIndex else s.currentPageIndex,
                selectionPageId = null,
                selectedStrokeIndices = emptySet(),
                selectedMathBlockIds = emptySet(),
                selectedTextBlockIds = emptySet(),
                selectionBoundsLocal = null,
                selectedBlock = null,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                activeTextEditor = InlineTextEditorState(
                    pageId = pageId,
                    existingBlockId = null,
                    localX = clampedPoint.x,
                    localY = clampedPoint.y,
                    draftText = "",
                    fontSize = fontSize,
                    colorArgb = colorArgb,
                ),
            )
        }
    }

    fun startEditingTextBlock(pageId: String, blockId: String) {
        val state = _uiState.value
        if (state.isReadingMode) return
        val targetBlock = state.textBlocksByPageId[pageId]?.firstOrNull { it.id == blockId } ?: return
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        _uiState.update { s ->
            s.copy(
                selectionPageId = null,
                selectedStrokeIndices = emptySet(),
                selectedMathBlockIds = emptySet(),
                selectedTextBlockIds = emptySet(),
                selectionBoundsLocal = null,
                selectedBlock = null,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                textFontSize = InlineTextEditorLogic.clampFontSize(targetBlock.fontSize),
                activeTextEditor = InlineTextEditorState(
                    pageId = pageId,
                    existingBlockId = targetBlock.id,
                    localX = targetBlock.x,
                    localY = targetBlock.y,
                    draftText = targetBlock.text,
                    fontSize = InlineTextEditorLogic.clampFontSize(targetBlock.fontSize),
                    colorArgb = InkColorPalette.toOpaqueArgb(targetBlock.color),
                ),
            )
        }
    }

    fun updateActiveTextDraft(draftText: String) {
        _uiState.update { state ->
            val editor = state.activeTextEditor ?: return@update state
            if (editor.draftText == draftText) state
            else state.copy(activeTextEditor = editor.copy(draftText = draftText))
        }
    }

    fun adjustActiveOrDefaultTextFontSize(deltaSteps: Int) {
        if (deltaSteps == 0) return
        _uiState.update { state ->
            val editor = state.activeTextEditor
            if (editor != null) {
                val nextSize = InlineTextEditorLogic.stepFontSize(editor.fontSize, deltaSteps)
                state.copy(
                    textFontSize = nextSize,
                    activeTextEditor = editor.copy(fontSize = nextSize),
                )
            } else {
                val nextSize = InlineTextEditorLogic.stepFontSize(state.textFontSize, deltaSteps)
                state.copy(textFontSize = nextSize)
            }
        }
    }

    fun setActiveTextColor(colorArgb: Int) {
        val opaque = InkColorPalette.toOpaqueArgb(colorArgb)
        _uiState.update { state ->
            val matchingIndex = state.penColors.indexOfFirst {
                InkColorPalette.toOpaqueArgb(it) == opaque
            }
            if (matchingIndex >= 0) {
                colorPaletteStore.saveSelectedColorIndex(ToolType.PEN, matchingIndex)
            }
            state.copy(
                selectedPenColorIndex = if (matchingIndex >= 0) matchingIndex else state.selectedPenColorIndex,
                activeTextEditor = state.activeTextEditor?.copy(colorArgb = opaque),
            )
        }
    }

    fun commitInlineTextEdit() {
        val editor = _uiState.value.activeTextEditor ?: return
        _uiState.update { it.copy(activeTextEditor = null) }

        val history = getOrCreateHistory(editor.pageId)
        val current = history.currentState
        val existing = editor.existingBlockId?.let { id ->
            current.textBlocks.firstOrNull { it.id == id }
        }
        when (
            val result = InlineTextEditorLogic.resolveCommit(
                editor = editor,
                existing = existing,
                newIdProvider = { UUID.randomUUID().toString() },
            )
        ) {
            InlineTextCommitResult.NoChange -> Unit
            is InlineTextCommitResult.Create -> {
                val updated = history.commit(current.copy(textBlocks = current.textBlocks + result.blocks))
                applyPageSnapshot(editor.pageId, updated, markDirty = true, clearSelection = false)
            }
            is InlineTextCommitResult.Update -> {
                val updatedBlocks = current.textBlocks.map {
                    if (it.id == result.block.id) result.block else it
                }
                val updated = history.commit(current.copy(textBlocks = updatedBlocks))
                applyPageSnapshot(editor.pageId, updated, markDirty = true, clearSelection = false)
            }
            is InlineTextCommitResult.Replace -> {
                val updatedBlocks = ArrayList<TextBlock>(current.textBlocks.size + result.blocks.size)
                for (block in current.textBlocks) {
                    if (block.id == result.oldBlockId) {
                        updatedBlocks.addAll(result.blocks)
                    } else {
                        updatedBlocks.add(block)
                    }
                }
                val updated = history.commit(current.copy(textBlocks = updatedBlocks))
                applyPageSnapshot(editor.pageId, updated, markDirty = true, clearSelection = false)
            }
            is InlineTextCommitResult.Delete -> {
                val updatedBlocks = current.textBlocks.filterNot { it.id == result.blockId }
                val updated = history.commit(current.copy(textBlocks = updatedBlocks))
                applyPageSnapshot(editor.pageId, updated, markDirty = true, clearSelection = false)
            }
        }
    }

    fun cancelInlineTextEdit() {
        _uiState.update { state ->
            if (state.activeTextEditor == null) state else state.copy(activeTextEditor = null)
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
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        _uiState.update {
            if (
                it.selectionPageId == null &&
                it.selectedStrokeIndices.isEmpty() &&
                it.selectedMathBlockIds.isEmpty() &&
                it.selectedTextBlockIds.isEmpty() &&
                it.selectedBlock == null &&
                it.selectedElement == null &&
                it.pasteAnchorPageId == null &&
                it.mathPreviewState == null &&
                it.textPreviewState == null &&
                it.mixedPreviewState == null
            ) {
                it
            } else {
                it.copy(
                    selectionPageId = null,
                    selectedStrokeIndices = emptySet(),
                    selectedMathBlockIds = emptySet(),
                    selectedTextBlockIds = emptySet(),
                    selectionBoundsLocal = null,
                    selectedBlock = null,
                    selectedElement = null,
                    mathPreviewState = null,
                    isRecognizingMath = false,
                    textPreviewState = null,
                    isRecognizingText = false,
                    mixedPreviewState = null,
                    isRecognizingMixed = false,
                    pasteAnchorPageId = null,
                    pasteAnchorLocal = null,
                )
            }
        }
    }

    fun moveSelectedStrokes(dxLocal: Float, dyLocal: Float) {
        commitSelectionStyleEdit()
        cancelConversionPreviewsInternal()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selected = state.selectedStrokeIndices
        val selectedMathIds = state.selectedMathBlockIds
        val selectedTextIds = state.selectedTextBlockIds
        if (selected.isEmpty() && selectedMathIds.isEmpty() && selectedTextIds.isEmpty()) return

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

        val maxPageX = (DocumentLayout.PAGE_WIDTH_WORLD - 32f).coerceAtLeast(0f)
        val maxPageY = (DocumentLayout.PAGE_HEIGHT_WORLD - 32f).coerceAtLeast(0f)
        val newMathBlocks = if (selectedMathIds.isEmpty()) {
            current.mathBlocks
        } else {
            current.mathBlocks.map { block ->
                if (block.id in selectedMathIds) {
                    block.copy(
                        x = (block.x + dxLocal).coerceIn(0f, maxPageX),
                        y = (block.y + dyLocal).coerceIn(0f, maxPageY),
                    )
                } else {
                    block
                }
            }
        }
        val movedTextBlocks = if (selectedTextIds.isEmpty()) {
            current.textBlocks
        } else {
            current.textBlocks.map { block ->
                if (block.id in selectedTextIds) {
                    block.copy(
                        x = (block.x + dxLocal).coerceIn(0f, maxPageX),
                        y = (block.y + dyLocal).coerceIn(0f, maxPageY),
                    )
                } else {
                    block
                }
            }
        }
        val newTextBlocks = if (selectedTextIds.isEmpty()) {
            movedTextBlocks
        } else {
            TextBlockGroupManager.regroupAfterMove(
                blocks = movedTextBlocks,
                movedIds = selectedTextIds,
                newGroupIdProvider = { UUID.randomUUID().toString() },
            )
        }

        // If this was a pure text selection and moving caused it to merge into a larger group,
        // expand selection to the unified merged group immediately so the grouping is obvious.
        val nextSelectedTextIds = if (
            selectedTextIds.isNotEmpty() &&
            newSelectedIndices.isEmpty() &&
            selectedMathIds.isEmpty()
        ) {
            val expanded = LinkedHashSet<String>(selectedTextIds)
            for (movedId in selectedTextIds) {
                val members = TextBlockGroupManager.getGroupMembers(newTextBlocks, movedId)
                if (members.size >= 2) {
                    members.forEach { expanded.add(it.id) }
                }
            }
            expanded
        } else {
            selectedTextIds
        }

        val hasRemaining = newSelectedIndices.isNotEmpty() || selectedMathIds.isNotEmpty() || nextSelectedTextIds.isNotEmpty()
        val updatedBounds = if (hasRemaining) {
            LassoSelectionManager.computeCombinedUnionBounds(
                strokes = newStrokes,
                selectedStrokeIndices = newSelectedIndices,
                mathBlocks = newMathBlocks,
                selectedMathBlockIds = selectedMathIds,
                textBlocks = newTextBlocks,
                selectedTextBlockIds = nextSelectedTextIds,
            )
        } else {
            null
        }
        val remappedElements = ElementStrokeBinder.remapAfterStrokeListChange(
            oldStrokes = current.strokes,
            oldElements = current.elementBlocks,
            newStrokes = newStrokes,
            allowRebindNewPieces = false,
        )
        val updated = history.commit(
            current.copy(
                strokes = newStrokes,
                mathBlocks = newMathBlocks,
                textBlocks = newTextBlocks,
                elementBlocks = remappedElements,
            ),
        )
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = !hasRemaining)
        if (hasRemaining && updatedBounds != null) {
            _uiState.update {
                it.copy(
                    selectionPageId = pageId,
                    selectedStrokeIndices = newSelectedIndices,
                    selectedMathBlockIds = selectedMathIds,
                    selectedTextBlockIds = nextSelectedTextIds,
                    selectionBoundsLocal = updatedBounds,
                )
            }
        }
    }

    fun scaleSelectedLassoItems(anchorX: Float, anchorY: Float, scale: Float) {
        if (kotlin.math.abs(scale - 1f) < 0.005f) return
        commitSelectionStyleEdit()
        cancelConversionPreviewsInternal()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selected = state.selectedStrokeIndices
        val selectedMathIds = state.selectedMathBlockIds
        val selectedTextIds = state.selectedTextBlockIds
        if (selected.isEmpty() && selectedMathIds.isEmpty() && selectedTextIds.isEmpty()) return

        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val newStrokes = ArrayList<Stroke>(current.strokes.size)
        val newSelectedIndices = LinkedHashSet<Int>()

        current.strokes.forEachIndexed { idx, stroke ->
            if (idx in selected) {
                val scaled = LassoSelectionManager.scaleStroke(stroke, anchorX, anchorY, scale)
                val trimmedPieces = PageStrokeClipper.trimStrokeToPage(scaled)
                for (piece in trimmedPieces) {
                    newSelectedIndices.add(newStrokes.size)
                    newStrokes.add(piece)
                }
            } else {
                newStrokes.add(stroke)
            }
        }

        val newMathBlocks = if (selectedMathIds.isEmpty()) {
            current.mathBlocks
        } else {
            current.mathBlocks.map { block ->
                if (block.id in selectedMathIds) {
                    val newW = (block.width * scale).coerceIn(48f, DocumentLayout.PAGE_WIDTH_WORLD - 16f)
                    val newH = (block.height * scale).coerceIn(32f, DocumentLayout.PAGE_HEIGHT_WORLD - 16f)
                    val newX = (anchorX + (block.x - anchorX) * scale)
                        .coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - newW).coerceAtLeast(0f))
                    val newY = (anchorY + (block.y - anchorY) * scale)
                        .coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - newH).coerceAtLeast(0f))
                    block.copy(
                        x = newX,
                        y = newY,
                        width = newW,
                        height = newH,
                        fontSize = (block.fontSize * scale).coerceIn(24f, 200f),
                    )
                } else {
                    block
                }
            }
        }

        val newTextBlocks = if (selectedTextIds.isEmpty()) {
            current.textBlocks
        } else {
            current.textBlocks.map { block ->
                if (block.id in selectedTextIds) {
                    val newW = (block.width * scale).coerceIn(48f, DocumentLayout.PAGE_WIDTH_WORLD - 16f)
                    val newH = (block.height * scale).coerceIn(28f, DocumentLayout.PAGE_HEIGHT_WORLD - 16f)
                    val newX = (anchorX + (block.x - anchorX) * scale)
                        .coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - newW).coerceAtLeast(0f))
                    val newY = (anchorY + (block.y - anchorY) * scale)
                        .coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - newH).coerceAtLeast(0f))
                    block.copy(
                        x = newX,
                        y = newY,
                        width = newW,
                        height = newH,
                        fontSize = (block.fontSize * scale).coerceIn(16f, 180f),
                    )
                } else {
                    block
                }
            }
        }

        val hasRemaining = newSelectedIndices.isNotEmpty() || selectedMathIds.isNotEmpty() || selectedTextIds.isNotEmpty()
        val updatedBounds = if (hasRemaining) {
            LassoSelectionManager.computeCombinedUnionBounds(
                strokes = newStrokes,
                selectedStrokeIndices = newSelectedIndices,
                mathBlocks = newMathBlocks,
                selectedMathBlockIds = selectedMathIds,
                textBlocks = newTextBlocks,
                selectedTextBlockIds = selectedTextIds,
            )
        } else {
            null
        }
        val remappedElements = ElementStrokeBinder.remapAfterStrokeListChange(
            oldStrokes = current.strokes,
            oldElements = current.elementBlocks,
            newStrokes = newStrokes,
            allowRebindNewPieces = false,
        )
        val updated = history.commit(
            current.copy(
                strokes = newStrokes,
                mathBlocks = newMathBlocks,
                textBlocks = newTextBlocks,
                elementBlocks = remappedElements,
            ),
        )
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = !hasRemaining)
        if (hasRemaining && updatedBounds != null) {
            _uiState.update {
                it.copy(
                    selectionPageId = pageId,
                    selectedStrokeIndices = newSelectedIndices,
                    selectedMathBlockIds = selectedMathIds,
                    selectedTextBlockIds = selectedTextIds,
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
        val selectedMaths = state.selectedMathBlocksInLasso
        val selectedTexts = state.selectedTextBlocksInLasso
        if (selectedStrokes.isEmpty() && selectedMaths.isEmpty() && selectedTexts.isEmpty()) return

        StrokeClipboardStore.put(
            strokes = selectedStrokes,
            boundsLocal = bounds,
            sourcePageId = pageId,
            wasCut = false,
            mathBlocks = selectedMaths,
            textBlocks = selectedTexts,
        )
        _uiState.update {
            it.copy(
                hasClipboardStrokes = true,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                statusMessage = "已複製選取內容",
            )
        }
    }

    fun cutSelectedStrokes() {
        commitSelectionStyleEdit()
        cancelConversionPreviewsInternal()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val bounds = state.selectionBoundsLocal ?: return
        val selected = state.selectedStrokeIndices
        val selectedStrokes = state.selectedStrokes
        val selectedMathIds = state.selectedMathBlockIds
        val selectedTextIds = state.selectedTextBlockIds
        val selectedMaths = state.selectedMathBlocksInLasso
        val selectedTexts = state.selectedTextBlocksInLasso
        if (selectedStrokes.isEmpty() && selectedMaths.isEmpty() && selectedTexts.isEmpty()) return

        StrokeClipboardStore.put(
            strokes = selectedStrokes,
            boundsLocal = bounds,
            sourcePageId = pageId,
            wasCut = true,
            mathBlocks = selectedMaths,
            textBlocks = selectedTexts,
        )
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val remainingStrokes = current.strokes.filterIndexed { index, _ -> index !in selected }
        val remainingMaths = if (selectedMathIds.isEmpty()) {
            current.mathBlocks
        } else {
            current.mathBlocks.filterNot { it.id in selectedMathIds }
        }
        val remainingTexts = if (selectedTextIds.isEmpty()) {
            current.textBlocks
        } else {
            TextBlockGroupManager.cleanupSingletonGroups(
                current.textBlocks.filterNot { it.id in selectedTextIds },
            )
        }
        val remappedElements = ElementStrokeBinder.remapAfterStrokeListChange(
            oldStrokes = current.strokes,
            oldElements = current.elementBlocks,
            newStrokes = remainingStrokes,
            allowRebindNewPieces = false,
        )
        val updated = history.commit(
            current.copy(
                strokes = remainingStrokes,
                mathBlocks = remainingMaths,
                textBlocks = remainingTexts,
                elementBlocks = remappedElements,
            ),
        )
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                hasClipboardStrokes = true,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                statusMessage = "已剪下選取內容",
            )
        }
    }

    fun pasteClipboardStrokes(
        targetPageId: String? = null,
        targetCenterLocal: WorldPoint? = null,
    ) {
        commitSelectionStyleEdit()
        when (StrokeClipboardStore.resolvedActiveKind()) {
            ClipboardContentKind.MATH_BLOCK,
            ClipboardContentKind.TEXT_BLOCK,
            -> {
                pasteClipboardBlock(
                    targetPageId = targetPageId,
                    targetCenterLocal = targetCenterLocal,
                )
                return
            }
            ClipboardContentKind.STROKES -> Unit
            null -> return
        }
        val payload = StrokeClipboardStore.current ?: return
        if (!payload.isNotEmpty) return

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

        val margin = StrokePastePlacement.PAGE_MARGIN_WORLD
        val newMathBlocks = ArrayList<MathBlock>(current.mathBlocks.size + payload.mathBlocks.size)
        newMathBlocks.addAll(current.mathBlocks)
        val pastedMathIds = LinkedHashSet<String>()
        for (srcMath in payload.mathBlocks) {
            val newId = UUID.randomUUID().toString()
            val maxX = (DocumentLayout.PAGE_WIDTH_WORLD - margin - srcMath.width).coerceAtLeast(margin)
            val maxY = (DocumentLayout.PAGE_HEIGHT_WORLD - margin - srcMath.height).coerceAtLeast(margin)
            newMathBlocks.add(
                srcMath.copy(
                    id = newId,
                    pageId = resolvedPageId,
                    x = (srcMath.x + translation.x).coerceIn(margin, maxX),
                    y = (srcMath.y + translation.y).coerceIn(margin, maxY),
                ),
            )
            pastedMathIds.add(newId)
        }

        val newTextBlocks = ArrayList<TextBlock>(current.textBlocks.size + payload.textBlocks.size)
        newTextBlocks.addAll(current.textBlocks)
        val pastedTextIds = LinkedHashSet<String>()
        for (srcText in payload.textBlocks) {
            val newId = UUID.randomUUID().toString()
            val maxX = (DocumentLayout.PAGE_WIDTH_WORLD - margin - srcText.width).coerceAtLeast(margin)
            val maxY = (DocumentLayout.PAGE_HEIGHT_WORLD - margin - srcText.height).coerceAtLeast(margin)
            newTextBlocks.add(
                srcText.copy(
                    id = newId,
                    pageId = resolvedPageId,
                    x = (srcText.x + translation.x).coerceIn(margin, maxX),
                    y = (srcText.y + translation.y).coerceIn(margin, maxY),
                ),
            )
            pastedTextIds.add(newId)
        }

        if (pastedIndices.isEmpty() && pastedMathIds.isEmpty() && pastedTextIds.isEmpty()) return

        StrokeClipboardStore.incrementPasteCount()
        val pastedBounds = LassoSelectionManager.computeCombinedUnionBounds(
            strokes = newStrokes,
            selectedStrokeIndices = pastedIndices,
            mathBlocks = newMathBlocks,
            selectedMathBlockIds = pastedMathIds,
            textBlocks = newTextBlocks,
            selectedTextBlockIds = pastedTextIds,
        )
        val remappedElements = ElementStrokeBinder.remapAfterStrokeListChange(
            oldStrokes = current.strokes,
            oldElements = current.elementBlocks,
            newStrokes = newStrokes,
            allowRebindNewPieces = false,
        )
        val updated = history.commit(
            current.copy(
                strokes = newStrokes,
                mathBlocks = newMathBlocks,
                textBlocks = newTextBlocks,
                elementBlocks = remappedElements,
            ),
        )
        applyPageSnapshot(resolvedPageId, updated, markDirty = true, clearSelection = false)

        _uiState.update {
            it.copy(
                selectedTool = ToolType.LASSO,
                selectionPageId = resolvedPageId,
                selectedStrokeIndices = pastedIndices,
                selectedMathBlockIds = pastedMathIds,
                selectedTextBlockIds = pastedTextIds,
                selectionBoundsLocal = pastedBounds,
                selectedBlock = null,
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
        cancelConversionPreviewsInternal()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selected = state.selectedStrokeIndices
        val selectedMathIds = state.selectedMathBlockIds
        val selectedTextIds = state.selectedTextBlockIds
        if (selected.isEmpty() && selectedMathIds.isEmpty() && selectedTextIds.isEmpty()) return

        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val remainingStrokes = current.strokes.filterIndexed { index, _ -> index !in selected }
        val remainingMaths = if (selectedMathIds.isEmpty()) {
            current.mathBlocks
        } else {
            current.mathBlocks.filterNot { it.id in selectedMathIds }
        }
        val remainingTexts = if (selectedTextIds.isEmpty()) {
            current.textBlocks
        } else {
            TextBlockGroupManager.cleanupSingletonGroups(
                current.textBlocks.filterNot { it.id in selectedTextIds },
            )
        }
        val remappedElements = ElementStrokeBinder.remapAfterStrokeListChange(
            oldStrokes = current.strokes,
            oldElements = current.elementBlocks,
            newStrokes = remainingStrokes,
            allowRebindNewPieces = false,
        )
        val updated = history.commit(
            current.copy(
                strokes = remainingStrokes,
                mathBlocks = remainingMaths,
                textBlocks = remainingTexts,
                elementBlocks = remappedElements,
            ),
        )
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = true)
    }

    fun convertSelectedStrokesToMath() {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selectedIndices = state.selectedStrokeIndices
        val bounds = state.selectionBoundsLocal ?: return
        if (selectedIndices.isEmpty() || state.isRecognizingAny) return

        val history = getOrCreateHistory(pageId)
        val currentSnapshot = history.currentState
        val selectedStrokes = selectedIndices.sorted().mapNotNull { currentSnapshot.strokes.getOrNull(it) }
        if (selectedStrokes.isEmpty()) return

        val colorAnalysis = StrokeColorAnalyzer.analyzeStrokes(selectedStrokes)

        cancelConversionPreviewsInternal()
        val initialPreview = MathPreviewState(
            pageId = pageId,
            selectedStrokeIndices = selectedIndices,
            targetBounds = bounds,
            colorArgb = colorAnalysis.dominantColorArgb,
            detectedColors = colorAnalysis.detectedColors,
            isLoading = true,
        )
        _uiState.update {
            it.copy(
                isRecognizingMath = true,
                mathPreviewState = initialPreview,
                isRecognizingText = false,
                textPreviewState = null,
                isRecognizingMixed = false,
                mixedPreviewState = null,
            )
        }

        mathPreviewJob = viewModelScope.launch {
            try {
                val positioned = StrokeColorAnalyzer.toPositionedPenStrokes(selectedStrokes)
                val mathSeg = StrokeColorAnalyzer.segmentStrokesForMath(positioned)

                var finalLatex = ""
                var finalConfidence = 0f
                var finalUsedMock = false
                var hasInlineMultiColor = false
                var finalCandidates: List<MathRecognitionCandidate> = emptyList()

                // If the formula has horizontally separable color runs (e.g. blue \int_a^b + black f(x,y)dy + blue dx),
                // recognize each same-color cluster and emit exact inline color LaTeX segments!
                if (mathSeg.isHorizontallySeparable && mathSeg.clusters.size > 1) {
                    val clusterResults = withContext(Dispatchers.Default) {
                        val pieces = mutableListOf<String>()
                        var confSum = 0f
                        var anyMock = false
                        var allSucceeded = true

                        for ([strokeIndices, colorArgb] in mathSeg.clusters) {
                            val clusterStrokes = strokeIndices.mapNotNull { selectedStrokes.getOrNull(it) }
                            if (clusterStrokes.isEmpty()) continue
                            val bitmap = StrokeBitmapRenderer.renderToOcrBitmap(clusterStrokes)
                            if (bitmap == null) {
                                allSucceeded = false
                                break
                            }
                            val res = try {
                                mathRecognizer.recognize(bitmap)
                            } finally {
                                bitmap.recycle()
                            }
                            val pieceLatex = res.latex.trim()
                            if (pieceLatex.isEmpty()) {
                                allSucceeded = false
                                break
                            }
                            val hex = InkColorPalette.formatHexRgb(colorArgb)
                            @Suppress("SpellCheckingInspection")
                            pieces.add("\\textcolor{$hex}{$pieceLatex}")
                            confSum += res.confidence
                            if (res.usedMockFallback) anyMock = true
                        }

                        if (allSucceeded && pieces.isNotEmpty()) {
                            val combined = pieces.joinToString(" ")
                            val rendersCleanly = LatexDrawableRenderer.createDrawable(combined) != null
                            if (rendersCleanly) {
                                Triple(combined, confSum / pieces.size, anyMock)
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                    }

                    if (clusterResults != null) {
                        finalLatex = clusterResults.first
                        finalConfidence = clusterResults.second
                        finalUsedMock = clusterResults.third
                        hasInlineMultiColor = true
                    }
                }

                // Single-color fast path or fallback for vertically nested multicolor structures (e.g., fractions)
                if (finalLatex.isBlank()) {
                    val result = withContext(Dispatchers.Default) {
                        val bitmap = StrokeBitmapRenderer.renderToOcrBitmap(selectedStrokes)
                            ?: return@withContext null
                        try {
                            mathRecognizer.recognize(bitmap)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    if (result != null && result.latex.isNotBlank()) {
                        finalLatex = result.latex
                        finalConfidence = result.confidence
                        finalUsedMock = result.usedMockFallback
                        finalCandidates = result.candidates
                    }
                }

                if (finalLatex.isBlank()) {
                    _uiState.update { current ->
                        val active = current.mathPreviewState ?: return@update current.copy(isRecognizingMath = false)
                        current.copy(
                            isRecognizingMath = false,
                            mathPreviewState = active.copy(
                                isLoading = false,
                                rawLatex = "",
                                hasInlineMultiColor = false,
                                errorMessage = "無法辨識數學公式，請重新圈選清晰筆跡或點擊「編輯語法」手動輸入。",
                            ),
                        )
                    }
                    return@launch
                }

                _uiState.update { current ->
                    val active = current.mathPreviewState ?: return@update current.copy(isRecognizingMath = false)
                    current.copy(
                        isRecognizingMath = false,
                        mathPreviewState = active.copy(
                            isLoading = false,
                            rawLatex = finalLatex,
                            candidates = finalCandidates,
                            confidence = finalConfidence,
                            usedMockFallback = finalUsedMock,
                            hasInlineMultiColor = hasInlineMultiColor,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("EditorViewModel", "Math OCR conversion failed", t)
                val detail = t.message?.takeIf { it.isNotBlank() }
                    ?: t.cause?.message?.takeIf { it.isNotBlank() }
                    ?: t::class.java.simpleName
                _uiState.update { current ->
                    val active = current.mathPreviewState ?: return@update current.copy(isRecognizingMath = false)
                    current.copy(
                        isRecognizingMath = false,
                        mathPreviewState = active.copy(
                            isLoading = false,
                            errorMessage = "公式辨識失敗：$detail",
                        ),
                    )
                }
            }
        }
    }

    fun updateMathPreviewLatex(updatedLatex: String) {
        _uiState.update { state ->
            val preview = state.mathPreviewState ?: return@update state
            state.copy(
                mathPreviewState = preview.copy(
                    rawLatex = updatedLatex,
                    errorMessage = null,
                ),
            )
        }
    }

    fun selectMathPreviewCandidate(candidate: MathRecognitionCandidate) {
        _uiState.update { state ->
            val preview = state.mathPreviewState ?: return@update state
            state.copy(
                mathPreviewState = preview.copy(
                    rawLatex = candidate.latex,
                    confidence = candidate.confidence,
                    errorMessage = null,
                ),
            )
        }
    }

    fun updateMathPreviewColor(colorArgb: Int) {
        val opaque = InkColorPalette.toOpaqueArgb(colorArgb)
        _uiState.update { state ->
            val preview = state.mathPreviewState ?: return@update state
            state.copy(mathPreviewState = preview.copy(colorArgb = opaque))
        }
    }

    fun confirmMathPreviewReplace() {
        val preview = _uiState.value.mathPreviewState ?: return
        val cleanLatex = preview.rawLatex.trim()
        if (preview.isLoading || cleanLatex.isEmpty()) return

        cancelMathPreviewInternal()
        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val remainingStrokes = currentSnapshot.strokes.filterIndexed { index, _ ->
            index !in preview.selectedStrokeIndices
        }
        val bounds = preview.targetBounds
        val blockWidth = bounds.width.coerceAtLeast(120f)
        val blockHeight = bounds.height.coerceAtLeast(64f)
        val newMathBlock = MathBlock(
            id = UUID.randomUUID().toString(),
            pageId = preview.pageId,
            latex = cleanLatex,
            x = bounds.left,
            y = bounds.top,
            width = blockWidth,
            height = blockHeight,
            fontSize = (blockHeight * 0.72f).coerceIn(48f, 96f),
            textColorArgb = preview.colorArgb,
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                strokes = remainingStrokes,
                mathBlocks = currentSnapshot.mathBlocks + newMathBlock,
            ),
        )
        applyPageSnapshot(preview.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRecognizingMath = false,
                mathPreviewState = null,
                statusMessage = "已將手寫公式替換為 LaTeX。",
            )
        }
    }

    fun confirmMathPreviewKeepBoth() {
        val preview = _uiState.value.mathPreviewState ?: return
        val cleanLatex = preview.rawLatex.trim()
        if (preview.isLoading || cleanLatex.isEmpty()) return

        cancelMathPreviewInternal()
        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val bounds = preview.targetBounds
        val blockWidth = bounds.width.coerceAtLeast(120f)
        val blockHeight = bounds.height.coerceAtLeast(64f)
        val placementOrigin = MathPreviewPositioning.computeKeepBothBlockOrigin(
            selectionBounds = bounds,
            blockWidth = blockWidth,
            blockHeight = blockHeight,
        )
        val newMathBlock = MathBlock(
            id = UUID.randomUUID().toString(),
            pageId = preview.pageId,
            latex = cleanLatex,
            x = placementOrigin.x,
            y = placementOrigin.y,
            width = blockWidth,
            height = blockHeight,
            fontSize = (blockHeight * 0.72f).coerceIn(48f, 96f),
            textColorArgb = preview.colorArgb,
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                mathBlocks = currentSnapshot.mathBlocks + newMathBlock,
            ),
        )
        applyPageSnapshot(preview.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRecognizingMath = false,
                mathPreviewState = null,
                statusMessage = "已保留原手寫筆跡，並於旁邊插入 LaTeX 公式。",
            )
        }
    }

    fun dismissMathPreview() {
        cancelMathPreviewInternal()
        _uiState.update { state ->
            if (state.mathPreviewState == null && !state.isRecognizingMath) {
                state
            } else {
                state.copy(
                    isRecognizingMath = false,
                    mathPreviewState = null,
                )
            }
        }
    }

    private fun cancelMathPreviewInternal() {
        mathPreviewJob?.cancel()
        mathPreviewJob = null
    }

    private fun cancelTextPreviewInternal() {
        textPreviewJob?.cancel()
        textPreviewJob = null
    }

    private fun cancelMixedPreviewInternal() {
        mixedPreviewJob?.cancel()
        mixedPreviewJob = null
    }

    private fun cancelTutorInternal() {
        tutorJob?.cancel()
        tutorJob = null
        highlightClearJob?.cancel()
        highlightClearJob = null
    }

    private fun cancelConversionPreviewsInternal() {
        cancelMathPreviewInternal()
        cancelTextPreviewInternal()
        cancelMixedPreviewInternal()
        cancelTutorInternal()
    }

    // --- Opt-in AI Proof Tutor (Check / Explain / Calculate) ---

    fun requestAiTutor(mode: TutorMode) {
        commitSelectionStyleEdit()
        val state = _uiState.value
        if (!state.hasSelectedStrokes || state.isRecognizingAny) return
        if (state.hasAcceptedAiPrivacyNotice) {
            runAiTutor(mode)
        } else {
            _uiState.update { it.copy(pendingTutorModeForPrivacy = mode) }
        }
    }

    fun acceptAiPrivacyNoticeAndRun() {
        val pendingMode = _uiState.value.pendingTutorModeForPrivacy ?: return
        aiTutorSettingsStore.markPrivacyNoticeAccepted()
        _uiState.update {
            it.copy(
                hasAcceptedAiPrivacyNotice = true,
                pendingTutorModeForPrivacy = null,
            )
        }
        runAiTutor(pendingMode)
    }

    fun dismissAiPrivacyNotice() {
        _uiState.update { it.copy(pendingTutorModeForPrivacy = null) }
    }

    fun saveAiTutorBackendUrl(rawUrl: String) {
        val clean = rawUrl.trim().trimEnd('/')
        val updatedClient = onSaveAiTutorBackendUrl?.invoke(clean) ?: run {
            val current = aiTutorSettingsStore.load()
            aiTutorSettingsStore.save(current.copy(backendBaseUrl = clean))
            HttpAiTutorClient.createOrOfflineFallback(clean)
        }
        activeAiTutorClient = updatedClient
        val isDemo = updatedClient.isOfflineDemo
        val status = if (isDemo) {
            "已切換為離線示範模式。"
        } else {
            "已切換至 AI 後端：$clean"
        }
        _uiState.update {
            it.copy(
                aiBackendBaseUrl = clean,
                isAiDemoMode = isDemo,
                statusMessage = status,
            )
        }
    }

    suspend fun testAiTutorBackendConnection(rawUrl: String): Result<AiTutorHealthResult> =
        HttpAiTutorClient.checkHealth(rawUrl)

    fun runAiTutor(mode: TutorMode) {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val activeCard = state.tutorCardState
        val pageId = state.selectionPageId ?: activeCard?.pageId ?: return
        val selectedIndices = state.selectedStrokeIndices.ifEmpty {
            activeCard?.linesById?.values?.flatMap { it.pageStrokeIndices }?.toSet().orEmpty()
        }
        val bounds = state.selectionBoundsLocal ?: activeCard?.targetBounds ?: return
        if (selectedIndices.isEmpty()) return

        val history = getOrCreateHistory(pageId)
        val pageStrokes = history.currentState.strokes

        cancelConversionPreviewsInternal()
        val client = activeAiTutorClient
        val isDemo = client.isOfflineDemo
        val language = state.textRecognitionLanguage

        _uiState.update {
            it.copy(
                isRunningTutor = true,
                tutorCardState = TutorCardState(
                    pageId = pageId,
                    linesById = emptyMap(),
                    targetBounds = bounds,
                    mode = mode,
                    isLoading = true,
                    usedMockFallback = isDemo,
                ),
                isRecognizingMath = false,
                mathPreviewState = null,
                isRecognizingText = false,
                textPreviewState = null,
                isRecognizingMixed = false,
                mixedPreviewState = null,
                highlightedPageId = null,
                highlightedWorldBounds = null,
                pendingTutorModeForPrivacy = null,
            )
        }

        tutorJob = viewModelScope.launch {
            try {
                val groupedLines = withContext(tutorComputeDispatcher) {
                    tutorLineGrouper(pageStrokes, selectedIndices)
                }

                if (groupedLines.isEmpty()) {
                    _uiState.update { current ->
                        val card = current.tutorCardState
                            ?: return@update current.copy(isRunningTutor = false)
                        current.copy(
                            isRunningTutor = false,
                            tutorCardState = card.copy(
                                isLoading = false,
                                errorMessage = "無法分群選取的筆跡，請重新圈選清晰筆跡。",
                            ),
                        )
                    }
                    return@launch
                }

                val transcribedLines = if (isDemo) {
                    groupedLines
                } else {
                    AiTutorLineGrouper.transcribeLines(
                        lines = groupedLines,
                        mathRecognizer = mathRecognizer,
                        textRecognizer = textRecognizer,
                        language = language,
                    )
                }

                val imageBase64 = withContext(tutorComputeDispatcher) {
                    try {
                        val bitmap = StrokeBitmapRenderer.renderMarkedLinesForAiBitmap(transcribedLines)
                            ?: return@withContext ""
                        try {
                            StrokeBitmapRenderer.encodeBitmapToPngBase64(bitmap)
                        } finally {
                            bitmap.recycle()
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        ""
                    }
                }

                if (!isDemo && imageBase64.isEmpty()) {
                    _uiState.update { current ->
                        val card = current.tutorCardState
                            ?: return@update current.copy(isRunningTutor = false)
                        current.copy(
                            isRunningTutor = false,
                            tutorCardState = card.copy(
                                isLoading = false,
                                linesById = transcribedLines.associateBy { it.lineId },
                                errorMessage = "無法產生標記圖片，請重新圈選清晰筆跡。",
                            ),
                        )
                    }
                    return@launch
                }

                val request = TutorRequest(
                    mode = mode,
                    imagePngBase64 = imageBase64,
                    lines = transcribedLines.map { line ->
                        TutorLinePayload(
                            lineId = line.lineId,
                            localTranscript = line.localTranscript,
                        )
                    },
                )

                val linesById = transcribedLines.associateBy { it.lineId }
                val result = client.requestFeedback(request)
                result.fold(
                    onSuccess = { response ->
                        _uiState.update { current ->
                            val card = current.tutorCardState
                                ?: return@update current.copy(isRunningTutor = false)
                            current.copy(
                                isRunningTutor = false,
                                tutorCardState = card.copy(
                                    linesById = linesById,
                                    isLoading = false,
                                    response = response,
                                    usedMockFallback = isDemo,
                                    errorMessage = null,
                                ),
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update { current ->
                            val card = current.tutorCardState
                                ?: return@update current.copy(isRunningTutor = false)
                            current.copy(
                                isRunningTutor = false,
                                tutorCardState = card.copy(
                                    linesById = linesById,
                                    isLoading = false,
                                    response = null,
                                    errorMessage = error.message ?: "請求 AI 助教失敗，請稍後再試。",
                                ),
                            )
                        }
                    },
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { current ->
                    val card = current.tutorCardState
                        ?: return@update current.copy(isRunningTutor = false)
                    current.copy(
                        isRunningTutor = false,
                        tutorCardState = card.copy(
                            isLoading = false,
                            errorMessage = t.message ?: "AI 批改過程發生錯誤，請稍後再試。",
                        ),
                    )
                }
            }
        }
    }

    fun highlightTutorLine(lineId: Int) {
        val card = _uiState.value.tutorCardState ?: return
        val line = card.linesById[lineId] ?: return
        val nextTrigger = _uiState.value.highlightTriggerId + 1L
        highlightClearJob?.cancel()
        _uiState.update {
            it.copy(
                highlightedPageId = card.pageId,
                highlightedWorldBounds = line.worldBounds,
                highlightTriggerId = nextTrigger,
            )
        }
        highlightClearJob = viewModelScope.launch {
            delay(TUTOR_HIGHLIGHT_DURATION_MS.milliseconds)
            _uiState.update { current ->
                if (current.highlightTriggerId == nextTrigger) {
                    current.copy(
                        highlightedPageId = null,
                        highlightedWorldBounds = null,
                    )
                } else {
                    current
                }
            }
        }
    }

    fun keepTutorFeedbackOnPage() {
        val card = _uiState.value.tutorCardState ?: return
        val response = card.response ?: return
        if (card.isLoading) return

        val content = TutorFeedbackFormatter.formatAsRichTextContent(
            mode = card.mode,
            response = response,
        )
        if (content.isBlank()) return

        cancelTutorInternal()
        val history = getOrCreateHistory(card.pageId)
        val currentSnapshot = history.currentState
        val estimatedSize = TextBlockSizeEstimator.estimateWorldSize(
            content = content,
            fontSizeWorld = TutorFeedbackFormatter.DEFAULT_PINNED_FONT_SIZE_WORLD,
            maxWidthWorld = TutorFeedbackFormatter.DEFAULT_PINNED_MAX_WIDTH_WORLD,
        )
        val origin = MathPreviewPositioning.computeKeepBothBlockOrigin(
            selectionBounds = card.targetBounds,
            blockWidth = estimatedSize.widthWorld,
            blockHeight = estimatedSize.heightWorld,
        )
        val richBlock = RichTextMathBlock(
            id = UUID.randomUUID().toString(),
            pageId = card.pageId,
            content = content,
            x = origin.x,
            y = origin.y,
            width = estimatedSize.widthWorld,
            height = estimatedSize.heightWorld,
            fontSize = TutorFeedbackFormatter.DEFAULT_PINNED_FONT_SIZE_WORLD,
            colorArgb = InkColorPalette.BLACK_ARGB,
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                textBlocks = currentSnapshot.textBlocks + richBlock.toTextBlock(),
            ),
        )
        applyPageSnapshot(card.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRunningTutor = false,
                tutorCardState = null,
                highlightedPageId = null,
                highlightedWorldBounds = null,
                statusMessage = "已將 AI 回饋釘選至頁面，可離線檢視與復原。",
            )
        }
    }

    fun dismissTutorCard() {
        cancelTutorInternal()
        _uiState.update { state ->
            if (state.tutorCardState == null && !state.isRunningTutor && state.highlightedWorldBounds == null) {
                state
            } else {
                state.copy(
                    isRunningTutor = false,
                    tutorCardState = null,
                    highlightedPageId = null,
                    highlightedWorldBounds = null,
                )
            }
        }
    }

    @VisibleForTesting
    internal fun seedSelectionForTesting(
        pageId: String,
        selectedStrokeIndices: Set<Int>,
        boundsLocal: WorldBounds,
    ) {
        _uiState.update {
            it.copy(
                selectionPageId = pageId,
                selectedStrokeIndices = selectedStrokeIndices,
                selectionBoundsLocal = boundsLocal,
            )
        }
    }

    fun convertSelectedStrokesToText(languageOverride: TextRecognitionLanguage? = null) {
        val recognizer = textRecognizer ?: return
        commitSelectionStyleEdit()
        val state = _uiState.value
        val activePreview = state.textPreviewState
        val pageId = state.selectionPageId ?: activePreview?.pageId ?: return
        val selectedIndices = state.selectedStrokeIndices.ifEmpty {
            activePreview?.selectedStrokeIndices.orEmpty()
        }
        val bounds = state.selectionBoundsLocal ?: activePreview?.targetBounds ?: return
        if (selectedIndices.isEmpty() || state.isRecognizingMath) return
        if (languageOverride == null && state.isRecognizingText) return

        val history = getOrCreateHistory(pageId)
        val currentSnapshot = history.currentState
        val selectedStrokes = selectedIndices.sorted().mapNotNull { currentSnapshot.strokes.getOrNull(it) }
        if (selectedStrokes.isEmpty()) return

        val targetLanguage = languageOverride ?: state.textRecognitionLanguage
        val colorAnalysis = StrokeColorAnalyzer.analyzeStrokes(selectedStrokes)
        val resolvedColor = colorAnalysis.dominantColorArgb
        val initialFontSize = estimateTextBlockFontSize(
            selectedStrokes = selectedStrokes,
            blockHeight = bounds.height.coerceAtLeast(44f),
            lineCount = 1,
        )

        cancelConversionPreviewsInternal()
        val initialPreview = TextPreviewState(
            pageId = pageId,
            selectedStrokeIndices = selectedIndices,
            targetBounds = bounds,
            resolvedColorArgb = resolvedColor,
            colorSpans = emptyList(),
            estimatedFontSize = initialFontSize,
            isLoading = true,
            language = targetLanguage,
        )
        _uiState.update {
            it.copy(
                textRecognitionLanguage = targetLanguage,
                isRecognizingText = true,
                textPreviewState = initialPreview,
                isRecognizingMath = false,
                mathPreviewState = null,
                isRecognizingMixed = false,
                mixedPreviewState = null,
            )
        }

        textPreviewJob = viewModelScope.launch {
            try {
                val positioned = StrokeColorAnalyzer.toPositionedPenStrokes(selectedStrokes)
                val clusters = StrokeColorAnalyzer.segmentStrokesForText(positioned)

                val recognizedText: String
                val colorSpans: List<com.example.mynotes.domain.model.ColoredTextSpan>
                val candidates: List<String>
                val downloadedNow: Boolean

                if (clusters.size > 1) {
                    // Multicolor handwriting: recognize each same-color cluster in parallel
                    // so every word/segment keeps its exact original handwritten ink color.
                    val clusterResults = coroutineScope {
                        clusters.map { cluster ->
                            async {
                                val clusterStrokes = cluster.strokeIndices.mapNotNull {
                                    selectedStrokes.getOrNull(it)
                                }
                                if (clusterStrokes.isEmpty()) {
                                    cluster to null
                                } else {
                                    cluster to recognizer.recognize(
                                        strokes = clusterStrokes,
                                        language = targetLanguage,
                                    )
                                }
                            }
                        }.awaitAll()
                    }

                    val primaryFragments = clusterResults.mapNotNull { [cluster, res] ->
                        val text = res?.text?.trim().orEmpty()
                        if (text.isNotEmpty()) cluster to text else null
                    }
                    val referenceHeight = (initialFontSize / 0.72f).coerceAtLeast(24f)
                    val assembly = StrokeColorAnalyzer.assembleColoredText(
                        fragments = primaryFragments,
                        referenceLineHeight = referenceHeight,
                    )
                    recognizedText = assembly.text
                    colorSpans = assembly.spans
                    downloadedNow = clusterResults.any { it.second?.downloadedModelNow == true }

                    // Build top alternative sentence candidates by swapping the most ambiguous cluster
                    val altCandidates = LinkedHashSet<String>()
                    if (recognizedText.isNotBlank()) altCandidates.add(recognizedText)
                    clusterResults.forEachIndexed { cIdx, [_, res] ->
                        val alts = res?.candidates.orEmpty().drop(1).take(2)
                        for (altWord in alts) {
                            val swappedFragments = clusterResults.mapIndexedNotNull { idx, [cl, r] ->
                                val txt = if (idx == cIdx) altWord else r?.text?.trim().orEmpty()
                                if (txt.isNotEmpty()) cl to txt else null
                            }
                            val altText = StrokeColorAnalyzer.assembleColoredText(
                                fragments = swappedFragments,
                                referenceLineHeight = referenceHeight,
                            ).text
                            if (altText.isNotBlank()) altCandidates.add(altText)
                        }
                    }
                    candidates = altCandidates.take(5).toList()
                } else {
                    val result = recognizer.recognize(
                        strokes = selectedStrokes,
                        language = targetLanguage,
                    )
                    recognizedText = result.text
                    colorSpans = emptyList()
                    candidates = result.candidates
                    downloadedNow = result.downloadedModelNow
                }

                if (recognizedText.isBlank()) {
                    _uiState.update { current ->
                        val preview = current.textPreviewState
                            ?: return@update current.copy(isRecognizingText = false)
                        current.copy(
                            isRecognizingText = false,
                            textPreviewState = preview.copy(
                                isLoading = false,
                                recognizedText = "",
                                colorSpans = emptyList(),
                                candidates = emptyList(),
                                errorMessage = "無法辨識選取的文字，請重新圈選清晰筆跡或點擊「編輯文字」手動輸入。",
                            ),
                        )
                    }
                    return@launch
                }

                val lineCount = recognizedText.lines().count { it.isNotBlank() }.coerceAtLeast(1)
                val refinedFontSize = estimateTextBlockFontSize(
                    selectedStrokes = selectedStrokes,
                    blockHeight = bounds.height.coerceAtLeast(44f),
                    lineCount = lineCount,
                )

                _uiState.update { current ->
                    val preview = current.textPreviewState
                        ?: return@update current.copy(isRecognizingText = false)
                    current.copy(
                        isRecognizingText = false,
                        textPreviewState = preview.copy(
                            isLoading = false,
                            recognizedText = recognizedText,
                            colorSpans = colorSpans,
                            candidates = candidates,
                            estimatedFontSize = refinedFontSize,
                            downloadedModelNow = downloadedNow,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { current ->
                    val preview = current.textPreviewState
                        ?: return@update current.copy(isRecognizingText = false)
                    current.copy(
                        isRecognizingText = false,
                        textPreviewState = preview.copy(
                            isLoading = false,
                            errorMessage = t.message ?: "文字辨識失敗，請稍後再試。",
                        ),
                    )
                }
            }
        }
    }

    fun reRecognizeTextPreviewWithLanguage(language: TextRecognitionLanguage) {
        if (_uiState.value.textPreviewState == null) {
            _uiState.update { it.copy(textRecognitionLanguage = language) }
            return
        }
        convertSelectedStrokesToText(languageOverride = language)
    }

    fun updateTextPreviewContent(updatedText: String) {
        _uiState.update { state ->
            val preview = state.textPreviewState ?: return@update state
            val remappedSpans = StrokeColorAnalyzer.remapSpansOnEdit(
                oldText = preview.recognizedText,
                oldSpans = preview.colorSpans,
                newText = updatedText,
                fallbackColorArgb = preview.resolvedColorArgb,
            )
            state.copy(
                textPreviewState = preview.copy(
                    recognizedText = updatedText,
                    colorSpans = remappedSpans,
                    errorMessage = null,
                ),
            )
        }
    }

    fun confirmTextPreviewReplace() {
        val preview = _uiState.value.textPreviewState ?: return
        val cleanText = preview.recognizedText.trim()
        if (preview.isLoading || cleanText.isEmpty()) return

        cancelTextPreviewInternal()
        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val remainingStrokes = currentSnapshot.strokes.filterIndexed { index, _ ->
            index !in preview.selectedStrokeIndices
        }
        val bounds = preview.targetBounds
        val finalSpans = StrokeColorAnalyzer.remapSpansOnEdit(
            oldText = preview.recognizedText,
            oldSpans = preview.colorSpans,
            newText = cleanText,
            fallbackColorArgb = preview.resolvedColorArgb,
        )
        val maxWidth = (DocumentLayout.PAGE_WIDTH_WORLD - bounds.left).coerceAtLeast(64f)
        val newTextBlocks = TextUnitSplitter.splitIntoBlocks(
            pageId = preview.pageId,
            text = cleanText,
            originX = bounds.left,
            originY = bounds.top,
            fontSize = preview.estimatedFontSize,
            defaultColorArgb = preview.resolvedColorArgb,
            colorSpans = finalSpans,
            maxWidthWorld = maxWidth,
            idProvider = { UUID.randomUUID().toString() },
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                strokes = remainingStrokes,
                textBlocks = currentSnapshot.textBlocks + newTextBlocks,
            ),
        )
        applyPageSnapshot(preview.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRecognizingText = false,
                textPreviewState = null,
                statusMessage = "已將手寫筆跡替換為文字。",
            )
        }
    }

    fun confirmTextPreviewKeepBoth() {
        val preview = _uiState.value.textPreviewState ?: return
        val cleanText = preview.recognizedText.trim()
        if (preview.isLoading || cleanText.isEmpty()) return

        cancelTextPreviewInternal()
        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val bounds = preview.targetBounds
        val estimatedSize = TextBlockSizeEstimator.estimateWorldSize(
            content = cleanText,
            fontSizeWorld = preview.estimatedFontSize,
            maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - 32f),
        )
        val blockWidth = estimatedSize.widthWorld
        val blockHeight = estimatedSize.heightWorld
        val placementOrigin = MathPreviewPositioning.computeKeepBothBlockOrigin(
            selectionBounds = bounds,
            blockWidth = blockWidth,
            blockHeight = blockHeight,
        )
        val finalSpans = StrokeColorAnalyzer.remapSpansOnEdit(
            oldText = preview.recognizedText,
            oldSpans = preview.colorSpans,
            newText = cleanText,
            fallbackColorArgb = preview.resolvedColorArgb,
        )
        val newTextBlocks = TextUnitSplitter.splitIntoBlocks(
            pageId = preview.pageId,
            text = cleanText,
            originX = placementOrigin.x,
            originY = placementOrigin.y,
            fontSize = preview.estimatedFontSize,
            defaultColorArgb = preview.resolvedColorArgb,
            colorSpans = finalSpans,
            maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - placementOrigin.x).coerceAtLeast(64f),
            idProvider = { UUID.randomUUID().toString() },
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                textBlocks = currentSnapshot.textBlocks + newTextBlocks,
            ),
        )
        applyPageSnapshot(preview.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRecognizingText = false,
                textPreviewState = null,
                statusMessage = "已保留原手寫筆跡，並於旁邊插入文字。",
            )
        }
    }

    fun dismissTextPreview() {
        cancelTextPreviewInternal()
        _uiState.update { state ->
            if (state.textPreviewState == null && !state.isRecognizingText) {
                state
            } else {
                state.copy(
                    isRecognizingText = false,
                    textPreviewState = null,
                )
            }
        }
    }

    // --- Hybrid Mixed Text + Inline Math ("T+Σ") Recognition ---

    fun convertSelectedStrokesToMixed() {
        commitSelectionStyleEdit()
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selectedIndices = state.selectedStrokeIndices
        val bounds = state.selectionBoundsLocal ?: return
        if (selectedIndices.isEmpty() || state.isRecognizingAny) return

        val history = getOrCreateHistory(pageId)
        val currentSnapshot = history.currentState
        val selectedStrokes = selectedIndices.sorted().mapNotNull { currentSnapshot.strokes.getOrNull(it) }
        if (selectedStrokes.isEmpty()) return

        val targetLanguage = state.textRecognitionLanguage
        val colorAnalysis = StrokeColorAnalyzer.analyzeStrokes(selectedStrokes)
        val resolvedColor = colorAnalysis.dominantColorArgb
        val initialFontSize = estimateTextBlockFontSize(
            selectedStrokes = selectedStrokes,
            blockHeight = bounds.height.coerceAtLeast(48f),
            lineCount = 1,
        )

        cancelConversionPreviewsInternal()
        val initialPreview = MixedPreviewState(
            pageId = pageId,
            selectedStrokeIndices = selectedIndices,
            targetBounds = bounds,
            resolvedColorArgb = resolvedColor,
            detectedColors = colorAnalysis.detectedColors,
            colorSpans = emptyList(),
            estimatedFontSize = initialFontSize,
            isLoading = true,
            language = targetLanguage,
        )
        _uiState.update {
            it.copy(
                isRecognizingMixed = true,
                mixedPreviewState = initialPreview,
                isRecognizingMath = false,
                mathPreviewState = null,
                isRecognizingText = false,
                textPreviewState = null,
            )
        }

        mixedPreviewJob = viewModelScope.launch {
            try {
                val clusters = withContext(Dispatchers.Default) {
                    MixedContentSegmenter.segmentAndClassify(selectedStrokes)
                }
                if (clusters.isEmpty()) {
                    _uiState.update { current ->
                        val preview = current.mixedPreviewState
                            ?: return@update current.copy(isRecognizingMixed = false)
                        current.copy(
                            isRecognizingMixed = false,
                            mixedPreviewState = preview.copy(
                                isLoading = false,
                                errorMessage = "無法分段辨識選取的筆跡，請重新圈選清晰筆跡。",
                            ),
                        )
                    }
                    return@launch
                }

                // Recognize each horizontal cluster in parallel with the appropriate offline engine
                val recognizedSegments = coroutineScope {
                    clusters.map { cluster ->
                        async {
                            val clusterStrokes = cluster.strokeIndices.mapNotNull {
                                selectedStrokes.getOrNull(it)
                            }
                            val recognized = recognizeSingleMixedCluster(
                                strokes = clusterStrokes,
                                kind = cluster.kind,
                                language = targetLanguage,
                            )
                            MixedSegmentPreview(
                                strokeIndices = cluster.strokeIndices,
                                kind = cluster.kind,
                                recognizedValue = recognized,
                                colorArgb = cluster.colorArgb,
                                lineIndex = cluster.lineIndex,
                                gapBeforeWorld = cluster.gapBeforeWorld,
                            )
                        }
                    }.awaitAll()
                }

                val assembly = MixedContentSegmenter.assembleMixedContent(
                    recognizedSegments.map { seg ->
                        MixedRecognizedPiece(
                            kind = seg.kind,
                            value = seg.recognizedValue,
                            colorArgb = seg.colorArgb,
                            lineIndex = seg.lineIndex,
                            gapBeforeWorld = seg.gapBeforeWorld,
                        )
                    },
                )

                if (assembly.content.isBlank()) {
                    _uiState.update { current ->
                        val preview = current.mixedPreviewState
                            ?: return@update current.copy(isRecognizingMixed = false)
                        current.copy(
                            isRecognizingMixed = false,
                            mixedPreviewState = preview.copy(
                                isLoading = false,
                                content = "",
                                segments = recognizedSegments,
                                errorMessage = "無法辨識混合內容，請重新圈選清晰筆跡或點擊「編輯語法」手動輸入。",
                            ),
                        )
                    }
                    return@launch
                }

                val lineCount = assembly.content.lines().count { it.isNotBlank() }.coerceAtLeast(1)
                val refinedFontSize = estimateTextBlockFontSize(
                    selectedStrokes = selectedStrokes,
                    blockHeight = bounds.height.coerceAtLeast(48f),
                    lineCount = lineCount,
                )
                val finalSpans = if (colorAnalysis.isMultiColor) assembly.colorSpans else emptyList()

                _uiState.update { current ->
                    val preview = current.mixedPreviewState
                        ?: return@update current.copy(isRecognizingMixed = false)
                    current.copy(
                        isRecognizingMixed = false,
                        mixedPreviewState = preview.copy(
                            isLoading = false,
                            content = assembly.content,
                            segments = recognizedSegments,
                            colorSpans = finalSpans,
                            estimatedFontSize = refinedFontSize,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e("EditorViewModel", "Mixed OCR conversion failed", t)
                _uiState.update { current ->
                    val preview = current.mixedPreviewState
                        ?: return@update current.copy(isRecognizingMixed = false)
                    current.copy(
                        isRecognizingMixed = false,
                        mixedPreviewState = preview.copy(
                            isLoading = false,
                            errorMessage = t.message ?: "混合內容辨識失敗，請稍後再試。",
                        ),
                    )
                }
            }
        }
    }

    /**
     * Flips segment [segmentIndex] between [MixedSegmentKind.TEXT] and [MixedSegmentKind.MATH]
     * inside the active [MixedPreviewState] and immediately re-recognizes just that segment.
     */
    fun toggleMixedSegmentKind(segmentIndex: Int) {
        val preview = _uiState.value.mixedPreviewState ?: return
        if (preview.isLoading || segmentIndex !in preview.segments.indices) return
        val targetSegment = preview.segments[segmentIndex]
        if (targetSegment.isReRecognizing) return

        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val selectedStrokes = preview.selectedStrokeIndices.sorted().mapNotNull {
            currentSnapshot.strokes.getOrNull(it)
        }
        val clusterStrokes = targetSegment.strokeIndices.mapNotNull { selectedStrokes.getOrNull(it) }
        if (clusterStrokes.isEmpty()) return

        val nextKind = if (targetSegment.kind == MixedSegmentKind.MATH) {
            MixedSegmentKind.TEXT
        } else {
            MixedSegmentKind.MATH
        }

        _uiState.update { state ->
            val active = state.mixedPreviewState ?: return@update state
            val updatedSegments = active.segments.mapIndexed { idx, seg ->
                if (idx == segmentIndex) seg.copy(kind = nextKind, isReRecognizing = true) else seg
            }
            state.copy(mixedPreviewState = active.copy(segments = updatedSegments, errorMessage = null))
        }

        viewModelScope.launch {
            try {
                val reRecognized = recognizeSingleMixedCluster(
                    strokes = clusterStrokes,
                    kind = nextKind,
                    language = preview.language,
                )
                _uiState.update { state ->
                    val active = state.mixedPreviewState ?: return@update state
                    if (segmentIndex !in active.segments.indices) return@update state
                    val updatedSegments = active.segments.mapIndexed { idx, seg ->
                        if (idx == segmentIndex) {
                            seg.copy(
                                kind = nextKind,
                                recognizedValue = reRecognized,
                                isReRecognizing = false,
                            )
                        } else {
                            seg
                        }
                    }
                    val assembly = MixedContentSegmenter.assembleMixedContent(
                        updatedSegments.map { seg ->
                            MixedRecognizedPiece(
                                kind = seg.kind,
                                value = seg.recognizedValue,
                                colorArgb = seg.colorArgb,
                                lineIndex = seg.lineIndex,
                                gapBeforeWorld = seg.gapBeforeWorld,
                            )
                        },
                    )
                    val spans = if (active.detectedColors.size > 1) assembly.colorSpans else emptyList()
                    state.copy(
                        mixedPreviewState = active.copy(
                            segments = updatedSegments,
                            content = assembly.content,
                            colorSpans = spans,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update { state ->
                    val active = state.mixedPreviewState ?: return@update state
                    val restored = active.segments.mapIndexed { idx, seg ->
                        if (idx == segmentIndex) seg.copy(isReRecognizing = false) else seg
                    }
                    state.copy(
                        mixedPreviewState = active.copy(
                            segments = restored,
                            errorMessage = t.message ?: "重新辨識分段失敗。",
                        ),
                    )
                }
            }
        }
    }

    fun updateMixedPreviewContent(updatedContent: String) {
        _uiState.update { state ->
            val preview = state.mixedPreviewState ?: return@update state
            val remappedSpans = if (preview.colorSpans.isEmpty()) {
                emptyList()
            } else {
                StrokeColorAnalyzer.remapSpansOnEdit(
                    oldText = preview.content,
                    oldSpans = preview.colorSpans,
                    newText = updatedContent,
                    fallbackColorArgb = preview.resolvedColorArgb,
                )
            }
            state.copy(
                mixedPreviewState = preview.copy(
                    content = updatedContent,
                    colorSpans = remappedSpans,
                    errorMessage = null,
                ),
            )
        }
    }

    fun confirmMixedPreviewReplace() {
        val preview = _uiState.value.mixedPreviewState ?: return
        val cleanContent = preview.content.trim()
        if (preview.isLoading || preview.segments.any { it.isReRecognizing } || cleanContent.isEmpty()) return

        cancelMixedPreviewInternal()
        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val remainingStrokes = currentSnapshot.strokes.filterIndexed { index, _ ->
            index !in preview.selectedStrokeIndices
        }
        val bounds = preview.targetBounds
        val finalSpans = if (preview.colorSpans.isEmpty()) {
            emptyList()
        } else {
            StrokeColorAnalyzer.remapSpansOnEdit(
                oldText = preview.content,
                oldSpans = preview.colorSpans,
                newText = cleanContent,
                fallbackColorArgb = preview.resolvedColorArgb,
            )
        }
        val estimatedSize = TextBlockSizeEstimator.estimateWorldSize(
            content = cleanContent,
            fontSizeWorld = preview.estimatedFontSize,
            maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - bounds.left).coerceAtLeast(64f),
        )
        val richBlock = RichTextMathBlock(
            id = UUID.randomUUID().toString(),
            pageId = preview.pageId,
            content = cleanContent,
            x = bounds.left,
            y = bounds.top,
            width = estimatedSize.widthWorld,
            height = estimatedSize.heightWorld,
            fontSize = preview.estimatedFontSize,
            colorArgb = preview.resolvedColorArgb,
            colorSpans = finalSpans,
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                strokes = remainingStrokes,
                textBlocks = currentSnapshot.textBlocks + richBlock.toTextBlock(),
            ),
        )
        applyPageSnapshot(preview.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRecognizingMixed = false,
                mixedPreviewState = null,
                statusMessage = "已將手寫筆跡替換為混合文字與公式。",
            )
        }
    }

    fun confirmMixedPreviewKeepBoth() {
        val preview = _uiState.value.mixedPreviewState ?: return
        val cleanContent = preview.content.trim()
        if (preview.isLoading || preview.segments.any { it.isReRecognizing } || cleanContent.isEmpty()) return

        cancelMixedPreviewInternal()
        val history = getOrCreateHistory(preview.pageId)
        val currentSnapshot = history.currentState
        val bounds = preview.targetBounds
        val estimatedSize = TextBlockSizeEstimator.estimateWorldSize(
            content = cleanContent,
            fontSizeWorld = preview.estimatedFontSize,
            maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - 32f),
        )
        val blockWidth = estimatedSize.widthWorld
        val blockHeight = estimatedSize.heightWorld
        val placementOrigin = MathPreviewPositioning.computeKeepBothBlockOrigin(
            selectionBounds = bounds,
            blockWidth = blockWidth,
            blockHeight = blockHeight,
        )
        val finalSpans = if (preview.colorSpans.isEmpty()) {
            emptyList()
        } else {
            StrokeColorAnalyzer.remapSpansOnEdit(
                oldText = preview.content,
                oldSpans = preview.colorSpans,
                newText = cleanContent,
                fallbackColorArgb = preview.resolvedColorArgb,
            )
        }
        val richBlock = RichTextMathBlock(
            id = UUID.randomUUID().toString(),
            pageId = preview.pageId,
            content = cleanContent,
            x = placementOrigin.x,
            y = placementOrigin.y,
            width = blockWidth,
            height = blockHeight,
            fontSize = preview.estimatedFontSize,
            colorArgb = preview.resolvedColorArgb,
            colorSpans = finalSpans,
        )

        val updatedSnapshot = history.commit(
            currentSnapshot.copy(
                textBlocks = currentSnapshot.textBlocks + richBlock.toTextBlock(),
            ),
        )
        applyPageSnapshot(preview.pageId, updatedSnapshot, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                isRecognizingMixed = false,
                mixedPreviewState = null,
                statusMessage = "已保留原手寫筆跡，並於旁邊插入混合文字與公式。",
            )
        }
    }

    fun dismissMixedPreview() {
        cancelMixedPreviewInternal()
        _uiState.update { state ->
            if (state.mixedPreviewState == null && !state.isRecognizingMixed) {
                state
            } else {
                state.copy(
                    isRecognizingMixed = false,
                    mixedPreviewState = null,
                )
            }
        }
    }

    private suspend fun recognizeSingleMixedCluster(
        strokes: List<Stroke>,
        kind: MixedSegmentKind,
        language: TextRecognitionLanguage,
    ): String {
        if (strokes.isEmpty()) return ""
        return when (kind) {
            MixedSegmentKind.MATH -> withContext(Dispatchers.Default) {
                val bitmap = StrokeBitmapRenderer.renderToOcrBitmap(strokes)
                    ?: return@withContext ""
                try {
                    mathRecognizer.recognize(bitmap).latex.trim()
                } finally {
                    bitmap.recycle()
                }
            }
            MixedSegmentKind.TEXT -> {
                val recognizer = textRecognizer ?: return ""
                recognizer.recognize(strokes = strokes, language = language).text.trim()
            }
        }
    }

    private fun estimateTextBlockFontSize(
        selectedStrokes: List<Stroke>,
        blockHeight: Float,
        lineCount: Int,
    ): Float {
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
        return (estimatedLineHeight * 0.72f).coerceIn(26f, 72f)
    }

    // --- TextBlock Interactions ---

    fun moveTextBlock(pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) {
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val movedBlocks = current.textBlocks.map {
            if (it.id == blockId) it.copy(x = newLocalX, y = newLocalY) else it
        }
        val regroupedBlocks = TextBlockGroupManager.regroupAfterMove(
            blocks = movedBlocks,
            movedIds = setOf(blockId),
            newGroupIdProvider = { UUID.randomUUID().toString() },
        )
        val updated = history.commit(current.copy(textBlocks = regroupedBlocks))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)

        // If this moved block is now part of a merged group (2+ blocks), immediately show the
        // unified group selection box so the user clearly sees the whole block is now linked.
        val groupMembers = TextBlockGroupManager.getGroupMembers(regroupedBlocks, blockId)
        val activeRef = _uiState.value.selectedBlock
        if (groupMembers.size >= 2 && activeRef?.pageId == pageId && activeRef.blockId == blockId) {
            val memberIds = groupMembers.map { it.id }.toSet()
            val unionBounds = LassoSelectionManager.computeCombinedUnionBounds(
                strokes = updated.strokes,
                selectedStrokeIndices = emptySet(),
                mathBlocks = updated.mathBlocks,
                selectedMathBlockIds = emptySet(),
                textBlocks = updated.textBlocks,
                selectedTextBlockIds = memberIds,
            )
            if (unionBounds != null) {
                _uiState.update { state ->
                    state.copy(
                        selectionPageId = pageId,
                        selectedStrokeIndices = emptySet(),
                        selectedMathBlockIds = emptySet(),
                        selectedTextBlockIds = memberIds,
                        selectionBoundsLocal = unionBounds,
                        selectedBlock = null,
                    )
                }
            }
        }
    }

    /**
     * Synchronizes a [TextBlock]'s stored world-coordinate width/height to its actual Compose-measured
     * rendered content bounds without recording an extra undo entry, keeping selection boxes,
     * resize corner handles, hit-testing, and saved thumbnails tightly fitted to the content.
     */
    fun syncTextBlockMeasuredSize(
        pageId: String,
        blockId: String,
        measuredWidthLocal: Float,
        measuredHeightLocal: Float,
    ) {
        val history = historiesByPageId[pageId] ?: return
        val current = history.currentState
        val existing = current.textBlocks.firstOrNull { it.id == blockId } ?: return
        val clampedW = measuredWidthLocal.coerceIn(24f, DocumentLayout.PAGE_WIDTH_WORLD)
        val clampedH = measuredHeightLocal.coerceIn(20f, DocumentLayout.PAGE_HEIGHT_WORLD)
        if (kotlin.math.abs(clampedW - existing.width) <= MEASURED_SIZE_SYNC_EPSILON_WORLD &&
            kotlin.math.abs(clampedH - existing.height) <= MEASURED_SIZE_SYNC_EPSILON_WORLD
        ) {
            return
        }

        val updatedBlocks = current.textBlocks.map { block ->
            if (block.id == blockId) {
                block.copy(width = clampedW, height = clampedH)
            } else {
                block
            }
        }
        val updated = history.updateTransient(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)

        // If this block is currently part of an active lasso selection, refresh the dashed selection bounds
        val state = _uiState.value
        if (state.selectionPageId == pageId && blockId in state.selectedTextBlockIds) {
            val refreshedBounds = LassoSelectionManager.computeCombinedUnionBounds(
                strokes = updated.strokes,
                selectedStrokeIndices = state.selectedStrokeIndices,
                mathBlocks = updated.mathBlocks,
                selectedMathBlockIds = state.selectedMathBlockIds,
                textBlocks = updated.textBlocks,
                selectedTextBlockIds = state.selectedTextBlockIds,
            )
            if (refreshedBounds != null) {
                _uiState.update { it.copy(selectionBoundsLocal = refreshedBounds) }
            }
        }
    }

    // --- MathBlock Interactions ---

    fun moveMathBlock(pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) {
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.map {
            if (it.id == blockId) it.copy(x = newLocalX, y = newLocalY) else it
        }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)
    }

    // --- Unified Block Selection & Actions (Cut / Copy / Paste / Duplicate / Edit / Style / Delete) ---

    fun selectMathBlock(pageId: String, blockId: String) {
        val exists = _uiState.value.mathBlocksByPageId[pageId]?.any { it.id == blockId } == true
        if (!exists) return
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        _uiState.update { state ->
            state.copy(
                selectionPageId = null,
                selectedStrokeIndices = emptySet(),
                selectionBoundsLocal = null,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                selectedBlock = SelectedBlockRef(
                    pageId = pageId,
                    blockId = blockId,
                    kind = SelectedBlockKind.MATH,
                ),
                selectedElement = null,
            )
        }
    }

    fun selectTextBlock(pageId: String, blockId: String) {
        val pageBlocks = _uiState.value.textBlocksByPageId[pageId].orEmpty()
        if (pageBlocks.none { it.id == blockId }) return
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()

        val groupMembers = TextBlockGroupManager.getGroupMembers(pageBlocks, blockId)
        if (groupMembers.size >= 2) {
            val memberIds = groupMembers.map { it.id }.toSet()
            val pageStrokes = _uiState.value.strokesByPageId[pageId].orEmpty()
            val pageMaths = _uiState.value.mathBlocksByPageId[pageId].orEmpty()
            val unionBounds = LassoSelectionManager.computeCombinedUnionBounds(
                strokes = pageStrokes,
                selectedStrokeIndices = emptySet(),
                mathBlocks = pageMaths,
                selectedMathBlockIds = emptySet(),
                textBlocks = pageBlocks,
                selectedTextBlockIds = memberIds,
            )
            _uiState.update { state ->
                state.copy(
                    selectionPageId = pageId,
                    selectedStrokeIndices = emptySet(),
                    selectedMathBlockIds = emptySet(),
                    selectedTextBlockIds = memberIds,
                    selectionBoundsLocal = unionBounds,
                    selectedBlock = null,
                    pasteAnchorPageId = null,
                    pasteAnchorLocal = null,
                )
            }
            return
        }

        _uiState.update { state ->
            state.copy(
                selectionPageId = null,
                selectedStrokeIndices = emptySet(),
                selectedMathBlockIds = emptySet(),
                selectedTextBlockIds = emptySet(),
                selectionBoundsLocal = null,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                selectedBlock = SelectedBlockRef(
                    pageId = pageId,
                    blockId = blockId,
                    kind = SelectedBlockKind.TEXT,
                ),
            )
        }
    }

    fun ungroupSelectedTextBlocks() {
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selectedIds = state.selectedTextBlockIds
        if (selectedIds.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val ungrouped = TextBlockGroupManager.ungroupBlocks(current.textBlocks, selectedIds)
        if (ungrouped === current.textBlocks) return
        val updated = history.commit(current.copy(textBlocks = ungrouped))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = true)
        _uiState.update { it.copy(statusMessage = "已取消群組，可單獨選取各字詞") }
    }

    fun recolorSelectedTextBlocks(colorArgb: Int) {
        val state = _uiState.value
        val pageId = state.selectionPageId ?: return
        val selectedIds = state.selectedTextBlockIds
        if (selectedIds.isEmpty()) return
        val opaque = InkColorPalette.toOpaqueArgb(colorArgb)
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        var changed = false
        val updatedBlocks = current.textBlocks.map { block ->
            if (block.id in selectedIds && (block.color != opaque || block.colorSpans.isNotEmpty())) {
                changed = true
                block.copy(color = opaque, colorSpans = emptyList())
            } else {
                block
            }
        }
        if (!changed) return
        val updated = history.commit(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)
    }

    fun copySelectedBlock(): String? {
        val state = _uiState.value
        val ref = state.selectedBlock ?: return null
        return when (ref.kind) {
            SelectedBlockKind.MATH -> {
                val block = state.selectedMathBlock ?: return null
                BlockClipboardStore.putMath(block = block, sourcePageId = ref.pageId, wasCut = false)
                _uiState.update {
                    it.copy(
                        hasClipboardStrokes = true,
                        pasteAnchorPageId = null,
                        pasteAnchorLocal = null,
                        statusMessage = "已複製公式",
                    )
                }
                block.latex
            }
            SelectedBlockKind.TEXT -> {
                val block = state.selectedTextBlock ?: return null
                BlockClipboardStore.putText(block = block, sourcePageId = ref.pageId, wasCut = false)
                _uiState.update {
                    it.copy(
                        hasClipboardStrokes = true,
                        pasteAnchorPageId = null,
                        pasteAnchorLocal = null,
                        statusMessage = "已複製文字",
                    )
                }
                block.text
            }
        }
    }

    fun cutSelectedBlock(): String? {
        val state = _uiState.value
        val ref = state.selectedBlock ?: return null
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState

        return when (ref.kind) {
            SelectedBlockKind.MATH -> {
                val block = current.mathBlocks.firstOrNull { it.id == ref.blockId } ?: return null
                BlockClipboardStore.putMath(block = block, sourcePageId = ref.pageId, wasCut = true)
                val updated = history.commit(
                    current.copy(mathBlocks = current.mathBlocks.filterNot { it.id == ref.blockId }),
                )
                applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
                _uiState.update {
                    it.copy(
                        selectedBlock = null,
                        hasClipboardStrokes = true,
                        pasteAnchorPageId = null,
                        pasteAnchorLocal = null,
                        statusMessage = "已剪下公式",
                    )
                }
                block.latex
            }
            SelectedBlockKind.TEXT -> {
                val block = current.textBlocks.firstOrNull { it.id == ref.blockId } ?: return null
                BlockClipboardStore.putText(block = block, sourcePageId = ref.pageId, wasCut = true)
                val updated = history.commit(
                    current.copy(textBlocks = current.textBlocks.filterNot { it.id == ref.blockId }),
                )
                applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
                _uiState.update {
                    it.copy(
                        selectedBlock = null,
                        hasClipboardStrokes = true,
                        pasteAnchorPageId = null,
                        pasteAnchorLocal = null,
                        statusMessage = "已剪下文字",
                    )
                }
                block.text
            }
        }
    }

    fun deleteSelectedBlock() {
        val state = _uiState.value
        val ref = state.selectedBlock ?: return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState

        when (ref.kind) {
            SelectedBlockKind.MATH -> {
                if (current.mathBlocks.none { it.id == ref.blockId }) return
                val updated = history.commit(
                    current.copy(mathBlocks = current.mathBlocks.filterNot { it.id == ref.blockId }),
                )
                applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
                _uiState.update {
                    it.copy(selectedBlock = null, statusMessage = "已刪除公式")
                }
            }
            SelectedBlockKind.TEXT -> {
                if (current.textBlocks.none { it.id == ref.blockId }) return
                val updated = history.commit(
                    current.copy(textBlocks = current.textBlocks.filterNot { it.id == ref.blockId }),
                )
                applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
                _uiState.update {
                    it.copy(selectedBlock = null, statusMessage = "已刪除文字")
                }
            }
        }
    }

    fun resizeSelectedBlock(anchorX: Float, anchorY: Float, scale: Float) {
        if (kotlin.math.abs(scale - 1f) < 0.005f) return
        val ref = _uiState.value.selectedBlock ?: return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState

        when (ref.kind) {
            SelectedBlockKind.MATH -> {
                val existing = current.mathBlocks.firstOrNull { it.id == ref.blockId } ?: return
                val newW = (existing.width * scale).coerceIn(48f, DocumentLayout.PAGE_WIDTH_WORLD - 16f)
                val newH = (existing.height * scale).coerceIn(32f, DocumentLayout.PAGE_HEIGHT_WORLD - 16f)
                val newX = (anchorX + (existing.x - anchorX) * scale)
                    .coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - newW).coerceAtLeast(0f))
                val newY = (anchorY + (existing.y - anchorY) * scale)
                    .coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - newH).coerceAtLeast(0f))
                val resized = existing.copy(
                    x = newX,
                    y = newY,
                    width = newW,
                    height = newH,
                    fontSize = (existing.fontSize * scale).coerceIn(24f, 200f),
                )
                val updated = history.commit(
                    current.copy(mathBlocks = current.mathBlocks.map { if (it.id == ref.blockId) resized else it }),
                )
                applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
            }
            SelectedBlockKind.TEXT -> {
                val existing = current.textBlocks.firstOrNull { it.id == ref.blockId } ?: return
                val newW = (existing.width * scale).coerceIn(48f, DocumentLayout.PAGE_WIDTH_WORLD - 16f)
                val newH = (existing.height * scale).coerceIn(28f, DocumentLayout.PAGE_HEIGHT_WORLD - 16f)
                val newX = (anchorX + (existing.x - anchorX) * scale)
                    .coerceIn(0f, (DocumentLayout.PAGE_WIDTH_WORLD - newW).coerceAtLeast(0f))
                val newY = (anchorY + (existing.y - anchorY) * scale)
                    .coerceIn(0f, (DocumentLayout.PAGE_HEIGHT_WORLD - newH).coerceAtLeast(0f))
                val resized = existing.copy(
                    x = newX,
                    y = newY,
                    width = newW,
                    height = newH,
                    fontSize = (existing.fontSize * scale).coerceIn(16f, 180f),
                )
                val updated = history.commit(
                    current.copy(textBlocks = current.textBlocks.map { if (it.id == ref.blockId) resized else it }),
                )
                applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
            }
        }
    }

    fun updateSelectedMathBlock(
        latex: String? = null,
        colorArgb: Int? = null,
        fontSize: Float? = null,
    ) {
        val ref = _uiState.value.selectedBlock ?: return
        if (ref.kind != SelectedBlockKind.MATH) return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState
        val existing = current.mathBlocks.firstOrNull { it.id == ref.blockId } ?: return

        val newLatex = latex?.trim()?.takeIf { it.isNotEmpty() } ?: existing.latex
        val newColor = colorArgb?.let { InkColorPalette.toOpaqueArgb(it) } ?: existing.textColorArgb
        val newFontSize = fontSize?.coerceIn(32f, 140f) ?: existing.fontSize
        val sizeRatio = if (existing.fontSize > 0f) newFontSize / existing.fontSize else 1f
        val updatedBlock = existing.copy(
            latex = newLatex,
            textColorArgb = newColor,
            fontSize = newFontSize,
            width = (existing.width * sizeRatio).coerceIn(64f, DocumentLayout.PAGE_WIDTH_WORLD - 32f),
            height = (existing.height * sizeRatio).coerceIn(40f, DocumentLayout.PAGE_HEIGHT_WORLD - 32f),
        )
        if (updatedBlock == existing) return

        val updatedBlocks = current.mathBlocks.map { if (it.id == ref.blockId) updatedBlock else it }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
    }

    fun updateSelectedTextBlock(
        text: String? = null,
        colorArgb: Int? = null,
        fontSize: Float? = null,
    ) {
        val ref = _uiState.value.selectedBlock ?: return
        if (ref.kind != SelectedBlockKind.TEXT) return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState
        val existing = current.textBlocks.firstOrNull { it.id == ref.blockId } ?: return

        val textChanged = text != null && text.trim() != existing.text
        val colorChanged = colorArgb != null && InkColorPalette.toOpaqueArgb(colorArgb) != existing.color
        val newText = text?.trim()?.takeIf { it.isNotEmpty() } ?: existing.text
        val newColor = colorArgb?.let { InkColorPalette.toOpaqueArgb(it) } ?: existing.color
        val newFontSize = fontSize?.coerceIn(20f, 120f) ?: existing.fontSize
        val sizeNeedsUpdate = textChanged || newFontSize != existing.fontSize
        val estimatedSize = if (sizeNeedsUpdate) {
            TextBlockSizeEstimator.estimateWorldSize(
                content = newText,
                fontSizeWorld = newFontSize,
                maxWidthWorld = (DocumentLayout.PAGE_WIDTH_WORLD - existing.x).coerceAtLeast(64f),
            )
        } else {
            null
        }
        val updatedBlock = existing.copy(
            text = newText,
            color = newColor,
            // Clear stale per-word spans if text or unified color was explicitly updated
            colorSpans = if (textChanged || colorChanged) emptyList() else existing.colorSpans,
            fontSize = newFontSize,
            width = estimatedSize?.widthWorld ?: existing.width,
            height = estimatedSize?.heightWorld ?: existing.height,
        )
        if (updatedBlock == existing) return

        val updatedBlocks = current.textBlocks.map { if (it.id == ref.blockId) updatedBlock else it }
        val updated = history.commit(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
    }

    /**
     * Splits the currently selected multi-character/multi-word [TextBlock] in-place into
     * individual movable units (one per CJK character, one per English word).
     */
    fun splitSelectedTextBlockIntoUnits() {
        val ref = _uiState.value.selectedBlock ?: return
        if (ref.kind != SelectedBlockKind.TEXT) return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState
        val existing = current.textBlocks.firstOrNull { it.id == ref.blockId } ?: return
        val splitUnits = TextUnitSplitter.splitExistingBlock(
            block = existing,
            idProvider = { UUID.randomUUID().toString() },
        )
        if (splitUnits.size < 2) return

        val updatedBlocks = ArrayList<TextBlock>(current.textBlocks.size + splitUnits.size)
        for (block in current.textBlocks) {
            if (block.id == ref.blockId) {
                updatedBlocks.addAll(splitUnits)
            } else {
                updatedBlocks.add(block)
            }
        }
        val updated = history.commit(current.copy(textBlocks = updatedBlocks))
        applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update {
            it.copy(
                selectedBlock = null,
                statusMessage = "已拆分為 ${splitUnits.size} 個可獨立移動的字詞",
            )
        }
    }

    private fun pasteClipboardBlock(
        targetPageId: String? = null,
        targetCenterLocal: WorldPoint? = null,
    ) {
        val payload = BlockClipboardStore.current ?: return
        val state = _uiState.value
        val resolvedPageId = when {
            !targetPageId.isNullOrEmpty() && state.pages.any { it.id == targetPageId } -> targetPageId
            state.selectedBlock != null && state.pages.any { it.id == state.selectedBlock.pageId } -> state.selectedBlock.pageId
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
        val newId = UUID.randomUUID().toString()
        val margin = StrokePastePlacement.PAGE_MARGIN_WORLD

        when (payload) {
            is CopiedBlockPayload.Math -> {
                val src = payload.block
                val maxX = (DocumentLayout.PAGE_WIDTH_WORLD - margin - src.width).coerceAtLeast(margin)
                val maxY = (DocumentLayout.PAGE_HEIGHT_WORLD - margin - src.height).coerceAtLeast(margin)
                val pasted = src.copy(
                    id = newId,
                    pageId = resolvedPageId,
                    x = (src.x + translation.x).coerceIn(margin, maxX),
                    y = (src.y + translation.y).coerceIn(margin, maxY),
                )
                BlockClipboardStore.incrementPasteCount()
                val updated = history.commit(current.copy(mathBlocks = current.mathBlocks + pasted))
                applyPageSnapshot(resolvedPageId, updated, markDirty = true, clearSelection = false)
                _uiState.update {
                    it.copy(
                        selectedBlock = SelectedBlockRef(
                            pageId = resolvedPageId,
                            blockId = newId,
                            kind = SelectedBlockKind.MATH,
                        ),
                        selectionPageId = null,
                        selectedStrokeIndices = emptySet(),
                        selectionBoundsLocal = null,
                        pasteAnchorPageId = null,
                        pasteAnchorLocal = null,
                        statusMessage = "已貼上公式",
                    )
                }
            }
            is CopiedBlockPayload.Text -> {
                val src = payload.block
                val maxX = (DocumentLayout.PAGE_WIDTH_WORLD - margin - src.width).coerceAtLeast(margin)
                val maxY = (DocumentLayout.PAGE_HEIGHT_WORLD - margin - src.height).coerceAtLeast(margin)
                val pasted = src.copy(
                    id = newId,
                    pageId = resolvedPageId,
                    x = (src.x + translation.x).coerceIn(margin, maxX),
                    y = (src.y + translation.y).coerceIn(margin, maxY),
                )
                BlockClipboardStore.incrementPasteCount()
                val updated = history.commit(current.copy(textBlocks = current.textBlocks + pasted))
                applyPageSnapshot(resolvedPageId, updated, markDirty = true, clearSelection = false)
                _uiState.update {
                    it.copy(
                        selectedBlock = SelectedBlockRef(
                            pageId = resolvedPageId,
                            blockId = newId,
                            kind = SelectedBlockKind.TEXT,
                        ),
                        selectionPageId = null,
                        selectedStrokeIndices = emptySet(),
                        selectionBoundsLocal = null,
                        pasteAnchorPageId = null,
                        pasteAnchorLocal = null,
                        statusMessage = "已貼上文字",
                    )
                }
            }
        }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // --- Elements (Stickers / Reusable Math Diagrams & Custom Assets) ---

    fun getCachedElementBitmap(filePath: String?): Bitmap? =
        elementLibraryStorage?.getCachedBitmap(filePath)

    suspend fun loadElementBitmap(filePath: String?): Bitmap? =
        elementLibraryStorage?.loadBitmap(filePath)

    fun insertElementAsset(asset: ElementAsset) {
        val state = _uiState.value
        val page = state.currentPage ?: return
        val pageIndex = state.currentPageIndex
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()

        val centerLocal = computeViewportCenterLocalForPage(
            pageIndex = pageIndex,
            viewport = state.viewport,
        )
        val w = asset.defaultWidth.coerceIn(48f, DocumentLayout.PAGE_WIDTH_WORLD - 40f)
        val h = asset.defaultHeight.coerceIn(48f, DocumentLayout.PAGE_HEIGHT_WORLD - 40f)
        val left = (centerLocal.x - w * 0.5f)
            .coerceIn(16f, (DocumentLayout.PAGE_WIDTH_WORLD - 16f - w).coerceAtLeast(16f))
        val top = (centerLocal.y - h * 0.5f)
            .coerceIn(16f, (DocumentLayout.PAGE_HEIGHT_WORLD - 16f - h).coerceAtLeast(16f))

        val newBlock = ElementBlock(
            id = UUID.randomUUID().toString(),
            assetId = asset.id,
            filePath = asset.filePath,
            presetKey = asset.presetKey,
            x = left,
            y = top,
            width = w,
            height = h,
            rotation = 0f,
        )

        val history = getOrCreateHistory(page.id)
        val current = history.currentState
        val updated = history.commit(current.copy(elementBlocks = current.elementBlocks + newBlock))
        applyPageSnapshot(page.id, updated, markDirty = true, clearSelection = true)
        _uiState.update {
            it.copy(
                selectedElement = SelectedElementRef(pageId = page.id, blockId = newBlock.id),
                selectedBlock = null,
            )
        }
        elementLibraryStorage?.let { store ->
            viewModelScope.launch {
                store.recordRecent(asset.id)
            }
        }
    }

    fun importCustomElementImage(
        uri: Uri,
        collectionId: String = ElementAsset.COLLECTION_CUSTOM,
    ) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            val asset = store.importImageFromUri(uri, collectionId = collectionId)
            if (asset != null) {
                _uiState.update { it.copy(statusMessage = "已加入自訂素材") }
            } else {
                _uiState.update { it.copy(statusMessage = "匯入圖片失敗") }
            }
        }
    }

    fun createElementCollection(name: String, parentId: String? = null) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            val created = store.createCollection(name, parentId = parentId)
            if (created != null) {
                _uiState.update { it.copy(statusMessage = "已新增「${created.name}」分類") }
            }
        }
    }

    fun deleteCustomElementAsset(assetId: String) {
        val store = elementLibraryStorage ?: return
        viewModelScope.launch {
            store.deleteCustomAsset(assetId)
        }
    }

    fun saveSelectedStrokesAsElement() {
        val store = elementLibraryStorage ?: return
        val state = _uiState.value
        val selectedStrokes = state.selectedStrokes
        if (selectedStrokes.isEmpty()) return

        viewModelScope.launch {
            val rendered = withContext(Dispatchers.Default) {
                StrokeBitmapRenderer.renderToTransparentStickerBitmap(selectedStrokes)
            }
            if (rendered == null) {
                _uiState.update { it.copy(statusMessage = "無法產生素材圖片") }
                return@launch
            }
            val aspect = rendered.width.toFloat() / rendered.height.coerceAtLeast(1)
            val asset = store.saveBitmapAsCustomElement(
                bitmap = rendered,
                displayName = "手繪素材",
                preferredAspectRatio = aspect,
            )
            if (asset != null) {
                _uiState.update { it.copy(statusMessage = "已存為自訂素材") }
            } else {
                rendered.recycle()
                _uiState.update { it.copy(statusMessage = "儲存素材失敗") }
            }
        }
    }

    fun selectElementBlock(pageId: String, blockId: String) {
        val exists = _uiState.value.elementBlocksByPageId[pageId]?.any { it.id == blockId } == true
        if (!exists) return
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        _uiState.update { state ->
            state.copy(
                selectionPageId = null,
                selectedStrokeIndices = emptySet(),
                selectedMathBlockIds = emptySet(),
                selectedTextBlockIds = emptySet(),
                selectionBoundsLocal = null,
                selectedBlock = null,
                pasteAnchorPageId = null,
                pasteAnchorLocal = null,
                selectedElement = SelectedElementRef(pageId = pageId, blockId = blockId),
            )
        }
    }

    fun moveElementBlock(pageId: String, blockId: String, newLocalX: Float, newLocalY: Float) {
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        val mutated = ElementStrokeBinder.moveElementAndAttachedStrokes(
            strokes = current.strokes,
            elements = current.elementBlocks,
            elementId = blockId,
            targetLocalX = newLocalX,
            targetLocalY = newLocalY,
        ) ?: return

        val updated = history.commit(
            current.copy(
                strokes = mutated.strokes,
                elementBlocks = mutated.elementBlocks,
            ),
        )
        applyPageSnapshot(pageId, updated, markDirty = true, clearSelection = false)
    }

    fun resizeSelectedElementBlock(anchorX: Float, anchorY: Float, scale: Float) {
        val ref = _uiState.value.selectedElement ?: return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState
        val mutated = ElementStrokeBinder.resizeElementAndAttachedStrokes(
            strokes = current.strokes,
            elements = current.elementBlocks,
            elementId = ref.blockId,
            anchorX = anchorX,
            anchorY = anchorY,
            requestedScale = scale,
        ) ?: return

        val updated = history.commit(
            current.copy(
                strokes = mutated.strokes,
                elementBlocks = mutated.elementBlocks,
            ),
        )
        applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
    }

    fun scaleSelectedElementByFactor(factor: Float) {
        val ref = _uiState.value.selectedElement ?: return
        val existing = _uiState.value.elementBlocksByPageId[ref.pageId]
            ?.firstOrNull { it.id == ref.blockId } ?: return
        val centerX = existing.x + existing.width * 0.5f
        val centerY = existing.y + existing.height * 0.5f
        resizeSelectedElementBlock(anchorX = centerX, anchorY = centerY, scale = factor)
    }

    fun duplicateSelectedElementBlock() {
        val ref = _uiState.value.selectedElement ?: return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState
        val mutated = ElementStrokeBinder.duplicateElementAndAttachedStrokes(
            strokes = current.strokes,
            elements = current.elementBlocks,
            elementId = ref.blockId,
        ) ?: return
        val newId = mutated.targetElementId ?: return

        val updated = history.commit(
            current.copy(
                strokes = mutated.strokes,
                elementBlocks = mutated.elementBlocks,
            ),
        )
        applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update {
            it.copy(
                selectedElement = SelectedElementRef(pageId = ref.pageId, blockId = newId),
                statusMessage = "已複製素材",
            )
        }
    }

    fun deleteSelectedElementBlock() {
        val ref = _uiState.value.selectedElement ?: return
        val history = getOrCreateHistory(ref.pageId)
        val current = history.currentState
        val mutated = ElementStrokeBinder.deleteElementAndAttachedStrokes(
            strokes = current.strokes,
            elements = current.elementBlocks,
            elementId = ref.blockId,
        ) ?: return

        val updated = history.commit(
            current.copy(
                strokes = mutated.strokes,
                elementBlocks = mutated.elementBlocks,
            ),
        )
        applyPageSnapshot(ref.pageId, updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(selectedElement = null) }
    }

    // --- Undo / Redo / Clear Current Page ---

    fun undo() {
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        val pageId = _uiState.value.currentPageId
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val previous = history.undo() ?: return
        applyPageSnapshot(pageId, previous, markDirty = true, clearSelection = true)
    }

    fun redo() {
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        val pageId = _uiState.value.currentPageId
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val next = history.redo() ?: return
        applyPageSnapshot(pageId, next, markDirty = true, clearSelection = true)
    }

    fun clearCurrentPage() {
        commitSelectionStyleEdit()
        commitInlineTextEdit()
        cancelConversionPreviewsInternal()
        val pageId = _uiState.value.currentPageId
        if (pageId.isEmpty()) return
        val history = getOrCreateHistory(pageId)
        val current = history.currentState
        if (current.strokes.isEmpty() && current.mathBlocks.isEmpty() && current.textBlocks.isEmpty() && current.elementBlocks.isEmpty()) return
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
                val elementBlocks = repository.loadPageElementBlocks(page)
                loadedPageIds.add(page.id)
                val snapshot = PageContentSnapshot(
                    strokes = strokes,
                    mathBlocks = mathBlocks,
                    textBlocks = textBlocks,
                    elementBlocks = elementBlocks,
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
                        elementBlocksByPageId = state.elementBlocksByPageId + (page.id to elementBlocks),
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
                    elementBlocks = state.elementBlocksByPageId[pageId].orEmpty(),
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
            val nextSelectedBlock = when {
                clearSelection -> null
                state.selectedBlock?.pageId == pageId -> {
                    val stillExists = when (state.selectedBlock.kind) {
                        SelectedBlockKind.MATH -> snapshot.mathBlocks.any { it.id == state.selectedBlock.blockId }
                        SelectedBlockKind.TEXT -> snapshot.textBlocks.any { it.id == state.selectedBlock.blockId }
                    }
                    if (stillExists) state.selectedBlock else null
                }
                else -> state.selectedBlock
            }
            val nextSelectedElement = when {
                clearSelection -> null
                state.selectedElement?.pageId == pageId -> {
                    val stillExists = snapshot.elementBlocks.any { it.id == state.selectedElement.blockId }
                    if (stillExists) state.selectedElement else null
                }
                else -> state.selectedElement
            }
            state.copy(
                strokesByPageId = state.strokesByPageId + (pageId to snapshot.strokes),
                mathBlocksByPageId = state.mathBlocksByPageId + (pageId to snapshot.mathBlocks),
                textBlocksByPageId = state.textBlocksByPageId + (pageId to snapshot.textBlocks),
                elementBlocksByPageId = state.elementBlocksByPageId + (pageId to snapshot.elementBlocks),
                thumbnailRevisions = if (markDirty) {
                    state.thumbnailRevisions + (pageId to nextRev)
                } else {
                    state.thumbnailRevisions
                },
                selectionPageId = if (clearSelection) null else state.selectionPageId,
                selectedStrokeIndices = if (clearSelection) emptySet() else state.selectedStrokeIndices,
                selectedMathBlockIds = if (clearSelection) emptySet() else state.selectedMathBlockIds,
                selectedTextBlockIds = if (clearSelection) emptySet() else state.selectedTextBlockIds,
                selectionBoundsLocal = if (clearSelection) null else state.selectionBoundsLocal,
                selectedBlock = nextSelectedBlock,
                selectedElement = nextSelectedElement,
                mathPreviewState = if (clearSelection) null else state.mathPreviewState,
                isRecognizingMath = !clearSelection && state.isRecognizingMath,
                textPreviewState = if (clearSelection) null else state.textPreviewState,
                isRecognizingText = !clearSelection && state.isRecognizingText,
                mixedPreviewState = if (clearSelection) null else state.mixedPreviewState,
                isRecognizingMixed = !clearSelection && state.isRecognizingMixed,
                tutorCardState = if (clearSelection) null else state.tutorCardState,
                isRunningTutor = !clearSelection && state.isRunningTutor,
                highlightedPageId = if (clearSelection) null else state.highlightedPageId,
                highlightedWorldBounds = if (clearSelection) null else state.highlightedWorldBounds,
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
        val elementBlocks: List<ElementBlock>,
    )

    fun flushSaveImmediate() {
        commitSelectionStyleEdit()
        commitInlineTextEdit()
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
                elementBlocks = snap.elementBlocks.toList(),
            )
        }
        dirtyPageIds.clear()
        if (toSave.isEmpty()) return

        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }

        persistenceScope.launch {
            try {
                for ([page, strokes, mathBlocks, textBlocks, elementBlocks] in toSave) {
                    repository.savePageContent(
                        page,
                        strokes,
                        mathBlocks,
                        textBlocks,
                        elementBlocks,
                    )
                    if (page.pageIndex == 0) {
                        thumbnailManager?.generateAndSave(
                            notebookId = notebookId,
                            firstPage = page,
                            strokes = strokes,
                            mathBlocks = mathBlocks,
                            textBlocks = textBlocks,
                            elementBlocks = elementBlocks,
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
                elementBlocks = snap.elementBlocks.toList(),
            )
        }
        dirtyPageIds.clear()
        if (toSave.isEmpty()) return

        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        try {
            withContext(NonCancellable) {
                for ([page, strokes, mathBlocks, textBlocks, elementBlocks] in toSave) {
                    repository.savePageContent(
                        page,
                        strokes,
                        mathBlocks,
                        textBlocks,
                        elementBlocks,
                    )
                    if (page.pageIndex == 0) {
                        thumbnailManager?.generateAndSave(
                            notebookId = notebookId,
                            firstPage = page,
                            strokes = strokes,
                            mathBlocks = mathBlocks,
                            textBlocks = textBlocks,
                            elementBlocks = elementBlocks,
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

    private fun scheduleDebouncedAutoSave() {
        debouncedSaveJob?.cancel()
        debouncedSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS.milliseconds)
            persistDirtyPagesSuspend()
        }
    }

    override fun onCleared() {
        flushSaveImmediate()
        thumbnailCache.clear()
    }

    companion object {
        const val AUTO_SAVE_DEBOUNCE_MS = 500L
        const val TUTOR_HIGHLIGHT_DURATION_MS = 1500L

        fun provideFactory(
            notebookId: String,
            initialPageIndex: Int,
            repository: NotebookRepository,
            mathRecognizer: OnnxMathRecognizer,
            persistenceScope: CoroutineScope,
            textRecognizer: HandwrittenTextRecognizer? = null,
            thumbnailManager: NotebookThumbnailManager? = null,
            elementLibraryStorage: ElementLibraryStorage? = null,
            thicknessStore: StrokeThicknessStore = InMemoryStrokeThicknessStore(),
            colorPaletteStore: InkColorPaletteStore = InMemoryInkColorPaletteStore(),
            eraserSettingsStore: EraserSettingsStore = InMemoryEraserSettingsStore(),
            highlighterSettingsStore: HighlighterSettingsStore = InMemoryHighlighterSettingsStore(),
            penSettingsStore: PenSettingsStore = InMemoryPenSettingsStore(),
            laserPointerSettingsStore: LaserPointerSettingsStore = InMemoryLaserPointerSettingsStore(),
            aiTutorClient: AiTutorClient = OfflineMockAiTutorClient(),
            aiTutorSettingsStore: AiTutorSettingsStore = InMemoryAiTutorSettingsStore(),
            onSaveAiTutorBackendUrl: ((String) -> AiTutorClient)? = null,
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
                    elementLibraryStorage = elementLibraryStorage,
                    thicknessStore = thicknessStore,
                    colorPaletteStore = colorPaletteStore,
                    eraserSettingsStore = eraserSettingsStore,
                    highlighterSettingsStore = highlighterSettingsStore,
                    penSettingsStore = penSettingsStore,
                    laserPointerSettingsStore = laserPointerSettingsStore,
                    aiTutorClient = aiTutorClient,
                    aiTutorSettingsStore = aiTutorSettingsStore,
                    onSaveAiTutorBackendUrl = onSaveAiTutorBackendUrl,
                ) as T
        }
    }
}
