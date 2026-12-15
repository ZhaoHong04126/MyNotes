package com.example.mynotes.engine.ink

import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.mynotes.domain.model.PageTemplate

/**
 * Single source of truth for rendering all 12 vector [PageTemplate] styles consistently across:
 * 1. Live Compose `Canvas` (`InkCanvasContainer`)
 * 2. Miniature visual A4 preview cards (`PageTemplatePicker`)
 * 3. Off-screen Android `Canvas` bitmaps (`PageThumbnailRenderer` & `NotebookThumbnailManager`)
 */
object PageTemplateRenderer {
    // Ruled line spacings in A4 page world units (1000 x 1414)
    private const val RULED_NARROW_SPACING = 38f
    private const val RULED_NORMAL_SPACING = 56f
    private const val RULED_WIDE_SPACING = 78f

    // Grid cell spacings in A4 page world units
    private const val GRID_NARROW_CELL = 26f
    private const val GRID_NORMAL_CELL = 40f
    private const val GRID_WIDE_CELL = 64f

    // Dot grid spacings in A4 page world units
    private const val DOT_NARROW_SPACING = 28f
    private const val DOT_NORMAL_SPACING = 44f
    private const val DOT_WIDE_SPACING = 66f

    // Ruled margin & Cornell layout guides in A4 page world units
    private const val MARGIN_X = 128f
    private const val CORNELL_HEADER_Y = 148f
    private const val CORNELL_CUE_X = 265f
    private const val CORNELL_SUMMARY_Y = 1170f
    private const val CORNELL_LINE_SPACING = 52f

    // Palette
    private const val RULED_LINE_ARGB = 0xFFD5E0EE.toInt()
    private const val MARGIN_RED_ARGB = 0xFFE8B0B0.toInt()
    private const val GRID_MINOR_ARGB = 0xFFE6E4DC.toInt()
    private const val GRID_MAJOR_ARGB = 0xFFCECBC0.toInt()
    private const val DOT_ARGB = 0xFFB8C0CC.toInt()
    private const val CORNELL_DIVIDER_ARGB = 0xFF9EB0C6.toInt()

