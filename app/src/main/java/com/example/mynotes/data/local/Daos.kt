package com.example.mynotes.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.mynotes.domain.model.PageTemplate
import kotlinx.coroutines.flow.Flow

@Dao
interface NotebookDao {
    @Query(
        """
        SELECT n.id, n.title, n.cover_color, n.default_template, n.created_at, n.updated_at,
               COUNT(p.id) AS page_count
        FROM notebooks n
        LEFT JOIN pages p ON p.notebook_id = n.id
        GROUP BY n.id
        ORDER BY n.updated_at DESC
        """,
    )
    fun observeNotebooksWithPageCount(): Flow<List<NotebookWithPageCount>>

    @Query("SELECT * FROM notebooks WHERE id = :notebookId LIMIT 1")
    suspend fun getById(notebookId: String): NotebookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(notebook: NotebookEntity)

    @Query("UPDATE notebooks SET title = :title, updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun updateTitle(notebookId: String, title: String, updatedAt: Long)

    @Query("UPDATE notebooks SET updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun touchUpdatedAt(notebookId: String, updatedAt: Long)

    @Query("DELETE FROM notebooks WHERE id = :notebookId")
    suspend fun deleteById(notebookId: String)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY page_index ASC")
    fun observePagesForNotebook(notebookId: String): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY page_index ASC")
    suspend fun getPagesForNotebook(notebookId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :pageId LIMIT 1")
    suspend fun getById(pageId: String): PageEntity?

    @Query("SELECT COALESCE(MAX(page_index), -1) FROM pages WHERE notebook_id = :notebookId")
    suspend fun getMaxPageIndex(notebookId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(page: PageEntity)

    @Update
    suspend fun updateAll(pages: List<PageEntity>)

    @Query("UPDATE pages SET template_type = :templateType, updated_at = :updatedAt WHERE id = :pageId")
    suspend fun updateTemplate(pageId: String, templateType: PageTemplate, updatedAt: Long)

    @Query("UPDATE pages SET is_bookmarked = :isBookmarked, updated_at = :updatedAt WHERE id = :pageId")
    suspend fun updateBookmark(pageId: String, isBookmarked: Boolean, updatedAt: Long)

    @Query("UPDATE pages SET updated_at = :updatedAt WHERE id = :pageId")
    suspend fun touchUpdatedAt(pageId: String, updatedAt: Long)

    @Query("DELETE FROM pages WHERE id = :pageId")
    suspend fun deleteById(pageId: String)

    @Query("DELETE FROM pages WHERE id IN (:pageIds)")
    suspend fun deleteByIds(pageIds: List<String>)
}
