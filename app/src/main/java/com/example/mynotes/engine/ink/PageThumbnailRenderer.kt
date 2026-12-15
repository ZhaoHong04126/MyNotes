package com.example.mynotes.engine.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.core.graphics.withMatrix
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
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
        textBlocks: List<TextBlock> = emptyList(),
        revision: Long = 0L,
    ): Bitmap {
        val key = cacheKey(page, revision)
        getCached(page, revision)?.let { return it }

        val rendered = withContext(Dispatchers.Default) {
            renderThumbnailBitmap(
                template = page.templateType,
                strokes = strokes,
                mathBlocks = mathBlocks,
                textBlocks = textBlocks,
            )
        }
        cache.put(key, rendered)
        return rendered
    }

    companion object {
        const val THUMB_WIDTH_PX = 180
        const val THUMB_HEIGHT_PX = 254 // ~180 / 0.7072f (A4)
        private const val DEFAULT_CACHE_MEMORY_KB = 16 * 1024 // 16 MB

        /**
         * Renders an A4 note page preview compositing in exact page order:
         * 1. White paper + template lines (`BLANK`, `RULED`, `GRID`) or optional [pdfBackground]
         * 2. Committed Jetpack Ink vector [strokes] scaled via [CanvasStrokeRenderer]
         * 3. Rendered [mathBlocks] via `JLatexMathDrawable` fitted to their relative page bounds
         */
        fun renderThumbnailBitmap(
            template: PageTemplate,
            strokes: List<Stroke>,
            mathBlocks: List<MathBlock>,
            textBlocks: List<TextBlock> = emptyList(),
            widthPx: Int = THUMB_WIDTH_PX,
            heightPx: Int = THUMB_HEIGHT_PX,
            pdfBackground: Bitmap? = null,
        ): Bitmap {
            val safeWidth = widthPx.coerceAtLeast(1)
            val safeHeight = heightPx.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            val scaleX = safeWidth / DocumentLayout.PAGE_WIDTH_WORLD
            val scaleY = safeHeight / DocumentLayout.PAGE_HEIGHT_WORLD
            val scale = minOf(scaleX, scaleY)

            // 1. Page background: PDF bitmap (if present) or vector template lines
            if (template == PageTemplate.PDF && pdfBackground != null && !pdfBackground.isRecycled) {
                val destRect = Rect(0, 0, safeWidth, safeHeight)
                val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(pdfBackground, null, destRect, bitmapPaint)
            } else {
                drawTemplate(canvas, template, scale, safeWidth, safeHeight)
            }

            // 2. Vector ink strokes
            if (strokes.isNotEmpty()) {
                val matrix = Matrix().apply { setScale(scale, scale) }
                val strokeRenderer = CanvasStrokeRenderer.create()
                canvas.withMatrix(matrix) {
                    for (stroke in strokes) {
                        strokeRenderer.draw(this, stroke, matrix)
                    }
                }
            }

            // 3. Rendered LaTeX MathBlocks fitted proportionally to their relative page bounds
            for (block in mathBlocks) {
                val drawable = LatexDrawableRenderer.createDrawable(
                    latex = block.latex,
                    textSizePx = block.fontSize.coerceAtLeast(64f),
                    colorArgb = block.textColorArgb,
                    paddingPx = 4,
                    backgroundColorArgb = Color.TRANSPARENT,
                ) ?: continue
                val targetLeft = block.x * scale
                val targetTop = block.y * scale
                val targetWidth = (block.width * scale).coerceAtLeast(4f)
                val targetHeight = (block.height * scale).coerceAtLeast(4f)

                val intrinsicW = drawable.intrinsicWidth.coerceAtLeast(1).toFloat()
                val intrinsicH = drawable.intrinsicHeight.coerceAtLeast(1).toFloat()
                val fitScale = minOf(targetWidth / intrinsicW, targetHeight / intrinsicH)
                val drawnW = intrinsicW * fitScale
                val drawnH = intrinsicH * fitScale
                val offsetX = targetLeft + (targetWidth - drawnW) * 0.5f
                val offsetY = targetTop + (targetHeight - drawnH) * 0.5f

                canvas.save()
                canvas.translate(offsetX, offsetY)
                canvas.scale(fitScale, fitScale)
                drawable.setBounds(0, 0, intrinsicW.toInt(), intrinsicH.toInt())
                drawable.draw(canvas)
                canvas.restore()
            }

            // 4. Printed TextBlocks rendered at relative page coordinates
            if (textBlocks.isNotEmpty()) {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    isSubpixelText = true
                }
                for (block in textBlocks) {
                    if (block.text.isBlank()) continue
                    textPaint.color = block.color
                    textPaint.textSize = (block.fontSize * scale).coerceAtLeast(6f)
                    val left = block.x * scale
                    val top = block.y * scale
                    val maxWidthPx = ((DocumentLayout.PAGE_WIDTH_WORLD - block.x)
                        .coerceAtLeast(block.width) * scale)
                        .toInt()
                        .coerceAtLeast(16)
                    val layout = StaticLayout.Builder
                        .obtain(block.text, 0, block.text.length, textPaint, maxWidthPx)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(0f, 1.15f)
                        .setIncludePad(false)
                        .build()
                    canvas.save()
                    canvas.translate(left, top)
                    layout.draw(canvas)
                    canvas.restore()
                }
            }

            return bitmap
        }

        private fun drawTemplate(
            canvas: Canvas,
            template: PageTemplate,
            scale: Float,
            widthPx: Int,
            heightPx: Int,
        ) {
            when (template) {
                PageTemplate.BLANK, PageTemplate.PDF -> Unit
                PageTemplate.RULED -> {
                    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFD0DCEB.toInt()
                        strokeWidth = (1.6f * scale).coerceAtLeast(0.8f)
                    }
                    val spacing = 56f * scale
                    var y = spacing
                    while (y < heightPx) {
                        canvas.drawLine(0f, y, widthPx.toFloat(), y, linePaint)
                        y += spacing
                    }
                    val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFE7B9B9.toInt()
                        strokeWidth = (2.0f * scale).coerceAtLeast(0.9f)
                    }
                    val marginX = 128f * scale
                    canvas.drawLine(marginX, 0f, marginX, heightPx.toFloat(), marginPaint)
                }
                PageTemplate.GRID -> {
                    val minorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFE6E4DC.toInt()
                        strokeWidth = (1.2f * scale).coerceAtLeast(0.6f)
                    }
                    val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xFFD0CDC2.toInt()
                        strokeWidth = (1.8f * scale).coerceAtLeast(0.9f)
                    }
                    val cell = 40f * scale
                    var col = 0
                    while (col * cell < widthPx) {
                        val x = col * cell
                        canvas.drawLine(
                            x,
                            0f,
                            x,
                            heightPx.toFloat(),
                            if (col % 5 == 0) majorPaint else minorPaint,
                        )
                        col++
                    }
                    var row = 0
                    while (row * cell < heightPx) {
                        val y = row * cell
                        canvas.drawLine(
                            0f,
                            y,
                            widthPx.toFloat(),
                            y,
                            if (row % 5 == 0) majorPaint else minorPaint,
                        )
                        row++
                    }
                }
            }
        }
    }
}
