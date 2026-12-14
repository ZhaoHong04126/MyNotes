package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.StrokeEraser
import com.example.mynotes.engine.ink.StrokeWidthPreset
import com.example.mynotes.engine.ink.UndoRedoManager
import com.example.mynotes.engine.ink.WorldPoint
import com.example.mynotes.engine.ocr.OnnxMathRecognizer
import com.example.mynotes.engine.ocr.StrokeBitmapRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Multi-page Editor ViewModel managing strokes, MathBlocks, unified Undo/Redo history,
 * Lasso selection & translation, offline ONNX Math-to-LaTeX recognition, and atomic auto-save.
 */
class EditorViewModel(
    private val notebookId: String,
    private val initialPageIndex: Int,
    private val repository: NotebookRepository,
    private val mathRecognizer: OnnxMathRecognizer,
    private val persistenceScope: CoroutineScope,
) : ViewModel() {

    private val history = UndoRedoManager(initialState = PageContentSnapshot())
    private var preEraseSnapshot: PageContentSnapshot? = null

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
        _uiState.update { state ->
            val clearSel = tool != ToolType.LASSO
            state.copy(
                selectedTool = tool,
                selectedStrokeIndices = if (clearSel) emptySet() else state.selectedStrokeIndices,
                selectionBoundsWorld = if (clearSel) null else state.selectionBoundsWorld,
            )
        }
    }

    fun selectColor(color: InkColorPreset) {
        _uiState.update { state ->
            val nextTool = if (state.selectedTool == ToolType.ERASER || state.selectedTool == ToolType.LASSO) {
                ToolType.PEN
            } else {
                state.selectedTool
            }
            state.copy(
                selectedColor = color,
                selectedTool = nextTool,
                selectedStrokeIndices = emptySet(),
                selectionBoundsWorld = null,
            )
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
        val current = history.currentState
        val updated = history.commit(current.copy(strokes = current.strokes + newlyFinished))
        syncHistoryState(updated, markDirty = true, clearSelection = true)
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
            strokes = current.strokes,
            startX = startX,
            startY = startY,
            endX = endX,
            endY = endY,
            eraserRadiusWorld = radiusWorld,
        )
        if (remaining !== current.strokes) {
            val transient = current.copy(strokes = remaining)
            history.updateTransient(transient)
            _uiState.update {
                it.copy(
                    strokes = remaining,
                    selectedStrokeIndices = emptySet(),
                    selectionBoundsWorld = null,
                    saveStatus = SaveStatus.UNSAVED,
                )
            }
        }
    }

    fun onEraseDragEnded() {
        val snapshot = preEraseSnapshot ?: return
        preEraseSnapshot = null
        val changed = snapshot != history.currentState
        val finalContent = history.commitFromSnapshot(snapshot, history.currentState)
        syncHistoryState(finalContent, markDirty = changed, clearSelection = true)
    }

    // --- Lasso Selection Actions ---

    fun onLassoCompleted(polygonWorld: List<WorldPoint>) {
        val currentStrokes = history.currentState.strokes
        val selected = LassoSelectionManager.findSelectedStrokeIndices(currentStrokes, polygonWorld)
        val bounds = LassoSelectionManager.computeUnionBounds(currentStrokes, selected)
        _uiState.update {
            it.copy(
                selectedStrokeIndices = selected,
                selectionBoundsWorld = bounds,
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            if (it.selectedStrokeIndices.isEmpty() && it.selectionBoundsWorld == null) {
                it
            } else {
                it.copy(selectedStrokeIndices = emptySet(), selectionBoundsWorld = null)
            }
        }
    }

    fun moveSelectedStrokes(dxWorld: Float, dyWorld: Float) {
        val selected = _uiState.value.selectedStrokeIndices
        if (selected.isEmpty()) return

        val current = history.currentState
        val translatedStrokes = LassoSelectionManager.translateSelectedStrokes(
            strokes = current.strokes,
            selectedIndices = selected,
            dx = dxWorld,
            dy = dyWorld,
        )
        val updatedBounds = LassoSelectionManager.computeUnionBounds(translatedStrokes, selected)
        val updated = history.commit(current.copy(strokes = translatedStrokes))
        syncHistoryState(updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(selectionBoundsWorld = updatedBounds) }
    }

    fun deleteSelectedStrokes() {
        val selected = _uiState.value.selectedStrokeIndices
        if (selected.isEmpty()) return

        val current = history.currentState
        val remaining = current.strokes.filterIndexed { index, _ -> index !in selected }
        val updated = history.commit(current.copy(strokes = remaining))
        syncHistoryState(updated, markDirty = true, clearSelection = true)
    }

    /**
     * Executes the offline Lasso -> Bitmap -> Pix2Text ONNX -> JLatexMath pipeline:
     * 1. Renders selected strokes as high-contrast black-on-white bitmap with 24px padding
     * 2. Runs offline ONNX encoder + autoregressive decoder via [OnnxMathRecognizer]
     * 3. Replaces selected strokes with a [MathBlock] in a single undoable history commit
     */
    fun convertSelectedStrokesToMath() {
        val state = _uiState.value
        val page = activePage ?: return
        val selectedIndices = state.selectedStrokeIndices
        val bounds = state.selectionBoundsWorld ?: return
        if (selectedIndices.isEmpty() || state.isRecognizingMath) return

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
                    pageId = page.id,
                    latex = result.latex,
                    x = bounds.left,
                    y = bounds.top,
                    width = blockWidth,
                    height = blockHeight,
                    fontSize = (blockHeight * 0.72f).coerceIn(48f, 96f),
                )

                val updatedSnapshot = history.commit(
                    PageContentSnapshot(
                        strokes = remainingStrokes,
                        mathBlocks = currentSnapshot.mathBlocks + newMathBlock,
                    ),
                )
                syncHistoryState(updatedSnapshot, markDirty = true, clearSelection = true)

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

    // --- MathBlock Interactions ---

    fun openMathBlockEditor(block: MathBlock) {
        _uiState.update { it.copy(editingMathBlock = block) }
    }

    fun dismissMathBlockEditor() {
        _uiState.update { it.copy(editingMathBlock = null) }
    }

    fun updateMathBlockLatex(blockId: String, updatedLatex: String) {
        val clean = updatedLatex.trim()
        if (clean.isEmpty()) return
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.map { block ->
            if (block.id == blockId) block.copy(latex = clean) else block
        }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        syncHistoryState(updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(editingMathBlock = null) }
    }

    fun moveMathBlock(blockId: String, newWorldX: Float, newWorldY: Float) {
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.map { block ->
            if (block.id == blockId) block.copy(x = newWorldX, y = newWorldY) else block
        }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        syncHistoryState(updated, markDirty = true, clearSelection = false)
    }

    fun deleteMathBlock(blockId: String) {
        val current = history.currentState
        val updatedBlocks = current.mathBlocks.filterNot { it.id == blockId }
        val updated = history.commit(current.copy(mathBlocks = updatedBlocks))
        syncHistoryState(updated, markDirty = true, clearSelection = false)
        _uiState.update { it.copy(editingMathBlock = null) }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    // --- Undo / Redo / Clear ---

    fun undo() {
        val previous = history.undo() ?: return
        syncHistoryState(previous, markDirty = true, clearSelection = true)
    }

    fun redo() {
        val next = history.redo() ?: return
        syncHistoryState(next, markDirty = true, clearSelection = true)
    }

    fun clearPage() {
        val current = history.currentState
        if (current.strokes.isEmpty() && current.mathBlocks.isEmpty()) return
        val cleared = history.commit(PageContentSnapshot())
        syncHistoryState(cleared, markDirty = true, clearSelection = true)
    }

    // --- Page & Template Management ---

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
            debouncedSaveJob?.cancel()
            persistActivePageSuspend()
            val newPage = repository.addPage(notebookId, template = activePage?.templateType)
            loadPageInternal(newPage, resetTransform = true)
        }
    }

    private fun switchToPage(targetPage: NotePage) {
        if (targetPage.id == activePage?.id) return
        viewModelScope.launch {
            debouncedSaveJob?.cancel()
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
                mathBlocks = emptyList(),
                selectedStrokeIndices = emptySet(),
                selectionBoundsWorld = null,
                editingMathBlock = null,
                canUndo = false,
                canRedo = false,
                saveStatus = SaveStatus.SAVED,
                zoomScale = if (resetTransform) 1f else it.zoomScale,
                panOffset = if (resetTransform) Offset.Zero else it.panOffset,
            )
        }

        val loadedStrokes = repository.loadPageStrokes(targetPage)
        val loadedMathBlocks = repository.loadPageMathBlocks(targetPage)
        val loadedSnapshot = PageContentSnapshot(
            strokes = loadedStrokes,
            mathBlocks = loadedMathBlocks,
        )

        activePage = targetPage
        history.reset(loadedSnapshot)

        _uiState.update {
            it.copy(
                currentPageId = targetPage.id,
                currentPageIndex = targetPage.pageIndex,
                totalPages = pages.size.coerceAtLeast(targetPage.pageIndex + 1),
                currentTemplate = targetPage.templateType,
                isLoadingPage = false,
                strokes = loadedStrokes,
                mathBlocks = loadedMathBlocks,
                canUndo = false,
                canRedo = false,
                saveStatus = SaveStatus.SAVED,
            )
        }
    }

    fun flushSaveImmediate() {
        debouncedSaveJob?.cancel()
        val page = activePage ?: return
        if (!hasUnsavedChanges) return

        val snapshot = history.currentState
        val strokesCopy = snapshot.strokes.toList()
        val mathBlocksCopy = snapshot.mathBlocks.toList()
        hasUnsavedChanges = false
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }

        persistenceScope.launch {
            try {
                repository.savePageContent(page, strokesCopy, mathBlocksCopy)
                if (activePage?.id == page.id && !hasUnsavedChanges) {
                    _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
                }
            } catch (t: Throwable) {
                if (activePage?.id == page.id) {
                    hasUnsavedChanges = true
                    _uiState.update {
                        it.copy(
                            saveStatus = SaveStatus.UNSAVED,
                            statusMessage = "Auto-save failed: ${t.message ?: "I/O error"}",
                        )
                    }
                }
            }
        }
    }

    private suspend fun persistActivePageSuspend() {
        val page = activePage ?: return
        if (!hasUnsavedChanges) return

        val snapshot = history.currentState
        val strokesCopy = snapshot.strokes.toList()
        val mathBlocksCopy = snapshot.mathBlocks.toList()
        hasUnsavedChanges = false
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }

        try {
            withContext(kotlinx.coroutines.NonCancellable) {
                repository.savePageContent(page, strokesCopy, mathBlocksCopy)
            }
            if (activePage?.id == page.id && !hasUnsavedChanges) {
                _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
            }
        } catch (t: Throwable) {
            if (activePage?.id == page.id) {
                hasUnsavedChanges = true
                _uiState.update {
                    it.copy(
                        saveStatus = SaveStatus.UNSAVED,
                        statusMessage = "Auto-save failed: ${t.message ?: "I/O error"}",
                    )
                }
            }
        }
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

    private fun syncHistoryState(
        snapshot: PageContentSnapshot,
        markDirty: Boolean,
        clearSelection: Boolean,
    ) {
        if (markDirty) {
            hasUnsavedChanges = true
        }
        _uiState.update {
            it.copy(
                strokes = snapshot.strokes,
                mathBlocks = snapshot.mathBlocks,
                selectedStrokeIndices = if (clearSelection) emptySet() else it.selectedStrokeIndices,
                selectionBoundsWorld = if (clearSelection) null else it.selectionBoundsWorld,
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
            mathRecognizer: OnnxMathRecognizer,
            persistenceScope: CoroutineScope,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                EditorViewModel(
                    notebookId = notebookId,
                    initialPageIndex = initialPageIndex,
                    repository = repository,
                    mathRecognizer = mathRecognizer,
                    persistenceScope = persistenceScope,
                ) as T
        }
    }
}
