package com.example.mynotes.data.repository

import androidx.ink.strokes.Stroke
import androidx.room.withTransaction
import com.example.mynotes.data.local.AppDatabase
import com.example.mynotes.data.local.BookmarkedPageRow
import com.example.mynotes.data.local.ElementBlockFileStore
import com.example.mynotes.data.local.FolderEntity
import com.example.mynotes.data.local.FolderWithNotebookCount
import com.example.mynotes.data.local.MathBlockFileStore
import com.example.mynotes.data.local.NotebookEntity
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookWithPageCount
import com.example.mynotes.data.local.PageEntity
import com.example.mynotes.data.local.StrokeFileStore
import com.example.mynotes.data.local.TextBlockFileStore
import com.example.mynotes.domain.model.BookmarkedPageSummary
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.Folder
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Offline-first repository coordinating Room metadata persistence, per-page binary stroke files,
 * and per-page MathBlock JSON sidecar files.
 */
class NotebookRepositoryImpl(
    private val database: AppDatabase,
    private val strokeFileStore: StrokeFileStore,
    private val mathBlockFileStore: MathBlockFileStore,
    private val textBlockFileStore: TextBlockFileStore,
    private val elementBlockFileStore: ElementBlockFileStore,
) : NotebookRepository {

    private val folderDao = database.folderDao()
    private val notebookDao = database.notebookDao()
    private val pageDao = database.pageDao()

    override fun observeNotebooks(): Flow<List<Notebook>> =
        notebookDao.observeNotebooksWithPageCount().map { rows ->
            rows.map(NotebookWithPageCount::toDomain)
        }

    override fun observeFolders(): Flow<List<Folder>> =
        folderDao.observeFoldersWithNotebookCount().map { rows ->
            rows.map(FolderWithNotebookCount::toDomain)
        }

    override fun observeBookmarkedPages(): Flow<List<BookmarkedPageSummary>> =
        pageDao.observeBookmarkedPages().map { rows ->
            rows.map(BookmarkedPageRow::toDomain)
        }

    override fun observePages(notebookId: String): Flow<List<NotePage>> =
        pageDao.observePagesForNotebook(notebookId).map { rows ->
            rows.map(PageEntity::toDomain)
        }

    override suspend fun getFirstPage(notebookId: String): NotePage? =
        pageDao.getFirstPage(notebookId)?.toDomain()

    override suspend fun getNotebook(notebookId: String): Notebook? {
        val entity = notebookDao.getById(notebookId) ?: return null
        val pageCount = pageDao.getPagesForNotebook(notebookId).size
        return entity.toDomain(pageCount)
    }

    override suspend fun createNotebook(
        title: String,
        coverColor: Int,
        defaultTemplate: PageTemplate,
        folderId: String?,
    ): Notebook {
        val now = System.currentTimeMillis()
        val notebookId = UUID.randomUUID().toString()
        val firstPageId = UUID.randomUUID().toString()
        val cleanTitle = title.trim().ifEmpty { "未命名筆記本" }

        val notebookEntity = NotebookEntity(
            id = notebookId,
            title = cleanTitle,
            coverColor = coverColor,
            defaultTemplate = defaultTemplate,
            createdAt = now,
            updatedAt = now,
            isFavorite = false,
            folderId = folderId,
            isTrashed = false,
        )
        val firstPageEntity = PageEntity(
            id = firstPageId,
            notebookId = notebookId,
            pageIndex = 0,
            templateType = defaultTemplate,
            strokeFilePath = strokeFileStore.resolveStrokeFilePath(firstPageId),
            updatedAt = now,
        )

        database.withTransaction {
            notebookDao.insert(notebookEntity)
            pageDao.insert(firstPageEntity)
        }

        return notebookEntity.toDomain(pageCount = 1)
    }

    override suspend fun renameNotebook(notebookId: String, newTitle: String) {
        val cleanTitle = newTitle.trim()
        if (cleanTitle.isEmpty()) return
        notebookDao.updateTitle(
            notebookId = notebookId,
            title = cleanTitle,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun toggleNotebookFavorite(notebookId: String, isFavorite: Boolean) {
        notebookDao.updateFavorite(
            notebookId = notebookId,
            isFavorite = isFavorite,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun moveNotebookToFolder(notebookId: String, folderId: String?) {
        notebookDao.updateFolder(
            notebookId = notebookId,
            folderId = folderId,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun moveNotebookToTrash(notebookId: String) {
        notebookDao.updateTrashed(
            notebookId = notebookId,
            isTrashed = true,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun restoreNotebookFromTrash(notebookId: String) {
        notebookDao.updateTrashed(
            notebookId = notebookId,
            isTrashed = false,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun emptyTrash() {
        val trashed = notebookDao.getTrashedNotebooks()
        trashed.forEach { notebook ->
            deleteNotebook(notebook.id)
        }
    }

    override suspend fun deleteNotebook(notebookId: String) {
        val pages = pageDao.getPagesForNotebook(notebookId)
        notebookDao.deleteById(notebookId)
        pages.forEach { page ->
            strokeFileStore.deleteStrokes(page.strokeFilePath)
            mathBlockFileStore.deleteMathBlocks(page.id)
            textBlockFileStore.deleteTextBlocks(page.id)
            elementBlockFileStore.deleteElementBlocks(page.id)
        }
    }

    override suspend fun createFolder(name: String, color: Int, parentId: String?): Folder {
        val cleanName = name.trim().ifEmpty { "未命名資料夾" }
        val resolvedParentId = parentId?.takeIf { folderDao.getById(it) != null }
        val entity = FolderEntity(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            color = color,
            createdAt = System.currentTimeMillis(),
            parentId = resolvedParentId,
        )
        folderDao.insert(entity)
        return entity.toDomain(notebookCount = 0)
    }

    override suspend fun renameFolder(folderId: String, newName: String, newColor: Int) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return
        folderDao.updateFolder(folderId = folderId, name = cleanName, color = newColor)
    }

    override suspend fun deleteFolder(folderId: String) {
        database.withTransaction {
            val target = folderDao.getById(folderId)
            folderDao.reparentChildren(oldParentId = folderId, newParentId = target?.parentId)
            folderDao.deleteById(folderId)
        }
    }

    override suspend fun addPage(notebookId: String, template: PageTemplate?): NotePage {
        val now = System.currentTimeMillis()
        val pageId = UUID.randomUUID().toString()
        val notebook = notebookDao.getById(notebookId)
        val resolvedTemplate = template ?: notebook?.defaultTemplate ?: PageTemplate.BLANK

        val createdEntity = database.withTransaction {
            val nextIndex = pageDao.getMaxPageIndex(notebookId) + 1
            val entity = PageEntity(
                id = pageId,
                notebookId = notebookId,
                pageIndex = nextIndex,
                templateType = resolvedTemplate,
                strokeFilePath = strokeFileStore.resolveStrokeFilePath(pageId),
                isBookmarked = false,
                updatedAt = now,
            )
            pageDao.insert(entity)
            notebookDao.touchUpdatedAt(notebookId, now)
            entity
        }
        return createdEntity.toDomain()
    }

    override suspend fun insertPageAfter(
        notebookId: String,
        afterPageIndex: Int,
        template: PageTemplate?,
    ): NotePage {
        val now = System.currentTimeMillis()
        val pageId = UUID.randomUUID().toString()
        val notebook = notebookDao.getById(notebookId)
        val resolvedTemplate = template ?: notebook?.defaultTemplate ?: PageTemplate.BLANK

        val createdEntity = database.withTransaction {
            val existing = pageDao.getPagesForNotebook(notebookId)
            val insertIndex = (afterPageIndex + 1).coerceIn(0, existing.size)
            val shifted = existing.map { page ->
                if (page.pageIndex >= insertIndex) {
                    page.copy(pageIndex = page.pageIndex + 1)
                } else {
                    page
                }
            }
            if (shifted != existing) {
                pageDao.updateAll(shifted)
            }
            val entity = PageEntity(
                id = pageId,
                notebookId = notebookId,
                pageIndex = insertIndex,
                templateType = resolvedTemplate,
                strokeFilePath = strokeFileStore.resolveStrokeFilePath(pageId),
                isBookmarked = false,
                updatedAt = now,
            )
            pageDao.insert(entity)
            notebookDao.touchUpdatedAt(notebookId, now)
            entity
        }
        return createdEntity.toDomain()
    }

    override suspend fun deletePage(notebookId: String, pageId: String) {
        deletePages(notebookId, setOf(pageId))
    }

    override suspend fun deletePages(notebookId: String, pageIds: Set<String>) {
        if (pageIds.isEmpty()) return
        val existing = pageDao.getPagesForNotebook(notebookId)
        val targets = existing.filter { it.id in pageIds }
        if (targets.isEmpty()) return
        val now = System.currentTimeMillis()

        database.withTransaction {
            pageDao.deleteByIds(targets.map { it.id })
            val remaining = pageDao.getPagesForNotebook(notebookId)
            if (remaining.isEmpty()) {
                val replacementId = UUID.randomUUID().toString()
                val notebook = notebookDao.getById(notebookId)
                pageDao.insert(
                    PageEntity(
                        id = replacementId,
                        notebookId = notebookId,
                        pageIndex = 0,
                        templateType = notebook?.defaultTemplate ?: PageTemplate.BLANK,
                        strokeFilePath = strokeFileStore.resolveStrokeFilePath(replacementId),
                        isBookmarked = false,
                        updatedAt = now,
                    ),
                )
            } else {
                val updatedPages = remaining.mapIndexed { idx, page ->
                    if (page.pageIndex == idx) page else page.copy(pageIndex = idx)
                }
                pageDao.updateAll(updatedPages)
            }
            notebookDao.touchUpdatedAt(notebookId, now)
        }

        targets.forEach { target ->
            strokeFileStore.deleteStrokes(target.strokeFilePath)
            mathBlockFileStore.deleteMathBlocks(target.id)
            textBlockFileStore.deleteTextBlocks(target.id)
            elementBlockFileStore.deleteElementBlocks(target.id)
        }
    }

    override suspend fun reorderPages(notebookId: String, orderedPageIds: List<String>) {
        val existing = pageDao.getPagesForNotebook(notebookId).associateBy { it.id }
        val now = System.currentTimeMillis()
        val reordered = orderedPageIds.mapIndexedNotNull { index, id ->
            existing[id]?.copy(pageIndex = index, updatedAt = now)
        }
        if (reordered.isEmpty()) return

        database.withTransaction {
            pageDao.updateAll(reordered)
            notebookDao.touchUpdatedAt(notebookId, now)
        }
    }

    override suspend fun updatePageTemplate(pageId: String, template: PageTemplate) {
        val page = pageDao.getById(pageId) ?: return
        val now = System.currentTimeMillis()
        database.withTransaction {
            pageDao.updateTemplate(pageId, template, now)
            notebookDao.touchUpdatedAt(page.notebookId, now)
        }
    }

    override suspend fun togglePageBookmark(pageId: String, isBookmarked: Boolean) {
        val page = pageDao.getById(pageId) ?: return
        val now = System.currentTimeMillis()
        database.withTransaction {
            pageDao.updateBookmark(pageId, isBookmarked, now)
            notebookDao.touchUpdatedAt(page.notebookId, now)
        }
    }

    override suspend fun loadPageStrokes(page: NotePage): List<Stroke> =
        strokeFileStore.loadStrokes(page.strokeFilePath)

    override suspend fun savePageStrokes(page: NotePage, strokes: List<Stroke>) {
        strokeFileStore.saveStrokes(page.strokeFilePath, strokes)
        val now = System.currentTimeMillis()
        database.withTransaction {
            pageDao.touchUpdatedAt(page.id, now)
            notebookDao.touchUpdatedAt(page.notebookId, now)
        }
    }

    override suspend fun loadPageMathBlocks(page: NotePage): List<MathBlock> =
        mathBlockFileStore.loadMathBlocks(page.id)

    override suspend fun loadPageTextBlocks(page: NotePage): List<TextBlock> =
        textBlockFileStore.loadTextBlocks(page.id)

    override suspend fun loadPageElementBlocks(page: NotePage): List<ElementBlock> =
        elementBlockFileStore.loadElementBlocks(page.id)

    override suspend fun savePageContent(
        page: NotePage,
        strokes: List<Stroke>,
        mathBlocks: List<MathBlock>,
        textBlocks: List<TextBlock>,
        elementBlocks: List<ElementBlock>,
    ) {
        strokeFileStore.saveStrokes(page.strokeFilePath, strokes)
        mathBlockFileStore.saveMathBlocks(page.id, mathBlocks)
        textBlockFileStore.saveTextBlocks(page.id, textBlocks)
        elementBlockFileStore.saveElementBlocks(page.id, elementBlocks)
        val now = System.currentTimeMillis()
        database.withTransaction {
            pageDao.touchUpdatedAt(page.id, now)
            notebookDao.touchUpdatedAt(page.notebookId, now)
        }
    }
}

private fun NotebookWithPageCount.toDomain(): Notebook = Notebook(
    id = id,
    title = title,
    coverColor = coverColor,
    defaultTemplate = defaultTemplate,
    createdAt = createdAt,
    updatedAt = updatedAt,
    pageCount = pageCount,
    isFavorite = isFavorite,
    folderId = folderId,
    isTrashed = isTrashed,
)

private fun NotebookEntity.toDomain(pageCount: Int): Notebook = Notebook(
    id = id,
    title = title,
    coverColor = coverColor,
    defaultTemplate = defaultTemplate,
    createdAt = createdAt,
    updatedAt = updatedAt,
    pageCount = pageCount,
    isFavorite = isFavorite,
    folderId = folderId,
    isTrashed = isTrashed,
)

private fun FolderWithNotebookCount.toDomain(): Folder = Folder(
    id = id,
    name = name,
    color = color,
    createdAt = createdAt,
    parentId = parentId,
    notebookCount = notebookCount,
)

private fun FolderEntity.toDomain(notebookCount: Int): Folder = Folder(
    id = id,
    name = name,
    color = color,
    createdAt = createdAt,
    parentId = parentId,
    notebookCount = notebookCount,
)

private fun BookmarkedPageRow.toDomain(): BookmarkedPageSummary = BookmarkedPageSummary(
    pageId = pageId,
    notebookId = notebookId,
    notebookTitle = notebookTitle,
    notebookCoverColor = notebookCoverColor,
    pageIndex = pageIndex,
    templateType = templateType,
    updatedAt = updatedAt,
)

private fun PageEntity.toDomain(): NotePage = NotePage(
    id = id,
    notebookId = notebookId,
    pageIndex = pageIndex,
    templateType = templateType,
    strokeFilePath = strokeFilePath,
    isBookmarked = isBookmarked,
    updatedAt = updatedAt,
)
