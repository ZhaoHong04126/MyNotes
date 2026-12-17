package com.example.mynotes.ui.editor

import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.ColoredTextSpan
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.CanvasViewportTransform
import com.example.mynotes.engine.ink.EraserSettings
import com.example.mynotes.engine.ink.HighlighterSettings
import com.example.mynotes.engine.ink.InkColorPalette
import com.example.mynotes.engine.ink.InkEraserEngine
import com.example.mynotes.engine.ink.InkToolManager
import com.example.mynotes.engine.ink.PenSettings
import com.example.mynotes.engine.ink.PenStyle
import com.example.mynotes.engine.ink.StrokeClipboardStore
import com.example.mynotes.engine.ink.StrokeThicknessSlots
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import com.example.mynotes.engine.ocr.MathRecognitionCandidate
import com.example.mynotes.engine.ocr.TextRecognitionLanguage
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
    val textBlocks: List<TextBlock> = emptyList(),
)

/**
 * Transient non-destructive preview state shown beside a lasso-selected handwritten formula
 * before the user confirms replacing the ink, keeping both, or cancelling.
 */
data class MathPreviewState(
    val pageId: String,
    val selectedStrokeIndices: Set<Int>,
    val targetBounds: WorldBounds,
    val colorArgb: Int = InkColorPalette.BLACK_ARGB,
    val detectedColors: List<Int> = emptyList(),
    val hasInlineMultiColor: Boolean = false,
    val isLoading: Boolean = true,
    val rawLatex: String = "",
    val candidates: List<MathRecognitionCandidate> = emptyList(),
    val confidence: Float? = null,
    val usedMockFallback: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * Transient non-destructive preview state shown beside lasso-selected handwritten text
 * before the user confirms replacing the ink, keeping both, or cancelling.
 */
data class TextPreviewState(
    val pageId: String,
    val selectedStrokeIndices: Set<Int>,
    val targetBounds: WorldBounds,
    val resolvedColorArgb: Int,
    val colorSpans: List<ColoredTextSpan> = emptyList(),
    val estimatedFontSize: Float,
    val isLoading: Boolean = true,
    val recognizedText: String = "",
    val candidates: List<String> = emptyList(),
    val language: TextRecognitionLanguage = TextRecognitionLanguage.AUTO,
    val downloadedModelNow: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * Immutable UI state for the continuous vertical multi-page note editor, collapsible 2-column
 * thumbnail sidebar, Lasso selection, offline Math OCR, and offline Handwritten Text Recognition.
 */
data class EditorUiState(
    val notebookTitle: String = "",
    val pages: List<NotePage> = emptyList(),
    val currentPageIndex: Int = 0,
    val strokesByPageId: Map<String, List<Stroke>> = emptyMap(),
    val mathBlocksByPageId: Map<String, List<MathBlock>> = emptyMap(),
    val textBlocksByPageId: Map<String, List<TextBlock>> = emptyMap(),
    val thumbnailRevisions: Map<String, Long> = emptyMap(),
    val isLoadingInitialPages: Boolean = true,
    val saveStatus: SaveStatus = SaveStatus.SAVED,

    // Sidebar state
    val isSidebarOpen: Boolean = false,
    val isSelectMode: Boolean = false,
    val selectedPageIds: Set<String> = emptySet(),
    val isBookmarkFilterActive: Boolean = false,

    // Lasso, Clipboard, Math OCR & Text OCR state (in page-local coordinates of selectionPageId)
    val selectionPageId: String? = null,
    val selectedStrokeIndices: Set<Int> = emptySet(),
    val selectionBoundsLocal: WorldBounds? = null,
    val hasClipboardStrokes: Boolean = StrokeClipboardStore.hasContent,
    val pasteAnchorPageId: String? = null,
    val pasteAnchorLocal: WorldPoint? = null,
    val isRecognizingMath: Boolean = false,
    val mathPreviewState: MathPreviewState? = null,
    val isRecognizingText: Boolean = false,
    val textPreviewState: TextPreviewState? = null,
    val textRecognitionLanguage: TextRecognitionLanguage = TextRecognitionLanguage.AUTO,
    val statusMessage: String? = null,

    // Active tool & viewport (Pen and Highlighter maintain completely independent palettes & settings)
    val selectedTool: ToolType = ToolType.PEN,
    val isTempEraserActive: Boolean = false,
    val penColors: List<Int> = InkColorPalette.DEFAULT_COLORS,
    val selectedPenColorIndex: Int = 0,
    val highlighterColors: List<Int> = InkColorPalette.DEFAULT_HIGHLIGHTER_COLORS,
    val selectedHighlighterColorIndex: Int = 0,
    val penThicknessSlots: StrokeThicknessSlots = StrokeThicknessSlots.DEFAULT_PEN,
    val highlighterThicknessSlots: StrokeThicknessSlots = StrokeThicknessSlots.DEFAULT_HIGHLIGHTER,
    val selectedPenSlotIndex: Int = 0,
    val selectedHighlighterSlotIndex: Int = 1,
    val penSettings: PenSettings = PenSettings(),
    val highlighterSettings: HighlighterSettings = HighlighterSettings(),
    val eraserSettings: EraserSettings = EraserSettings(),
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

    val hasPasteAnchor: Boolean
        get() = hasClipboardStrokes && pasteAnchorPageId != null && pasteAnchorLocal != null

    val selectedStrokes: List<Stroke>
        get() {
            val pageId = selectionPageId ?: return emptyList()
            val pageStrokes = strokesByPageId[pageId].orEmpty()
            return selectedStrokeIndices.sorted().mapNotNull { pageStrokes.getOrNull(it) }
        }

    val selectionIsAllHighlighters: Boolean
        get() {
            val strokes = selectedStrokes
            return strokes.isNotEmpty() && strokes.all { InkEraserEngine.isHighlighterStroke(it) }
        }

    val selectionPrimaryColorArgb: Int
        get() {
            val first = selectedStrokes.firstOrNull()
            return if (first != null) {
                InkColorPalette.toOpaqueArgb(first.brush.colorIntArgb)
            } else {
                selectedColorArgb
            }
        }

    val selectionAverageThicknessWorld: Float
        get() {
            val strokes = selectedStrokes
            if (strokes.isEmpty()) return activeStrokeThickness
            val sum = strokes.fold(0f) { acc, stroke -> acc + stroke.brush.size }
            return sum / strokes.size
        }

    val isRecognizingAny: Boolean
        get() = isRecognizingMath || isRecognizingText

    val hasConversionPreview: Boolean
        get() = mathPreviewState != null || textPreviewState != null

    val currentPageHasContent: Boolean
        get() {
            val id = currentPageId
            if (id.isEmpty()) return false
            return !strokesByPageId[id].isNullOrEmpty() ||
                !mathBlocksByPageId[id].isNullOrEmpty() ||
                !textBlocksByPageId[id].isNullOrEmpty()
        }

    /**
     * Tool whose color palette and 3 thickness slots are currently shown in the writing toolbar.
     */
    val activeThicknessTool: ToolType
        get() = if (selectedTool == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN

    val activePaletteTool: ToolType
        get() = activeThicknessTool

    val colorPalette: List<Int>
        get() = if (activePaletteTool == ToolType.HIGHLIGHTER) highlighterColors else penColors

    val selectedColorIndex: Int
        get() = if (activePaletteTool == ToolType.HIGHLIGHTER) {
            selectedHighlighterColorIndex
        } else {
            selectedPenColorIndex
        }

    val selectedColorArgb: Int
        get() = colorPalette.getOrElse(selectedColorIndex) {
            if (activePaletteTool == ToolType.HIGHLIGHTER) {
                InkColorPalette.HIGHLIGHTER_YELLOW_ARGB
            } else {
                InkColorPalette.BLACK_ARGB
            }
        }

    val selectedPenColorArgb: Int
        get() = penColors.getOrElse(selectedPenColorIndex) {
            InkColorPalette.BLACK_ARGB
        }

    val selectedHighlighterColorArgb: Int
        get() = highlighterColors.getOrElse(selectedHighlighterColorIndex) {
            InkColorPalette.HIGHLIGHTER_YELLOW_ARGB
        }

    val activePenStyle: PenStyle
        get() = penSettings.activeStyle

    val activePenThicknessWorld: Float
        get() = penThicknessSlots[selectedPenSlotIndex]

    val activeThicknessSlots: StrokeThicknessSlots
        get() = if (activeThicknessTool == ToolType.HIGHLIGHTER) {
            highlighterThicknessSlots
        } else {
            penThicknessSlots
        }

    val activeThicknessSlotIndex: Int
        get() = if (activeThicknessTool == ToolType.HIGHLIGHTER) {
            selectedHighlighterSlotIndex
        } else {
            selectedPenSlotIndex
        }

    val activeStrokeThickness: Float
        get() = if (activeThicknessTool == ToolType.HIGHLIGHTER) {
            highlighterSettings.widthWorld
        } else {
            penThicknessSlots[selectedPenSlotIndex]
        }

    val activeBrush: Brush
        get() = if (selectedTool == ToolType.HIGHLIGHTER) {
            InkToolManager.createBrush(
                toolType = ToolType.HIGHLIGHTER,
                colorArgb = selectedHighlighterColorArgb,
                sizePx = highlighterSettings.widthWorld,
                highlighterAlpha = highlighterSettings.opacity,
            )
        } else {
            InkToolManager.createBrush(
                toolType = selectedTool,
                colorArgb = selectedPenColorArgb,
                sizePx = penThicknessSlots[selectedPenSlotIndex],
                penStyle = penSettings.activeStyle,
            )
        }

    companion object {
        const val MIN_ZOOM = CanvasViewportTransform.MIN_SCALE
        const val MAX_ZOOM = CanvasViewportTransform.MAX_SCALE
    }
}
