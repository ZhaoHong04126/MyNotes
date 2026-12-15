package com.example.mynotes.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.mynotes.domain.model.PageTemplate
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query(
        """
        SELECT f.id, f.name, f.color, f.created_at, f.parent_id,
               COUNT(n.id) AS notebook_count
        FROM folders f
        LEFT JOIN notebooks n ON n.folder_id = f.id AND n.is_trashed = 0
        GROUP BY f.id
        ORDER BY f.created_at ASC
        """,
    )
    fun observeFoldersWithNotebookCount(): Flow<List<FolderWithNotebookCount>>

    @Query("SELECT * FROM folders WHERE id = :folderId LIMIT 1")
    suspend fun getById(folderId: String): FolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: FolderEntity)

    @Query("UPDATE folders SET name = :name, color = :color WHERE id = :folderId")
    suspend fun updateFolder(folderId: String, name: String, color: Int)

    @Query("UPDATE folders SET parent_id = :newParentId WHERE parent_id = :oldParentId")
    suspend fun reparentChildren(oldParentId: String, newParentId: String?)

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteById(folderId: String)
}

@Dao
interface NotebookDao {
    @Query(
        """
        SELECT n.id, n.title, n.cover_color, n.default_template, n.created_at, n.updated_at,
               n.is_favorite, n.folder_id, n.is_trashed,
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

    @Query("SELECT * FROM notebooks WHERE is_trashed = 1")
    suspend fun getTrashedNotebooks(): List<NotebookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(notebook: NotebookEntity)

    @Query("UPDATE notebooks SET title = :title, updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun updateTitle(notebookId: String, title: String, updatedAt: Long)

    @Query("UPDATE notebooks SET is_favorite = :isFavorite, updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun updateFavorite(notebookId: String, isFavorite: Boolean, updatedAt: Long)

    @Query("UPDATE notebooks SET folder_id = :folderId, updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun updateFolder(notebookId: String, folderId: String?, updatedAt: Long)

    @Query("UPDATE notebooks SET is_trashed = :isTrashed, updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun updateTrashed(notebookId: String, isTrashed: Boolean, updatedAt: Long)

    @Query("UPDATE notebooks SET updated_at = :updatedAt WHERE id = :notebookId")
    suspend fun touchUpdatedAt(notebookId: String, updatedAt: Long)

    @Query("DELETE FROM notebooks WHERE id = :notebookId")
    suspend fun deleteById(notebookId: String)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY page_index ASC")
    fun observePagesForNotebook(notebookId: String): Flow<List<PageEntity>>

    @Query(
        """
        SELECT p.id AS page_id,
               p.notebook_id AS notebook_id,
               n.title AS notebook_title,
               n.cover_color AS notebook_cover_color,
               p.page_index AS page_index,
               p.template_type AS template_type,
               p.updated_at AS updated_at
        FROM pages p
        INNER JOIN notebooks n ON n.id = p.notebook_id
        WHERE p.is_bookmarked = 1 AND n.is_trashed = 0
        ORDER BY p.updated_at DESC
        """,
    )
    fun observeBookmarkedPages(): Flow<List<BookmarkedPageRow>>

    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY page_index ASC")
    suspend fun getPagesForNotebook(notebookId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE notebook_id = :notebookId ORDER BY page_index ASC LIMIT 1")
    suspend fun getFirstPage(notebookId: String): PageEntity?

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