    /**
     * Draws [template] onto a Jetpack Compose [DrawScope] inside the rectangle
     * `[topLeft.x .. topLeft.x + pageWidthPx, topLeft.y .. topLeft.y + pageHeightPx]`.
     * Caller should clip to the sheet bounds.
     */
    fun DrawScope.drawPageTemplate(
        template: PageTemplate,
        topLeft: Offset,
        pageWidthPx: Float,
        pageHeightPx: Float,
        isMiniaturePreview: Boolean = false,
    ) {
        val scale = pageWidthPx / DocumentLayout.PAGE_WIDTH_WORLD
        if (scale <= 0f) return

        val minStepPx = if (isMiniaturePreview) 2.2f else 5f
        val maxX = topLeft.x + pageWidthPx
        val maxY = topLeft.y + pageHeightPx

        when (template) {
            PageTemplate.BLANK, PageTemplate.PDF -> Unit

            PageTemplate.RULED -> drawRuledCompose(
                topLeft = topLeft,
                maxX = maxX,
                maxY = maxY,
                spacingPx = RULED_NORMAL_SPACING * scale,
                scale = scale,
                minStepPx = minStepPx,
                withRedMargin = false,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.RULED_NARROW -> drawRuledCompose(
                topLeft = topLeft,
                maxX = maxX,
                maxY = maxY,
                spacingPx = RULED_NARROW_SPACING * scale,
                scale = scale,
                minStepPx = minStepPx,
                withRedMargin = false,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.RULED_WIDE -> drawRuledCompose(
                topLeft = topLeft,
                maxX = maxX,
                maxY = maxY,
                spacingPx = RULED_WIDE_SPACING * scale,
                scale = scale,
                minStepPx = minStepPx,
                withRedMargin = false,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.RULED_MARGIN -> drawRuledCompose(
                topLeft = topLeft,
                maxX = maxX,
                maxY = maxY,
                spacingPx = RULED_NORMAL_SPACING * scale,
                scale = scale,
                minStepPx = minStepPx,
                withRedMargin = true,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.GRID -> drawGridCompose(
                topLeft = topLeft,
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                cellPx = GRID_NORMAL_CELL * scale,
                scale = scale,
                minStepPx = minStepPx,
                majorEvery = 5,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.GRID_NARROW -> drawGridCompose(
                topLeft = topLeft,
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                cellPx = GRID_NARROW_CELL * scale,
                scale = scale,
                minStepPx = minStepPx,
                majorEvery = 0,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.GRID_WIDE -> drawGridCompose(
                topLeft = topLeft,
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                cellPx = GRID_WIDE_CELL * scale,
                scale = scale,
                minStepPx = minStepPx,
                majorEvery = 0,
                isMiniature = isMiniaturePreview,
            )

            PageTemplate.DOT -> drawDotsCompose(
                topLeft = topLeft,
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                spacingPx = DOT_NORMAL_SPACING * scale,
                dotRadiusPx = if (isMiniaturePreview) 0.9f else (2.1f * scale).coerceIn(1.1f, 4.2f),
                minStepPx = minStepPx,
            )

            PageTemplate.DOT_NARROW -> drawDotsCompose(
                topLeft = topLeft,
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                spacingPx = DOT_NARROW_SPACING * scale,
                dotRadiusPx = if (isMiniaturePreview) 0.7f else (1.7f * scale).coerceIn(0.95f, 3.4f),
                minStepPx = minStepPx,
            )

            PageTemplate.DOT_WIDE -> drawDotsCompose(
                topLeft = topLeft,
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                spacingPx = DOT_WIDE_SPACING * scale,
                dotRadiusPx = if (isMiniaturePreview) 1.05f else (2.4f * scale).coerceIn(1.25f, 4.8f),
                minStepPx = minStepPx,
            )

            PageTemplate.CORNELL -> drawCornellCompose(
                topLeft = topLeft,
                maxX = maxX,
                maxY = maxY,
                scale = scale,
                minStepPx = minStepPx,
                isMiniature = isMiniaturePreview,
            )
        }
    }

    /**
     * Draws [template] onto an Android [Canvas] sized `widthPx x heightPx` (for page thumbnails
     * and HomeScreen first-page previews).
     */
    fun drawPageTemplateOnAndroidCanvas(
        canvas: Canvas,
        template: PageTemplate,
        widthPx: Int,
        heightPx: Int,
        scale: Float,
    ) {
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()

        when (template) {
            PageTemplate.BLANK, PageTemplate.PDF -> Unit

            PageTemplate.RULED -> drawRuledAndroid(canvas, w, h, RULED_NORMAL_SPACING * scale, scale, withRedMargin = false)
            PageTemplate.RULED_NARROW -> drawRuledAndroid(canvas, w, h, RULED_NARROW_SPACING * scale, scale, withRedMargin = false)
            PageTemplate.RULED_WIDE -> drawRuledAndroid(canvas, w, h, RULED_WIDE_SPACING * scale, scale, withRedMargin = false)
            PageTemplate.RULED_MARGIN -> drawRuledAndroid(canvas, w, h, RULED_NORMAL_SPACING * scale, scale, withRedMargin = true)

            PageTemplate.GRID -> drawGridAndroid(canvas, w, h, GRID_NORMAL_CELL * scale, scale, majorEvery = 5)
            PageTemplate.GRID_NARROW -> drawGridAndroid(canvas, w, h, GRID_NARROW_CELL * scale, scale, majorEvery = 0)
            PageTemplate.GRID_WIDE -> drawGridAndroid(canvas, w, h, GRID_WIDE_CELL * scale, scale, majorEvery = 0)

            PageTemplate.DOT -> drawDotsAndroid(canvas, w, h, DOT_NORMAL_SPACING * scale, (2.1f * scale).coerceAtLeast(0.85f))
            PageTemplate.DOT_NARROW -> drawDotsAndroid(canvas, w, h, DOT_NARROW_SPACING * scale, (1.7f * scale).coerceAtLeast(0.7f))
            PageTemplate.DOT_WIDE -> drawDotsAndroid(canvas, w, h, DOT_WIDE_SPACING * scale, (2.4f * scale).coerceAtLeast(0.95f))

            PageTemplate.CORNELL -> drawCornellAndroid(canvas, w, h, scale)
        }
    }

    // --- Compose DrawScope Helpers ---

    private fun DrawScope.drawRuledCompose(
        topLeft: Offset,
        maxX: Float,
        maxY: Float,
        spacingPx: Float,
        scale: Float,
        minStepPx: Float,
        withRedMargin: Boolean,
        isMiniature: Boolean,
    ) {
        if (spacingPx < minStepPx) return
        val stroke = if (isMiniature) 0.75f else (1.15f * scale).coerceIn(0.8f, 2.8f)
        val lineColor = Color(RULED_LINE_ARGB)
        var y = topLeft.y + spacingPx
        while (y < maxY) {
            drawLine(
                color = lineColor,
                start = Offset(topLeft.x, y),
                end = Offset(maxX, y),
                strokeWidth = stroke,
            )
            y += spacingPx
        }
        if (withRedMargin) {
            val marginX = topLeft.x + MARGIN_X * scale
            drawLine(
                color = Color(MARGIN_RED_ARGB),
                start = Offset(marginX, topLeft.y),
                end = Offset(marginX, maxY),
                strokeWidth = if (isMiniature) 1.0f else (1.4f * scale).coerceIn(1f, 3f),
            )
        }
    }

    private fun DrawScope.drawGridCompose(
        topLeft: Offset,
        pageWidthPx: Float,
        pageHeightPx: Float,
        cellPx: Float,
        scale: Float,
        minStepPx: Float,
        majorEvery: Int,
        isMiniature: Boolean,
    ) {
        if (cellPx < minStepPx) return
        val minorStroke = if (isMiniature) 0.6f else (0.9f * scale).coerceIn(0.6f, 2.0f)
        val majorStroke = if (isMiniature) 0.9f else (1.35f * scale).coerceIn(1.0f, 2.8f)
        val minorColor = Color(GRID_MINOR_ARGB)
        val majorColor = Color(GRID_MAJOR_ARGB)

        var col = 1
        while (col * cellPx < pageWidthPx) {
            val x = topLeft.x + col * cellPx
            val isMajor = majorEvery > 0 && col % majorEvery == 0
            drawLine(
                color = if (isMajor) majorColor else minorColor,
                start = Offset(x, topLeft.y),
                end = Offset(x, topLeft.y + pageHeightPx),
                strokeWidth = if (isMajor) majorStroke else minorStroke,
            )
            col++
        }

        var row = 1
        while (row * cellPx < pageHeightPx) {
            val y = topLeft.y + row * cellPx
            val isMajor = majorEvery > 0 && row % majorEvery == 0
            drawLine(
                color = if (isMajor) majorColor else minorColor,
                start = Offset(topLeft.x, y),
                end = Offset(topLeft.x + pageWidthPx, y),
                strokeWidth = if (isMajor) majorStroke else minorStroke,
            )
            row++
        }
    }

    private fun DrawScope.drawDotsCompose(
        topLeft: Offset,
        pageWidthPx: Float,
        pageHeightPx: Float,
        spacingPx: Float,
        dotRadiusPx: Float,
        minStepPx: Float,
    ) {
        if (spacingPx < minStepPx) return
        val dotColor = Color(DOT_ARGB)
        var y = topLeft.y + spacingPx
        val maxY = topLeft.y + pageHeightPx - spacingPx * 0.35f
        val maxX = topLeft.x + pageWidthPx - spacingPx * 0.35f
        while (y < maxY) {
            var x = topLeft.x + spacingPx
            while (x < maxX) {
                drawCircle(
                    color = dotColor,
                    radius = dotRadiusPx,
                    center = Offset(x, y),
                )
                x += spacingPx
            }
            y += spacingPx
        }
    }

    private fun DrawScope.drawCornellCompose(
        topLeft: Offset,
        maxX: Float,
        maxY: Float,
        scale: Float,
        minStepPx: Float,
        isMiniature: Boolean,
    ) {
        val headerY = topLeft.y + CORNELL_HEADER_Y * scale
        val cueX = topLeft.x + CORNELL_CUE_X * scale
        val summaryY = topLeft.y + CORNELL_SUMMARY_Y * scale
        val spacingPx = CORNELL_LINE_SPACING * scale

        val ruleStroke = if (isMiniature) 0.65f else (1.05f * scale).coerceIn(0.75f, 2.4f)
        val dividerStroke = if (isMiniature) 1.0f else (1.6f * scale).coerceIn(1.1f, 3.2f)

        // Notes body ruled lines (right of cue column, between header and summary)
        if (spacingPx >= minStepPx) {
            val ruleColor = Color(RULED_LINE_ARGB)
            var y = headerY + spacingPx
            while (y < summaryY) {
                drawLine(
                    color = ruleColor,
                    start = Offset(cueX, y),
                    end = Offset(maxX, y),
                    strokeWidth = ruleStroke,
                )
                y += spacingPx
            }
            // Summary section ruled lines
            var sy = summaryY + spacingPx
            while (sy < maxY) {
                drawLine(
                    color = ruleColor,
                    start = Offset(topLeft.x, sy),
                    end = Offset(maxX, sy),
                    strokeWidth = ruleStroke,
                )
                sy += spacingPx
            }
        }

        val dividerColor = Color(CORNELL_DIVIDER_ARGB)
        // Top header horizontal line
        drawLine(
            color = dividerColor,
            start = Offset(topLeft.x, headerY),
            end = Offset(maxX, headerY),
            strokeWidth = dividerStroke,
        )
        // Bottom summary horizontal line
        drawLine(
            color = dividerColor,
            start = Offset(topLeft.x, summaryY),
            end = Offset(maxX, summaryY),
            strokeWidth = dividerStroke,
        )
        // Red vertical cue-column divider
        drawLine(
            color = Color(MARGIN_RED_ARGB),
            start = Offset(cueX, headerY),
            end = Offset(cueX, summaryY),
            strokeWidth = dividerStroke,
        )
    }

    // --- Android Canvas Helpers ---

    private fun drawRuledAndroid(
        canvas: Canvas,
        w: Float,
        h: Float,
        spacingPx: Float,
        scale: Float,
        withRedMargin: Boolean,
    ) {
        if (spacingPx < 2f) return
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RULED_LINE_ARGB
            strokeWidth = (1.6f * scale).coerceAtLeast(0.75f)
        }
        var y = spacingPx
        while (y < h) {
            canvas.drawLine(0f, y, w, y, linePaint)
            y += spacingPx
        }
        if (withRedMargin) {
            val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = MARGIN_RED_ARGB
                strokeWidth = (2.0f * scale).coerceAtLeast(0.9f)
            }
            val marginX = MARGIN_X * scale
            canvas.drawLine(marginX, 0f, marginX, h, marginPaint)
        }
    }

    private fun drawGridAndroid(
        canvas: Canvas,
        w: Float,
        h: Float,
        cellPx: Float,
        scale: Float,
        majorEvery: Int,
    ) {
        if (cellPx < 2f) return
        val minorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GRID_MINOR_ARGB
            strokeWidth = (1.2f * scale).coerceAtLeast(0.55f)
        }
        val majorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GRID_MAJOR_ARGB
            strokeWidth = (1.8f * scale).coerceAtLeast(0.85f)
        }
        var col = 1
        while (col * cellPx < w) {
            val x = col * cellPx
            val isMajor = majorEvery > 0 && col % majorEvery == 0
            canvas.drawLine(x, 0f, x, h, if (isMajor) majorPaint else minorPaint)
            col++
        }
        var row = 1
        while (row * cellPx < h) {
            val y = row * cellPx
            val isMajor = majorEvery > 0 && row % majorEvery == 0
            canvas.drawLine(0f, y, w, y, if (isMajor) majorPaint else minorPaint)
            row++
        }
    }

    private fun drawDotsAndroid(
        canvas: Canvas,
        w: Float,
        h: Float,
        spacingPx: Float,
        dotRadiusPx: Float,
    ) {
        if (spacingPx < 2f) return
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DOT_ARGB
            style = Paint.Style.FILL
        }
        var y = spacingPx
        while (y < h - spacingPx * 0.35f) {
            var x = spacingPx
            while (x < w - spacingPx * 0.35f) {
                canvas.drawCircle(x, y, dotRadiusPx, dotPaint)
                x += spacingPx
            }
            y += spacingPx
        }
    }

    private fun drawCornellAndroid(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
    ) {
        val headerY = CORNELL_HEADER_Y * scale
        val cueX = CORNELL_CUE_X * scale
        val summaryY = CORNELL_SUMMARY_Y * scale
        val spacingPx = CORNELL_LINE_SPACING * scale

        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RULED_LINE_ARGB
            strokeWidth = (1.4f * scale).coerceAtLeast(0.7f)
        }
        if (spacingPx >= 2f) {
            var y = headerY + spacingPx
            while (y < summaryY) {
                canvas.drawLine(cueX, y, w, y, rulePaint)
                y += spacingPx
            }
            var sy = summaryY + spacingPx
            while (sy < h) {
                canvas.drawLine(0f, sy, w, sy, rulePaint)
                sy += spacingPx
            }
        }

        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = CORNELL_DIVIDER_ARGB
            strokeWidth = (2.0f * scale).coerceAtLeast(1.0f)
        }
        canvas.drawLine(0f, headerY, w, headerY, dividerPaint)
        canvas.drawLine(0f, summaryY, w, summaryY, dividerPaint)

        val cuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MARGIN_RED_ARGB
            strokeWidth = (2.0f * scale).coerceAtLeast(1.0f)
        }
        canvas.drawLine(cueX, headerY, cueX, summaryY, cuePaint)
    }
}
