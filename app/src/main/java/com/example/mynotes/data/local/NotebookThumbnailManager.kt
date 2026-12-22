package com.example.mynotes.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.PageThumbnailCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * Generates, caches on disk (`context.filesDir/thumbnails/notebook_{notebookId}.png`), and
 * reactively publishes revision signals for each notebook's Page 1 content preview.
 *
 * All Bitmap rendering runs on [Dispatchers.Default] and all disk I/O / PNG decoding runs on
 * [Dispatchers.IO] so the main UI thread is never blocked.
 */
class NotebookThumbnailManager(
    context: Context,
    private val backgroundScope: CoroutineScope,
    private val elementBitmapLoader: ((String?) -> Bitmap?)? = null,
) {
    private val thumbnailsDir: File = File(context.filesDir, THUMBNAILS_DIR_NAME)

    // Bounded in-memory LRU cache (~20 MB, holds ~20+ 400x566 ARGB_8888 previews for instant UI display)
    private val memoryCache = object : LruCache<String, Bitmap>(MEMORY_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    // Per-notebook mutex preventing concurrent read/write races on the same PNG file
    private val notebookLocks = ConcurrentHashMap<String, Mutex>()
    private val revisionCounter = AtomicLong(1L)

    private val _thumbnailRevisions = MutableStateFlow<Map<String, Long>>(emptyMap())

    /**
     * Emits monotonic revision tokens per `notebookId` whenever a thumbnail is created or updated,
     * triggering immediate Compose recomposition on `HomeScreen`.
     */
    val thumbnailRevisions: StateFlow<Map<String, Long>> = _thumbnailRevisions.asStateFlow()

    fun thumbnailFile(notebookId: String): File =
        File(thumbnailsDir, "notebook_${sanitizeFileId(notebookId)}.png")

    /**
     * Synchronous fast-path memory cache lookup for frame-0 Compose initial state (no disk I/O).
     */
    fun getCachedInMemory(notebookId: String): Bitmap? {
        val bmp = memoryCache.get(notebookId)
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    /**
     * Renders Page 1 of [notebookId] on [Dispatchers.Default], writes it atomically to disk on
     * [Dispatchers.IO], updates the in-memory cache, and emits a new revision token.
     */
    suspend fun generateAndSave(
        notebookId: String,
        firstPage: NotePage,
        strokes: List<Stroke>,
        mathBlocks: List<MathBlock>,
        textBlocks: List<TextBlock> = emptyList(),
        elementBlocks: List<ElementBlock> = emptyList(),
    ): Bitmap {
        val lock = lockFor(notebookId)
        return lock.withLock {
            val pdfBg = if (firstPage.templateType == PageTemplate.PDF && !firstPage.pdfAssetPath.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    renderPdfPageIfAvailable(
                        pdfPath = firstPage.pdfAssetPath,
                        pdfPageIndex = firstPage.pdfPageIndex ?: 0,
                        heightPx = PREVIEW_HEIGHT_PX,
                    )
                }
            } else {
                null
            }

            val rendered = try {
                withContext(Dispatchers.Default) {
                    PageThumbnailCache.renderThumbnailBitmap(
                        template = firstPage.templateType,
                        strokes = strokes,
                        mathBlocks = mathBlocks,
                        textBlocks = textBlocks,
                        elementBlocks = elementBlocks,
                        elementBitmapLoader = elementBitmapLoader,
                        widthPx = PREVIEW_WIDTH_PX,
                        heightPx = PREVIEW_HEIGHT_PX,
                        pdfBackground = pdfBg,
                    )
                }
            } finally {
                pdfBg?.recycle()
            }

            withContext(Dispatchers.IO) {
                writeBitmapAtomically(thumbnailFile(notebookId), rendered)
            }

            memoryCache.put(notebookId, rendered)
            bumpRevision(notebookId)
            rendered
        }
    }

    /**
     * Loads a notebook's cached Page 1 preview off the main thread. If no PNG exists on disk yet
     * (e.g., for notebooks created before this feature), lazily generates and caches it from Page 1's
     * persisted `.ink` and `.math.json` files.
     */
    suspend fun loadOrGenerateThumbnail(
        notebookId: String,
        repository: NotebookRepository,
    ): Bitmap? {
        getCachedInMemory(notebookId)?.let { return it }

        val targetFile = thumbnailFile(notebookId)
        val decoded = withContext(Dispatchers.IO) {
            if (targetFile.exists() && targetFile.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(targetFile.absolutePath) }.getOrNull()
            } else {
                null
            }
        }
        if (decoded != null) {
            memoryCache.put(notebookId, decoded)
            return decoded
        }

        // Lazy fallback generation for existing notebooks without a cached PNG
        return generateFromRepository(notebookId, repository)
    }

    /**
     * Asynchronously refreshes a notebook's Page 1 thumbnail from [repository] on [backgroundScope].
     * Useful when creating a notebook, changing Page 1's template, deleting Page 1, or reordering pages.
     */
    fun scheduleRefreshFromRepository(
        notebookId: String,
        repository: NotebookRepository,
    ) {
        backgroundScope.launch {
            try {
                generateFromRepository(notebookId, repository)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort background refresh
            }
        }
    }

    /**
     * Deletes the cached PNG on disk and evicts the memory cache entry when a notebook is
     * permanently deleted.
     */
    fun deleteThumbnail(notebookId: String) {
        memoryCache.remove(notebookId)
        _thumbnailRevisions.update { it - notebookId }
        backgroundScope.launch(Dispatchers.IO) {
            val lock = lockFor(notebookId)
            lock.withLock {
                val file = thumbnailFile(notebookId)
                if (file.exists()) {
                    file.delete()
                }
                val tmp = File(file.parentFile, "${file.name}.tmp")
                if (tmp.exists()) {
                    tmp.delete()
                }
            }
            notebookLocks.remove(notebookId)
        }
    }

    private suspend fun generateFromRepository(
        notebookId: String,
        repository: NotebookRepository,
    ): Bitmap? {
        val firstPage = repository.getFirstPage(notebookId) ?: return null
        val strokes = repository.loadPageStrokes(firstPage)
        val mathBlocks = repository.loadPageMathBlocks(firstPage)
        val textBlocks = repository.loadPageTextBlocks(firstPage)
        val elementBlocks = repository.loadPageElementBlocks(firstPage)
        return generateAndSave(
            notebookId = notebookId,
            firstPage = firstPage,
            strokes = strokes,
            mathBlocks = mathBlocks,
            textBlocks = textBlocks,
            elementBlocks = elementBlocks,
        )
    }

    private fun writeBitmapAtomically(targetFile: File, bitmap: Bitmap) {
        val parent = targetFile.parentFile ?: thumbnailsDir
        if (!parent.exists()) {
            parent.mkdirs()
        }
        val tempFile = File(parent, "${targetFile.name}.tmp")
        FileOutputStream(tempFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            fos.flush()
            fos.fd.sync()
        }
        if (targetFile.exists() && !tempFile.renameTo(targetFile)) {
            targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } else if (!targetFile.exists()) {
            tempFile.renameTo(targetFile)
        }
    }

    private fun renderPdfPageIfAvailable(
        pdfPath: String,
        pdfPageIndex: Int,
        heightPx: Int,
    ): Bitmap? {
        val file = File(pdfPath)
        if (!file.exists()) return null
        return runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pdfPageIndex !in 0 until renderer.pageCount) return@runCatching null
                    renderer.openPage(pdfPageIndex).use { page ->
                        val bmp = createBitmap(PREVIEW_WIDTH_PX, heightPx)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    private fun bumpRevision(notebookId: String) {
        val next = revisionCounter.incrementAndGet()
        _thumbnailRevisions.update { it + (notebookId to next) }
    }

    private fun lockFor(notebookId: String): Mutex =
        notebookLocks.computeIfAbsent(notebookId) { Mutex() }

    private fun sanitizeFileId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9_-]"), "_")

    companion object {
        private const val THUMBNAILS_DIR_NAME = "thumbnails"
        const val PREVIEW_WIDTH_PX = 400
        val PREVIEW_HEIGHT_PX: Int =
            (PREVIEW_WIDTH_PX * (DocumentLayout.PAGE_HEIGHT_WORLD / DocumentLayout.PAGE_WIDTH_WORLD)).roundToInt()
        private const val MEMORY_CACHE_KB = 20 * 1024 // 20 MB
    }
}
