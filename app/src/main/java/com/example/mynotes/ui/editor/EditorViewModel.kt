package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.StrokeEraser
import com.example.mynotes.engine.ink.StrokeWidthPreset
import com.example.mynotes.engine.ink.UndoRedoManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Multi-page Editor ViewModel managing:
 * - Active page strokes and per-page Undo/Redo history
 * - Debounced (~500ms) and lifecycle/navigation-triggered atomic auto-save to `InkFileStorage`
 * - Page switching, new page creation, and page template switching
 * - Brush/eraser configuration, S Pen side-button state, and 2D zoom/pan transforms
 */
class EditorViewModel(
    private val notebookId: String,
    private val initialPageIndex: Int,
    private val repository: NotebookRepository,
    private val persistenceScope: CoroutineScope,
) : ViewModel() {

    private val history = UndoRedoManager<List<Stroke>>(initialState = emptyList())
    private var preEraseSnapshot: List<Stroke>? = null

    private var pages: List<NotePage> = emptyList()
    private var activePage: NotePage? = null
    private var hasUnsavedChanges: Boolean = false
    private var debouncedSaveJob: Job? = null
    private var initialPageLoaded: Boolean = false

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val notebook = repository.getNotebook(notebookId)
            if (notebook != null) {
                _uiState.update { it.copy(notebookTitle = notebook.title) }
            }
        }

        viewModelScope.launch {
            repository.observePages(notebookId).collect { latestPages ->
                if (latestPages.isEmpty()) return@collect
                pages = latestPages

                if (!initialPageLoaded) {
                    initialPageLoaded = true
                    val targetIndex = initialPageIndex.coerceIn(0, latestPages.lastIndex)
                    loadPageInternal(latestPages[targetIndex], resetTransform = true)
                } else {
                    val currentId = activePage?.id
                    val refreshedCurrent = latestPages.firstOrNull { it.id == currentId }
                    if (refreshedCurrent != null) {
                        activePage = refreshedCurrent
                        _uiState.update {
                            it.copy(
                                currentPageIndex = refreshedCurrent.pageIndex,
                                totalPages = latestPages.size,
                                currentTemplate = refreshedCurrent.templateType,
                            )
                        }
                    } else {
                        val fallbackIndex = _uiState.value.currentPageIndex.coerceIn(0, latestPages.lastIndex)
                        loadPageInternal(latestPages[fallbackIndex], resetTransform = true)
                    }
                }
            }
        }
    }

    fun selectTool(tool: ToolType) {
        if (tool == ToolType.LASSO) return // Lasso is implemented in Phase 4
        _uiState.update { it.copy(selectedTool = tool) }
    }

    fun selectColor(color: InkColorPreset) {
        _uiState.update { state ->
            val nextTool = if (state.selectedTool == ToolType.ERASER) ToolType.PEN else state.selectedTool
            state.copy(selectedColor = color, selectedTool = nextTool)
        }
    }

    fun selectWidth(width: StrokeWidthPreset) {
        _uiState.update { it.copy(selectedWidth = width) }
    }

    fun onTempEraserChanged(active: Boolean) {
        _uiState.update { state ->
            if (state.isTempEraserActive == active) state else state.copy(isTempEraserActive = active)
        }
    }

    fun onStrokesFinished(newlyFinished: List<Stroke>) {
        if (newlyFinished.isEmpty() || activePage == null) return
        val updated = history.commit(history.currentState + newlyFinished)
        syncHistoryState(updated, markDirty = true)
    }

    fun onEraseDragStarted() {
        preEraseSnapshot = history.currentState
    }

    fun onEraseSegment(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        radiusWorld: Float,
    ) {
        val current = history.currentState
        val remaining = StrokeEraser.eraseIntersectingStrokes(
            strokes = current,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            eraserRadiusWorld = radiusWorld,
        )
        if (remaining !== current) {
            history.updateTransient(remaining)
            _uiState.update { it.copy(strokes = remaining, saveStatus = SaveStatus.UNSAVED) }
        }
    }

    fun onEraseDragEnded() {
        val snapshot = preEraseSnapshot ?: return
        preEraseSnapshot = null
        val changed = snapshot != history.currentState
        val finalStrokes = history.commitFromSnapshot(snapshot, history.currentState)
        syncHistoryState(finalStrokes, markDirty = changed)
    }

    fun undo() {
        val previous = history.undo() ?: return
        syncHistoryState(previous, markDirty = true)
    }

    fun redo() {
        val next = history.redo() ?: return
        syncHistoryState(next, markDirty = true)
    }

    fun clearPage() {
        if (history.currentState.isEmpty()) return
        val cleared = history.commit(emptyList())
        syncHistoryState(cleared, markDirty = true)
    }

    fun updateCurrentPageTemplate(template: PageTemplate) {
        val page = activePage ?: return
        if (page.templateType == template) return
        viewModelScope.launch {
            repository.updatePageTemplate(page.id, template)
        }
    }

    fun goToPreviousPage() {
        val prevIndex = _uiState.value.currentPageIndex - 1
        if (prevIndex < 0 || prevIndex >= pages.size) return
        switchToPage(pages[prevIndex])
    }

    fun goToNextPage() {
        val nextIndex = _uiState.value.currentPageIndex + 1
        if (nextIndex < 0 || nextIndex >= pages.size) return
        switchToPage(pages[nextIndex])
    }

    fun addNewPage() {
        viewModelScope.launch {
            persistActivePageSuspend()
            val newPage = repository.addPage(notebookId, template = activePage?.templateType)
            loadPageInternal(newPage, resetTransform = true)
        }
    }

    private fun switchToPage(targetPage: NotePage) {
        if (targetPage.id == activePage?.id) return
        viewModelScope.launch {
            persistActivePageSuspend()
            loadPageInternal(targetPage, resetTransform = true)
        }
    }

    private suspend fun loadPageInternal(targetPage: NotePage, resetTransform: Boolean) {
        debouncedSaveJob?.cancel()
        preEraseSnapshot = null
        hasUnsavedChanges = false

        _uiState.update {
            it.copy(
                currentPageId = targetPage.id,
                currentPageIndex = targetPage.pageIndex,
                totalPages = pages.size.coerceAtLeast(targetPage.pageIndex + 1),
                currentTemplate = targetPage.templateType,
                isLoadingPage = true,
                strokes = emptyList(),
                canUndo = false,
                canRedo = false,
                saveStatus = SaveStatus.SAVED,
                zoomScale = if (resetTransform) 1f else it.zoomScale,
                panOffset = if (resetTransform) Offset.Zero else it.panOffset,
            )
        }

        val loadedStrokes = repository.loadPageStrokes(targetPage)
        activePage = targetPage
        history.reset(loadedStrokes)

        _uiState.update {
            it.copy(
                currentPageId = targetPage.id,
                currentPageIndex = targetPage.pageIndex,
                totalPages = pages.size.coerceAtLeast(targetPage.pageIndex + 1),
                currentTemplate = targetPage.templateType,
                isLoadingPage = false,
                strokes = loadedStrokes,
                canUndo = false,
                canRedo = false,
                saveStatus = SaveStatus.SAVED,
            )
        }
    }

    /**
     * Immediately flushes any pending strokes on an application-level scope so lifecycle pause,
     * back navigation, or ViewModel destruction never loses edits.
     */
    fun flushSaveImmediate() {
        debouncedSaveJob?.cancel()
        val page = activePage ?: return
        if (!hasUnsavedChanges) return

        val strokesSnapshot = history.currentState.toList()
        hasUnsavedChanges = false
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }

        persistenceScope.launch {
            repository.savePageStrokes(page, strokesSnapshot)
            if (activePage?.id == page.id && !hasUnsavedChanges) {
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            }
        }
    }

    private suspend fun persistActivePageSuspend() {
        debouncedSaveJob?.cancel()
        val page = activePage ?: return
        if (!hasUnsavedChanges) return

        val strokesSnapshot = history.currentState.toList()
        hasUnsavedChanges = false
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
        repository.savePageStrokes(page, strokesSnapshot)
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
    }

    private fun scheduleDebouncedAutoSave() {
        debouncedSaveJob?.cancel()
        debouncedSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            persistActivePageSuspend()
        }
    }

    fun onTransformGesture(centroid: Offset, pan: Offset, zoom: Float) {
        _uiState.update { state ->
            val oldScale = state.zoomScale
            val newScale = (oldScale * zoom).coerceIn(EditorUiState.MIN_ZOOM, EditorUiState.MAX_ZOOM)
            val scaleRatio = newScale / oldScale
            val newOffset = if (centroid != Offset.Zero) {
                Offset(
                    x = centroid.x - (centroid.x - state.panOffset.x) * scaleRatio + pan.x,
                    y = centroid.y - (centroid.y - state.panOffset.y) * scaleRatio + pan.y,
                )
            } else {
                state.panOffset + pan
            }
            state.copy(
                zoomScale = newScale,
                panOffset = newOffset,
            )
        }
    }

    fun resetZoom() {
        _uiState.update {
            it.copy(
                zoomScale = 1f,
                panOffset = Offset.Zero,
            )
        }
    }

    override fun onCleared() {
        flushSaveImmediate()
        super.onCleared()
    }

    private fun syncHistoryState(strokes: List<Stroke>, markDirty: Boolean) {
        if (markDirty) {
            hasUnsavedChanges = true
        }
        _uiState.update {
            it.copy(
                strokes = strokes,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                saveStatus = if (markDirty) SaveStatus.UNSAVED else it.saveStatus,
            )
        }
        if (markDirty) {
            scheduleDebouncedAutoSave()
        }
    }

    companion object {
        const val AUTO_SAVE_DEBOUNCE_MS = 500L

        fun provideFactory(
            notebookId: String,
            initialPageIndex: Int,
            repository: NotebookRepository,
            persistenceScope: CoroutineScope,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                EditorViewModel(
                    notebookId = notebookId,
                    initialPageIndex = initialPageIndex,
                    repository = repository,
                    persistenceScope = persistenceScope,
                ) as T
        }
    }
}
