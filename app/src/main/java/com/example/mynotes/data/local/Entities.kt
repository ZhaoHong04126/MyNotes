package com.example.mynotes.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.mynotes.domain.model.PageTemplate

@Entity(
    tableName = "folders",
    indices = [
        Index(value = ["parent_id"]),
    ],
)
data class FolderEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val color: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "parent_id")
    val parentId: String? = null,
)

@Entity(
    tableName = "notebooks",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folder_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["folder_id"]),
    ],
)
data class NotebookEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    @ColumnInfo(name = "cover_color")
    val coverColor: Int,
    @ColumnInfo(name = "default_template")
    val defaultTemplate: PageTemplate = PageTemplate.RULED,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "is_favorite", defaultValue = "0")
    val isFavorite: Boolean = false,
    @ColumnInfo(name = "folder_id")
    val folderId: String? = null,
    @ColumnInfo(name = "is_trashed", defaultValue = "0")
    val isTrashed: Boolean = false,
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = NotebookEntity::class,
            parentColumns = ["id"],
            childColumns = ["notebook_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["notebook_id"]),
        Index(value = ["notebook_id", "page_index"]),
    ],
)
data class PageEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "notebook_id")
    val notebookId: String,
    @ColumnInfo(name = "page_index")
    val pageIndex: Int,
    @ColumnInfo(name = "template_type")
    val templateType: PageTemplate,
    @ColumnInfo(name = "stroke_file_path")
    val strokeFilePath: String,
    @ColumnInfo(name = "is_bookmarked", defaultValue = "0")
    val isBookmarked: Boolean = false,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)

/**
 * Room projection combining notebook metadata with its current page count.
 */
data class NotebookWithPageCount(
    val id: String,
    val title: String,
    @ColumnInfo(name = "cover_color")
    val coverColor: Int,
    @ColumnInfo(name = "default_template")
    val defaultTemplate: PageTemplate,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "page_count")
    val pageCount: Int,
    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean,
    @ColumnInfo(name = "folder_id")
    val folderId: String?,
    @ColumnInfo(name = "is_trashed")
    val isTrashed: Boolean,
)

/**
 * Room projection combining folder metadata with its count of active (non-trashed) notebooks.
 */
data class FolderWithNotebookCount(
    val id: String,
    val name: String,
    val color: Int,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "parent_id")
    val parentId: String?,
    @ColumnInfo(name = "notebook_count")
    val notebookCount: Int,
)

/**
 * Room projection for bookmarked pages across active notebooks.
 */
data class BookmarkedPageRow(
    @ColumnInfo(name = "page_id")
    val pageId: String,
    @ColumnInfo(name = "notebook_id")
    val notebookId: String,
    @ColumnInfo(name = "notebook_title")
    val notebookTitle: String,
    @ColumnInfo(name = "notebook_cover_color")
    val notebookCoverColor: Int,
    @ColumnInfo(name = "page_index")
    val pageIndex: Int,
    @ColumnInfo(name = "template_type")
    val templateType: PageTemplate,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
