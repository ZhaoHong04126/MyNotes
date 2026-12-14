package com.example.mynotes.data.local

import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.Notebook
import kotlinx.coroutines.flow.Flow

/**
 * Local storage contract for per-page binary stroke serialization using `androidx.ink:ink-storage`.
 * Implemented in Phase 3.
 */
interface StrokeFileStore {
    suspend fun loadStrokes(strokeFilePath: String): List<Stroke>
    suspend fun saveStrokes(strokeFilePath: String, strokes: List<Stroke>)
    suspend fun deleteStrokes(strokeFilePath: String)
}

/**
 * Local repository contract backed by Room (SQLite) and per-page stroke files.
 * Implemented in Phase 3.
 */
interface NotebookRepository {
    fun observeNotebooks(): Flow<List<Notebook>>
    fun observePages(notebookId: Long): Flow<List<NotePage>>
}
