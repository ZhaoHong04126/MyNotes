package com.example.mynotes.engine.ink

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.Stroke
import com.example.mynotes.domain.model.ElementBlock
import com.example.mynotes.domain.model.InlineContentSegment
import com.example.mynotes.domain.model.InlineMathContentParser
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.NotePage
import com.example.mynotes.domain.model.PageTemplate
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.elements.BuiltinElementPresets
import com.example.mynotes.engine.ocr.LatexDrawableRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Asynchronous, memory-cached A4 page thumbnail generator for the 2-column sidebar.
 *
 * Uses a bounded access-ordered LRU map (~16 MB, enough for ~80–90 thumbnails at `180x254`) and
 * renders asynchronously on [Dispatchers.Default] so scrolling through 60+ pages remains at 60fps.
 */
class PageThumbnailCache(
    private val maxMemoryKb: Int = DEFAULT_CACHE_MEMORY_KB,
) {
    private val cacheLock = Any()
    private val cache = LinkedHashMap<String, Bitmap>(16, 0.75f, true)
    private var currentMemoryKb: Int = 0

    private fun sizeOfKb(value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)

    fun cacheKey(page: NotePage, revision: Long = 0L): String =
        "${page.id}_${page.updatedAt}_${page.templateType.name}_$revision"

    fun getCached(page: NotePage, revision: Long = 0L): Bitmap? {
        val key = cacheKey(page, revision)
        val bmp = synchronized(cacheLock) { cache[key] }
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun invalidatePage(pageId: String) {
        val prefix = "${pageId}_"
        synchronized(cacheLock) {
            val iterator = cache.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key.startsWith(prefix)) {
                    currentMemoryKb -= sizeOfKb(entry.value)
                    iterator.remove()
                }
            }
            if (currentMemoryKb < 0) currentMemoryKb = 0
        }
    }

    fun clear() {
        synchronized(cacheLock) {
            cache.clear()
            currentMemoryKb = 0
        }
    }

    private fun putCached(key: String, rendered: Bitmap) {
        synchronized(cacheLock) {
            val newSize = sizeOfKb(rendered)
            cache.put(key, rendered)?.let { previous ->
                currentMemoryKb -= sizeOfKb(previous)
            }
            currentMemoryKb += newSize
            val iterator = cache.entries.iterator()
            while (currentMemoryKb > maxMemoryKb && iterator.hasNext()) {
                val eldest = iterator.next()
                if (eldest.key == key && cache.size == 1) break
                currentMemoryKb -= sizeOfKb(eldest.value)
                iterator.remove()
            }
            if (currentMemoryKb < 0) currentMemoryKb = 0
        }
    }

    suspend fun getOrRender(
        page: NotePage,
        strokes: List<Stroke>,
        mathBlocks: List<MathBlock>,
        textBlocks: List<TextBlock> = emptyList(),
        elementBlocks: List<ElementBlock> = emptyList(),
        elementBitmapLoader: ((String?) -> Bitmap?)? = null,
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
                elementBlocks = elementBlocks,
                elementBitmapLoader = elementBitmapLoader,
            )
        }
        putCached(key, rendered)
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
            elementBlocks: List<ElementBlock> = emptyList(),
            elementBitmapLoader: ((String?) -> Bitmap?)? = null,
            widthPx: Int = THUMB_WIDTH_PX,
            heightPx: Int = THUMB_HEIGHT_PX,
            pdfBackground: Bitmap? = null,
        ): Bitmap {
            val safeWidth = widthPx.coerceAtLeast(1)
            val safeHeight = heightPx.coerceAtLeast(1)
            val bitmap = createBitmap(safeWidth, safeHeight)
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
                PageTemplateRenderer.drawPageTemplateOnAndroidCanvas(
                    canvas = canvas,
                    template = template,
                    widthPx = safeWidth,
                    heightPx = safeHeight,
                    scale = scale,
                )
            }

            // 1b. Placed Elements (stickers / math diagrams) rendered right above template & below ink
            if (elementBlocks.isNotEmpty()) {
                val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                for ([_, _, filePath, presetKey, x, y, width, height, rotation] in elementBlocks) {
                    val left = x * scale
                    val top = y * scale
                    val w = (width * scale).coerceAtLeast(2f)
                    val h = (height * scale).coerceAtLeast(2f)
                    canvas.withSave {
                        if (rotation != 0f) {
                            rotate(rotation, left + w * 0.5f, top + h * 0.5f)
                        }
                        translate(left, top)
                        when {
                            !presetKey.isNullOrEmpty() -> {
                                BuiltinElementPresets.drawPreset(this, presetKey, w, h)
                            }
                            !filePath.isNullOrEmpty() -> {
                                val bmp = elementBitmapLoader?.invoke(filePath)
                                if (bmp != null && !bmp.isRecycled) {
                                    drawBitmap(bmp, null, RectF(0f, 0f, w, h), bmpPaint)
                                }
                            }
                        }
                    }
                }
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
            for ([_, _, latex, x, y, width, height, fontSize, textColorArgb] in mathBlocks) {
                val drawable = LatexDrawableRenderer.createDrawable(
                    latex = latex,
                    textSizePx = fontSize.coerceAtLeast(64f),
                    colorArgb = textColorArgb,
                    paddingPx = 4,
                    backgroundColorArgb = Color.TRANSPARENT,
                ) ?: continue
                val targetLeft = x * scale
                val targetTop = y * scale
                val targetWidth = (width * scale).coerceAtLeast(4f)
                val targetHeight = (height * scale).coerceAtLeast(4f)

                val intrinsicW = drawable.intrinsicWidth.coerceAtLeast(1).toFloat()
                val intrinsicH = drawable.intrinsicHeight.coerceAtLeast(1).toFloat()
                val fitScale = minOf(targetWidth / intrinsicW, targetHeight / intrinsicH)
                val drawnW = intrinsicW * fitScale
                val drawnH = intrinsicH * fitScale
                val offsetX = targetLeft + (targetWidth - drawnW) * 0.5f
                val offsetY = targetTop + (targetHeight - drawnH) * 0.5f

                canvas.withTranslation(offsetX, offsetY) {
                    scale(fitScale, fitScale)
                    drawable.setBounds(0, 0, intrinsicW.toInt(), intrinsicH.toInt())
                    drawable.draw(this)
                }
            }

            // 4. Printed TextBlocks & Mixed RichTextMathBlocks rendered at relative page coordinates
            if (textBlocks.isNotEmpty()) {
                val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    isSubpixelText = true
                }
                for (block in textBlocks) {
                    if (block.text.isBlank()) continue
                    val scaledFontPx = (block.fontSize * scale).coerceAtLeast(6f)
                    val left = block.x * scale
                    val top = block.y * scale
                    val maxWidthPx = ((DocumentLayout.PAGE_WIDTH_WORLD - block.x)
                        .coerceAtLeast(block.width) * scale)
                        .toInt()
                        .coerceAtLeast(16)

                    if (InlineMathContentParser.containsInlineMath(block.text)) {
                        drawInlineMathTextBlockOnCanvas(
                            canvas = canvas,
                            block = block,
                            left = left,
                            top = top,
                            maxWidthPx = maxWidthPx.toFloat(),
                            fontSizePx = scaledFontPx,
                            textPaint = textPaint,
                        )
                        continue
                    }

                    textPaint.color = block.color
                    textPaint.textSize = scaledFontPx
                    val styledText: CharSequence = if (block.colorSpans.isEmpty()) {
                        block.text
                    } else {
                        SpannableString(block.text).apply {
                            for ([start, end, colorArgb] in block.colorSpans) {
                                val s = start.coerceIn(0, length)
                                val e = end.coerceIn(0, length)
                                if (e > s) {
                                    setSpan(
                                        ForegroundColorSpan(colorArgb),
                                        s,
                                        e,
                                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                                    )
                                }
                            }
                        }
                    }
                    val layout = StaticLayout.Builder
                        .obtain(styledText, 0, styledText.length, textPaint, maxWidthPx)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(0f, 1.15f)
                        .setIncludePad(false)
                        .build()
                    canvas.withTranslation(left, top) {
                        layout.draw(this)
                    }
                }
            }

            return bitmap
        }

        private fun drawInlineMathTextBlockOnCanvas(
            canvas: Canvas,
            block: TextBlock,
            left: Float,
            top: Float,
            maxWidthPx: Float,
            fontSizePx: Float,
            textPaint: TextPaint,
        ) {
            val lines = InlineMathContentParser.parseLines(block.text)
            if (lines.isEmpty()) return

            textPaint.textSize = fontSizePx
            val fontMetrics = textPaint.fontMetrics
            val textRowHeight = (fontMetrics.descent - fontMetrics.ascent).coerceAtLeast(fontSizePx)
            val renderMathSizePx = (fontSizePx * 3f).coerceIn(48f, 128f)
            val mathOpticalScale = (fontSizePx * 1.06f) / renderMathSizePx

            var cursorY = top
            for (lineSegments in lines) {
                if (lineSegments.isEmpty()) {
                    cursorY += textRowHeight * 1.2f
                    continue
                }
                // Measure line items so text and inline LaTeX align cleanly on the vertical center
                data class MeasuredItem(
                    val segment: InlineContentSegment,
                    val colorArgb: Int,
                    val widthPx: Float,
                    val heightPx: Float,
                    val drawable: ru.noties.jlatexmath.JLatexMathDrawable? = null,
                )

                val measured = lineSegments.map { seg ->
                    val segColor = InlineMathContentParser.resolveSegmentColorArgb(
                        segment = seg,
                        defaultColorArgb = block.color,
                        colorSpans = block.colorSpans,
                    )
                    when (seg) {
                        is InlineContentSegment.Text -> {
                            val w = textPaint.measureText(seg.text)
                            MeasuredItem(seg, segColor, w, textRowHeight)
                        }
                        is InlineContentSegment.Math -> {
                            val d = LatexDrawableRenderer.createDrawable(
                                latex = seg.latex,
                                textSizePx = renderMathSizePx,
                                colorArgb = segColor,
                                paddingPx = 2,
                                backgroundColorArgb = Color.TRANSPARENT,
                            )
                            if (d != null) {
                                val w = d.intrinsicWidth.coerceAtLeast(1) * mathOpticalScale
                                val h = d.intrinsicHeight.coerceAtLeast(1) * mathOpticalScale
                                MeasuredItem(seg, segColor, w, h, d)
                            } else {
                                val fallback = "$${seg.latex}$"
                                MeasuredItem(seg, segColor, textPaint.measureText(fallback), textRowHeight)
                            }
                        }
                    }
                }

                val rowHeight = measured.maxOfOrNull { it.heightPx }?.coerceAtLeast(textRowHeight) ?: textRowHeight
                var cursorX = left
                val maxRight = left + maxWidthPx

                for ([segment, colorArgb, widthPx, heightPx, drawable] in measured) {
                    if (cursorX > left && cursorX + widthPx > maxRight) {
                        cursorY += rowHeight * 1.18f
                        cursorX = left
                    }
                    when (segment) {
                        is InlineContentSegment.Text -> {
                            textPaint.color = colorArgb
                            val baselineY = cursorY + (rowHeight - textRowHeight) * 0.5f - fontMetrics.ascent
                            canvas.drawText(segment.text, cursorX, baselineY, textPaint)
                        }
                        is InlineContentSegment.Math -> {
                            if (drawable != null) {
                                val drawTop = cursorY + (rowHeight - heightPx) * 0.5f
                                canvas.withTranslation(cursorX, drawTop) {
                                    scale(mathOpticalScale, mathOpticalScale)
                                    drawable.setBounds(
                                        0,
                                        0,
                                        drawable.intrinsicWidth.coerceAtLeast(1),
                                        drawable.intrinsicHeight.coerceAtLeast(1),
                                    )
                                    drawable.draw(this)
                                }
                            } else {
                                textPaint.color = colorArgb
                                val baselineY = cursorY + (rowHeight - textRowHeight) * 0.5f - fontMetrics.ascent
                                canvas.drawText("$${segment.latex}$", cursorX, baselineY, textPaint)
                            }
                        }
                    }
                    cursorX += widthPx
                }

                cursorY += rowHeight * 1.18f
            }
        }
    }
}
