package com.example.mynotes.domain.model

/**
 * Active drawing or selection tool in the note editor.
 */
enum class ToolType {
    PEN,
    HIGHLIGHTER,
    ERASER,
    LASSO,
}

/**
 * Background page template options for a note page.
 */
enum class PageTemplate(val displayName: String) {
    BLANK("空白"),
    RULED("橫線"),
    GRID("方格"),
    PDF("PDF"),
}

/**
 * Domain model representing a user-created folder for organizing notebooks by subject.
 */
data class Folder(
    val id: String,
    val name: String,
    val color: Int,
    val createdAt: Long,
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
