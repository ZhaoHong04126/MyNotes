package com.example.mynotes.data.local

import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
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
 * Local offline repository backed by Room (SQLite) and [StrokeFileStore].
 */
interface NotebookRepository {
    fun observeNotebooks(): Flow<List<Notebook>>
    fun observePages(notebookId: String): Flow<List<NotePage>>
    suspend fun getNotebook(notebookId: String): Notebook?
    suspend fun createNotebook(
        title: String,
        coverColor: Int,
        defaultTemplate: PageTemplate,
    ): Notebook

    suspend fun renameNotebook(notebookId: String, newTitle: String)
    suspend fun deleteNotebook(notebookId: String)

    suspend fun addPage(notebookId: String, template: PageTemplate? = null): NotePage
    suspend fun deletePage(notebookId: String, pageId: String)
    suspend fun reorderPages(notebookId: String, orderedPageIds: List<String>)
    suspend fun updatePageTemplate(pageId: String, template: PageTemplate)

    suspend fun loadPageStrokes(page: NotePage): List<Stroke>
    suspend fun savePageStrokes(page: NotePage, strokes: List<Stroke>)
}
