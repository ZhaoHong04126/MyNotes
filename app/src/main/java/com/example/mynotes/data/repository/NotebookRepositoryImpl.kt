package com.example.mynotes.data.repository

import androidx.ink.strokes.Stroke
import androidx.room.withTransaction
import com.example.mynotes.data.local.AppDatabase
import com.example.mynotes.data.local.MathBlockFileStore
import com.example.mynotes.data.local.NotebookEntity
import com.example.mynotes.data.local.NotebookRepository
import com.example.mynotes.data.local.NotebookWithPageCount
import com.example.mynotes.data.local.PageEntity
import com.example.mynotes.data.local.StrokeFileStore
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.Notebook
import com.example.mynotes.domain.model.PageTemplate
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
) : NotebookRepository {

    private val notebookDao = database.notebookDao()
    private val pageDao = database.pageDao()

    override fun observeNotebooks(): Flow<List<Notebook>> =
        notebookDao.observeNotebooksWithPageCount().map { rows ->
            rows.map(NotebookWithPageCount::toDomain)
        }

    override fun observePages(notebookId: String): Flow<List<NotePage>> =
        pageDao.observePagesForNotebook(notebookId).map { rows ->
            rows.map(PageEntity::toDomain)
        }

    override suspend fun getNotebook(notebookId: String): Notebook? {
        val entity = notebookDao.getById(notebookId) ?: return null
        val pageCount = pageDao.getPagesForNotebook(notebookId).size
        return entity.toDomain(pageCount)
    }

    override suspend fun createNotebook(
        title: String,
        coverColor: Int,
        defaultTemplate: PageTemplate,
    ): Notebook {
        val now = System.currentTimeMillis()
        val notebookId = UUID.randomUUID().toString()
        val firstPageId = UUID.randomUUID().toString()
        val cleanTitle = title.trim().ifEmpty { "Untitled Notebook" }

        val notebookEntity = NotebookEntity(
            id = notebookId,
            title = cleanTitle,
            coverColor = coverColor,
            defaultTemplate = defaultTemplate,
            createdAt = now,
            updatedAt = now,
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

    override suspend fun deleteNotebook(notebookId: String) {
        val pages = pageDao.getPagesForNotebook(notebookId)
        notebookDao.deleteById(notebookId)
        pages.forEach { page ->
            strokeFileStore.deleteStrokes(page.strokeFilePath)
            mathBlockFileStore.deleteMathBlocks(page.id)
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
                val reindexed = remaining.mapIndexed { idx, page ->
                    if (page.pageIndex == idx) page else page.copy(pageIndex = idx)
                }
                pageDao.updateAll(reindexed)
            }
            notebookDao.touchUpdatedAt(notebookId, now)
        }

        targets.forEach { target ->
            strokeFileStore.deleteStrokes(target.strokeFilePath)
            mathBlockFileStore.deleteMathBlocks(target.id)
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

    override suspend fun savePageContent(
        page: NotePage,
        strokes: List<Stroke>,
        mathBlocks: List<MathBlock>,
    ) {
        strokeFileStore.saveStrokes(page.strokeFilePath, strokes)
        mathBlockFileStore.saveMathBlocks(page.id, mathBlocks)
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
)

private fun NotebookEntity.toDomain(pageCount: Int): Notebook = Notebook(
    id = id,
    title = title,
    coverColor = coverColor,
    defaultTemplate = defaultTemplate,
    createdAt = createdAt,
    updatedAt = updatedAt,
    pageCount = pageCount,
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
