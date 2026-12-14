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
enum class PageTemplate {
    BLANK,
    RULED,
    GRID,
    PDF,
}

/**
 * Domain model representing a notebook containing ordered note pages.
 */
data class Notebook(
    val id: Long = 0L,
    val folderId: Long? = null,
    val title: String,
    val coverColorArgb: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/**
 * Domain model representing a single page inside a notebook.
 */
data class NotePage(
    val id: Long = 0L,
    val notebookId: Long,
    val pageIndex: Int,
    val template: PageTemplate = PageTemplate.BLANK,
    val strokeFilePath: String,
    val pdfAssetPath: String? = null,
    val pdfPageIndex: Int? = null,
    val widthPx: Int = DEFAULT_PAGE_WIDTH_PX,
    val heightPx: Int = DEFAULT_PAGE_HEIGHT_PX,
    val updatedAtEpochMs: Long,
) {
    companion object {
        const val DEFAULT_PAGE_WIDTH_PX = 1654
        const val DEFAULT_PAGE_HEIGHT_PX = 2339
    }
}

/**
 * Movable/editable recognized LaTeX block rendered on top of a page canvas.
 */
data class MathBlock(
    val id: Long = 0L,
    val pageId: Long,
    val latex: String,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val textColorArgb: Int = 0xFF1C1F26.toInt(),
)
