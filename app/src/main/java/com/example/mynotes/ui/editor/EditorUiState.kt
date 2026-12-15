package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.InkColorPreset
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.StrokeWidthPreset
import com.example.mynotes.engine.ink.WorldBounds
import kotlin.math.roundToInt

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
 * Immutable UI state for the continuous vertical multi-page note editor, collapsible 2-column
 * thumbnail sidebar, Lasso selection, and offline Math OCR.
 */
data class EditorUiState(
    val notebookTitle: String = "",
    val pages: List<NotePage> = emptyList(),
    val currentPageIndex: Int = 0,
    val strokesByPageId: Map<String, List<Stroke>> = emptyMap(),
    val mathBlocksByPageId: Map<String, List<MathBlock>> = emptyMap(),
    val thumbnailRevisions: Map<String, Long> = emptyMap(),
    val isLoadingInitialPages: Boolean = true,
    val saveStatus: SaveStatus = SaveStatus.SAVED,

    // Sidebar state
    val isSidebarOpen: Boolean = false,
    val isSelectMode: Boolean = false,
    val selectedPageIds: Set<String> = emptySet(),
    val isBookmarkFilterActive: Boolean = false,

    // Lasso & Math OCR state (in page-local coordinates of selectionPageId)
    val selectionPageId: String? = null,
    val selectedStrokeIndices: Set<Int> = emptySet(),
    val selectionBoundsLocal: WorldBounds? = null,
    val isRecognizingMath: Boolean = false,
    val editingMathBlock: MathBlock? = null,
    val statusMessage: String? = null,

    // Active tool & viewport
    val selectedTool: ToolType = ToolType.PEN,
    val isTempEraserActive: Boolean = false,
    val selectedColor: InkColorPreset = InkColorPreset.BLACK,
    val selectedWidth: StrokeWidthPreset = StrokeWidthPreset.MEDIUM,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val fitWidthScale: Float = 1f,
    val viewport: CanvasViewportTransform = CanvasViewportTransform(),
) {
    val totalPages: Int get() = pages.size.coerceAtLeast(1)

    val currentPage: NotePage?
        get() = pages.getOrNull(currentPageIndex)

    val currentPageId: String
        get() = currentPage?.id.orEmpty()

    val currentTemplate: PageTemplate
        get() = currentPage?.templateType ?: PageTemplate.BLANK

    val zoomScale: Float get() = viewport.scale
    val panOffset: Offset get() = viewport.offset

    /**
     * Zoom percentage displayed in the top bar, where `100%` corresponds to Fit-to-Width.
     */
    val displayZoomPercent: Int
        get() = if (fitWidthScale > 0f) {
            ((viewport.scale / fitWidthScale) * 100f).roundToInt()
        } else {
            100
        }

    val effectiveTool: ToolType
        get() = if (isTempEraserActive) ToolType.ERASER else selectedTool

    val hasSelection: Boolean
        get() = selectionPageId != null && selectedStrokeIndices.isNotEmpty() && selectionBoundsLocal != null

    val currentPageHasContent: Boolean
        get() {
            val id = currentPageId
            if (id.isEmpty()) return false
            return !strokesByPageId[id].isNullOrEmpty() || !mathBlocksByPageId[id].isNullOrEmpty()
        }

    val activeBrush: Brush
        get() = InkToolManager.createBrush(
            toolType = selectedTool,
            colorPreset = selectedColor,
            widthPreset = selectedWidth,
        )

    companion object {
        const val MIN_ZOOM = CanvasViewportTransform.MIN_SCALE
        const val MAX_ZOOM = CanvasViewportTransform.MAX_SCALE
    }
}
