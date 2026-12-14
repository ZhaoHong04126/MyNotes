package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.StrokeWidthPreset

enum class SaveStatus {
    SAVED,
    SAVING,
    UNSAVED,
}

/**
 * Immutable UI state for the multi-page offline note editor canvas and floating toolbars.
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
    val selectedTool: ToolType = ToolType.PEN,
    val isTempEraserActive: Boolean = false,
    val selectedColor: InkColorPreset = InkColorPreset.BLACK,
    val selectedWidth: StrokeWidthPreset = StrokeWidthPreset.MEDIUM,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val zoomScale: Float = 1f,
    val panOffset: Offset = Offset.Zero,
) {
    val effectiveTool: ToolType
        get() = if (isTempEraserActive) ToolType.ERASER else selectedTool

    val isZoomOrPanModified: Boolean
        get() = zoomScale != 1f || panOffset != Offset.Zero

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
