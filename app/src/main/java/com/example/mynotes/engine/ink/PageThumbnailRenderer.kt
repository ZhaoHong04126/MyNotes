package com.example.mynotes.engine.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.util.LruCache
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Asynchronous, memory-cached A4 page thumbnail generator for the 2-column sidebar.
 *
 * Uses a bounded [LruCache] (~16 MB, enough for ~80–90 thumbnails at `180x254`) and renders
 * asynchronously on [Dispatchers.Default] so scrolling through 60+ pages remains at 60fps.
 */
class PageThumbnailCache(
    maxMemoryKb: Int = DEFAULT_CACHE_MEMORY_KB,
) {
    private val cache = object : LruCache<String, Bitmap>(maxMemoryKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun cacheKey(page: NotePage, revision: Long = 0L): String =
        "${page.id}_${page.updatedAt}_${page.templateType.name}_$revision"

    fun getCached(page: NotePage, revision: Long = 0L): Bitmap? {
        val bmp = cache.get(cacheKey(page, revision))
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun invalidatePage(pageId: String) {
        val snapshot = cache.snapshot()
        val prefix = "${pageId}_"
        for (key in snapshot.keys) {
            if (key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }

    fun clear() {
        cache.evictAll()
    }

    suspend fun getOrRender(
        page: NotePage,
        strokes: List<Stroke>,
        mathBlocks: List<MathBlock>,
        revision: Long = 0L,
    ): Bitmap {
        val key = cacheKey(page, revision)
        getCached(page, revision)?.let { return it }

        val rendered = withContext(Dispatchers.Default) {
            renderThumbnailBitmap(
                template = page.templateType,
                strokes = strokes,
                mathBlocks = mathBlocks,
            )
        }
        cache.put(key, rendered)
        return rendered
    }

    companion object {
        const val THUMB_WIDTH_PX = 180
        const val THUMB_HEIGHT_PX = 254 // ~180 / 0.7072f (A4)
        private const val DEFAULT_CACHE_MEMORY_KB = 16 * 1024 // 16 MB

        fun renderThumbnailBitmap(
            template: PageTemplate,
            strokes: List<Stroke>,
            mathBlocks: List<MathBlock>,
        ): Bitmap {
            val bitmap = Bitmap.createBitmap(THUMB_WIDTH_PX, THUMB_HEIGHT_PX, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val scaleX = THUMB_WIDTH_PX / DocumentLayout.PAGE_WIDTH_WORLD
            val scaleY = THUMB_HEIGHT_PX / DocumentLayout.PAGE_HEIGHT_WORLD
            val scale = minOf(scaleX, scaleY)

            // 1. Miniature template background
            drawTemplate(canvas, template, scale)

            // 2. Miniature vector strokes
            if (strokes.isNotEmpty()) {
                val matrix = Matrix().apply { setScale(scale, scale) }
                val strokeRenderer = CanvasStrokeRenderer.create()
                canvas.withMatrix(matrix) {
                    for (stroke in strokes) {
                        strokeRenderer.draw(this, stroke, matrix)
                    }
                }
            }

            // 3. Miniature MathBlock previews
            for (block in mathBlocks) {
                val drawable = LatexDrawableRenderer.createDrawable(
                    latex = block.latex,
                    textSizePx = (block.fontSize * scale).coerceAtLeast(10f),
                    colorArgb = block.textColorArgb,
                    paddingPx = 1,
                    backgroundColorArgb = Color.TRANSPARENT,
                ) ?: continue
                val left = (block.x * scale).toInt()
                val top = (block.y * scale).toInt()
                val right = ((block.x + block.width) * scale).toInt().coerceAtLeast(left + 4)
                val bottom = ((block.y + block.height) * scale).toInt().coerceAtLeast(top + 4)
                drawable.setBounds(left, top, right, bottom)
                drawable.draw(canvas)
            }

            return bitmap
        }

        private fun drawTemplate(canvas: Canvas, template: PageTemplate, scale: Float) {
            when (template) {
                PageTemplate.BLANK, PageTemplate.PDF -> Unit
                PageTemplate.RULED -> {
                    val linePaint = Paint().apply {
                        color = 0xFFD0DCEB.toInt()
                        strokeWidth = 0.8f
                    }
                    val spacing = 56f * scale
                    var y = spacing
                    while (y < THUMB_HEIGHT_PX) {
                        canvas.drawLine(0f, y, THUMB_WIDTH_PX.toFloat(), y, linePaint)
                        y += spacing
                    }
                    val marginPaint = Paint().apply {
                        color = 0xFFE7B9B9.toInt()
                        strokeWidth = 0.9f
                    }
                    val marginX = 128f * scale
                    canvas.drawLine(marginX, 0f, marginX, THUMB_HEIGHT_PX.toFloat(), marginPaint)
                }
                PageTemplate.GRID -> {
                    val minorPaint = Paint().apply {
                        color = 0xFFE6E4DC.toInt()
                        strokeWidth = 0.6f
                    }
                    val majorPaint = Paint().apply {
                        color = 0xFFD0CDC2.toInt()
                        strokeWidth = 0.9f
                    }
                    val cell = 40f * scale
                    var col = 0
                    while (col * cell < THUMB_WIDTH_PX) {
                        val x = col * cell
                        canvas.drawLine(x, 0f, x, THUMB_HEIGHT_PX.toFloat(), if (col % 5 == 0) majorPaint else minorPaint)
                        col++
                    }
                    var row = 0
                    while (row * cell < THUMB_HEIGHT_PX) {
                        val y = row * cell
                        canvas.drawLine(0f, y, THUMB_WIDTH_PX.toFloat(), y, if (row % 5 == 0) majorPaint else minorPaint)
                        row++
                    }
                }
            }
        }
    }
}
