package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.StrokeWidthPreset
import com.example.mynotes.engine.ink.WorldBounds

enum class SaveStatus {
    SAVED,
    SAVING,
    UNSAVED,
}

/**
 * Unified immutable snapshot stored in per-page [com.example.mynotes.engine.ink.UndoRedoManager]
 * so converting handwritten strokes to a [MathBlock] can be cleanly undone back to handwriting.
 */
data class PageContentSnapshot(
    val strokes: List<Stroke> = emptyList(),
    val mathBlocks: List<MathBlock> = emptyList(),
)

/**
 * Immutable UI state for the multi-page offline note editor canvas, Lasso selection,
 * offline Math OCR, and floating toolbars.
 */
data class EditorUiState(
    val notebookTitle: String = "",
    val currentPageId: String = "",
    val currentPageIndex: Int = 0,
    val totalPages: Int = 1,
    val currentTemplate: PageTemplate = PageTemplate.BLANK,
    val isLoadingPage: Boolean = true,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
    val strokes: List<Stroke> = emptyList(),
    val mathBlocks: List<MathBlock> = emptyList(),
    val selectedStrokeIndices: Set<Int> = emptySet(),
    val selectionBoundsWorld: WorldBounds? = null,
    val isRecognizingMath: Boolean = false,
    val editingMathBlock: MathBlock? = null,
    val statusMessage: String? = null,
    val selectedTool: ToolType = ToolType.PEN,
    val isTempEraserActive: Boolean = false,
    val selectedColor: InkColorPreset = InkColorPreset.BLACK,
    val selectedWidth: StrokeWidthPreset = StrokeWidthPreset.MEDIUM,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val viewport: CanvasViewportTransform = CanvasViewportTransform(),
) {
    val zoomScale: Float get() = viewport.scale
    val panOffset: Offset get() = viewport.offset

    val effectiveTool: ToolType
        get() = if (isTempEraserActive) ToolType.ERASER else selectedTool

    val hasSelection: Boolean
        get() = selectedStrokeIndices.isNotEmpty() && selectionBoundsWorld != null

    val isZoomOrPanModified: Boolean
        get() = !viewport.isIdentity

    val canGoPreviousPage: Boolean
        get() = currentPageIndex > 0 && !isLoadingPage

    val canGoNextPage: Boolean
        get() = currentPageIndex + 1 < totalPages && !isLoadingPage

    val activeBrush: Brush
        get() = InkToolManager.createBrush(
            toolType = selectedTool,
            colorPreset = selectedColor,
            widthPreset = selectedWidth,
        )

    companion object {
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 4.0f
    }
}
