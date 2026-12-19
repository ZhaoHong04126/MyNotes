package com.example.mynotes.domain.model

/**
 * Active drawing or selection tool in the note editor.
 */
enum class ToolType {
    PEN,
    HIGHLIGHTER,
    ERASER,
    LASSO,
    SHAPE,
    TEXT,
}

/**
 * Background page template options for a note page (stored in Room by enum [name]).
 */
enum class PageTemplate(val displayName: String) {
    BLANK("空白頁面"),
    RULED("橫線"),
    RULED_NARROW("橫線 (窄)"),
    RULED_WIDE("橫線 (寬)"),
    GRID("網格"),
    GRID_NARROW("方格 (窄)"),
    GRID_WIDE("方格 (寬)"),
    DOT("點陣"),
    DOT_NARROW("點陣 (窄)"),
    DOT_WIDE("點陣 (寬)"),
    RULED_MARGIN("紅邊橫線"),
    CORNELL("康乃爾"),
    PDF("PDF");

    companion object {
        /**
         * Ordered 12-item template gallery (4 rows x 3 columns) for visual template pickers.
         */
        val selectableTemplates: List<PageTemplate> = listOf(
            BLANK,
            RULED,
            RULED_NARROW,
            RULED_WIDE,
            GRID,
            GRID_NARROW,
            GRID_WIDE,
            DOT,
            DOT_NARROW,
            DOT_WIDE,
            RULED_MARGIN,
            CORNELL,
        )
    }
}

/**
 * Domain model representing a user-created folder (optionally nested via [parentId])
 * for organizing notebooks by subject and sub-topic.
 */
data class Folder(
    val id: String,
    val name: String,
    val color: Int,
    val createdAt: Long,
    val parentId: String? = null,
    val notebookCount: Int = 0,
)

/**
 * Domain model representing a notebook containing ordered note pages.
 */
data class Notebook(
    val id: String,
    val title: String,
    val coverColor: Int,
    val defaultTemplate: PageTemplate = PageTemplate.RULED,
    val createdAt: Long,
    val updatedAt: Long,
    val pageCount: Int = 0,
    val isFavorite: Boolean = false,
    val folderId: String? = null,
    val isTrashed: Boolean = false,
)

/**
 * Summary of a bookmarked page across active notebooks for quick jump from the home sidebar.
 */
data class BookmarkedPageSummary(
    val pageId: String,
    val notebookId: String,
    val notebookTitle: String,
    val notebookCoverColor: Int,
    val pageIndex: Int,
    val templateType: PageTemplate,
    val updatedAt: Long,
)

/**
 * Domain model representing a single page inside a notebook.
 */
data class NotePage(
    val id: String,
    val notebookId: String,
    val pageIndex: Int,
    val templateType: PageTemplate = PageTemplate.BLANK,
    val strokeFilePath: String,
    val isBookmarked: Boolean = false,
    val pdfAssetPath: String? = null,
    val pdfPageIndex: Int? = null,
    val updatedAt: Long,
)

/**
 * Movable/editable recognized LaTeX block rendered on top of a page canvas in world coordinates.
 */
data class MathBlock(
    val id: String,
    val pageId: String,
    val latex: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val fontSize: Float = 56f,
    val textColorArgb: Int = 0xFF1C1F26.toInt(),
)
