package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.strokes.Stroke
import androidx.lifecycle.ViewModel
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.StrokeEraser
import com.example.mynotes.engine.ink.StrokeWidthPreset
import com.example.mynotes.engine.ink.UndoRedoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * ViewModel owning committed strokes, per-page Undo/Redo history, active brush/eraser configuration,
 * temporary S Pen side-button eraser state, and 2D zoom/pan transform state.
 */
class EditorViewModel : ViewModel() {
    private val history = UndoRedoManager<List<Stroke>>(initialState = emptyList())
    private var preEraseSnapshot: List<Stroke>? = null

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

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
        if (newlyFinished.isEmpty()) return
        val updated = history.commit(history.currentState + newlyFinished)
        syncHistoryState(updated)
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
            _uiState.update { it.copy(strokes = remaining) }
        }
    }

    fun onEraseDragEnded() {
        val snapshot = preEraseSnapshot ?: return
        preEraseSnapshot = null
        val finalStrokes = history.commitFromSnapshot(snapshot, history.currentState)
        syncHistoryState(finalStrokes)
    }

    fun undo() {
        val previous = history.undo() ?: return
        syncHistoryState(previous)
    }

    fun redo() {
        val next = history.redo() ?: return
        syncHistoryState(next)
    }

    fun clearPage() {
        if (history.currentState.isEmpty()) return
        val cleared = history.commit(emptyList())
        syncHistoryState(cleared)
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

    private fun syncHistoryState(strokes: List<Stroke>) {
        _uiState.update {
            it.copy(
                strokes = strokes,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
            )
        }
    }
}
