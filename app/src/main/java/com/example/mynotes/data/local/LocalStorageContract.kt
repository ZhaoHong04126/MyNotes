package com.example.mynotes.data.local

import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.BookmarkedPageSummary
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.Folder
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
import kotlinx.coroutines.flow.Flow

/**
 * Local binary file store for per-page Jetpack Ink strokes (`context.filesDir/strokes/{pageId}.ink`).
 */
interface StrokeFileStore {
    fun resolveStrokeFilePath(pageId: String): String
    suspend fun loadStrokes(strokeFilePath: String): List<Stroke>
    suspend fun saveStrokes(strokeFilePath: String, strokes: List<Stroke>)
    suspend fun deleteStrokes(strokeFilePath: String)
}

/**
 * Local JSON file store for per-page converted LaTeX [MathBlock] overlays
 * (`context.filesDir/strokes/{pageId}.math.json`).
 */
interface MathBlockFileStore {
    suspend fun loadMathBlocks(pageId: String): List<MathBlock>
    suspend fun saveMathBlocks(pageId: String, blocks: List<MathBlock>)
    suspend fun deleteMathBlocks(pageId: String)
}

/**
 * Local JSON file store for per-page converted printed [TextBlock] overlays
 * (`context.filesDir/strokes/{pageId}.text.json`).
 */
interface TextBlockFileStore {
    suspend fun loadTextBlocks(pageId: String): List<TextBlock>
    suspend fun saveTextBlocks(pageId: String, blocks: List<TextBlock>)
    suspend fun deleteTextBlocks(pageId: String)
}

/**
 * Local JSON file store for per-page placed GoodNotes-style [ElementBlock] stickers/diagrams
 * (`context.filesDir/strokes/{pageId}.elements.json`).
 */
interface ElementBlockFileStore {
    suspend fun loadElementBlocks(pageId: String): List<ElementBlock>
    suspend fun saveElementBlocks(pageId: String, blocks: List<ElementBlock>)
    suspend fun deleteElementBlocks(pageId: String)
}

/**
 * Local offline repository backed by Room (SQLite), [StrokeFileStore], and [MathBlockFileStore].
 */
interface NotebookRepository {
    fun observeNotebooks(): Flow<List<Notebook>>
    fun observeFolders(): Flow<List<Folder>>
    fun observeBookmarkedPages(): Flow<List<BookmarkedPageSummary>>
    fun observePages(notebookId: String): Flow<List<NotePage>>
    suspend fun getFirstPage(notebookId: String): NotePage?
    suspend fun getNotebook(notebookId: String): Notebook?
    suspend fun createNotebook(
        title: String,
        coverColor: Int,
        defaultTemplate: PageTemplate,
        folderId: String? = null,
    ): Notebook

    suspend fun renameNotebook(notebookId: String, newTitle: String)
    suspend fun toggleNotebookFavorite(notebookId: String, isFavorite: Boolean)
    suspend fun moveNotebookToFolder(notebookId: String, folderId: String?)
    suspend fun moveNotebookToTrash(notebookId: String)
    suspend fun restoreNotebookFromTrash(notebookId: String)
    suspend fun emptyTrash()
    suspend fun deleteNotebook(notebookId: String)

    suspend fun createFolder(name: String, color: Int, parentId: String? = null): Folder
    suspend fun renameFolder(folderId: String, newName: String, newColor: Int)
    suspend fun deleteFolder(folderId: String)

    suspend fun addPage(notebookId: String, template: PageTemplate? = null): NotePage
    suspend fun insertPageAfter(
        notebookId: String,
        afterPageIndex: Int,
        template: PageTemplate? = null,
    ): NotePage

    suspend fun deletePage(notebookId: String, pageId: String)
    suspend fun deletePages(notebookId: String, pageIds: Set<String>)
    suspend fun reorderPages(notebookId: String, orderedPageIds: List<String>)
    suspend fun updatePageTemplate(pageId: String, template: PageTemplate)
    suspend fun togglePageBookmark(pageId: String, isBookmarked: Boolean)

    suspend fun loadPageStrokes(page: NotePage): List<Stroke>
    suspend fun savePageStrokes(page: NotePage, strokes: List<Stroke>)

    suspend fun loadPageMathBlocks(page: NotePage): List<MathBlock>
    suspend fun loadPageTextBlocks(page: NotePage): List<TextBlock>
    suspend fun loadPageElementBlocks(page: NotePage): List<ElementBlock> = emptyList()
    suspend fun savePageContent(
        page: NotePage,
        strokes: List<Stroke>,
        mathBlocks: List<MathBlock>,
        textBlocks: List<TextBlock> = emptyList(),
        elementBlocks: List<ElementBlock> = emptyList(),
    )
}
