package com.example.mynotes.engine.ocr

import com.example.mynotes.data.local.MathBlockJsonCodec
import com.example.mynotes.data.local.TextBlockJsonCodec
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.WorldBounds
import com.example.mynotes.engine.ink.WorldPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4LassoAndMathTest {

    @Test
    fun pointInPolygonDetectsInteriorAndExteriorPoints() {
        val square = listOf(
            WorldPoint(0f, 0f),
            WorldPoint(100f, 0f),
            WorldPoint(100f, 100f),
            WorldPoint(0f, 100f),
        )
        assertTrue(LassoSelectionManager.isPointInPolygon(50f, 50f, square))
        assertTrue(LassoSelectionManager.isPointInPolygon(1f, 99f, square))
        assertFalse(LassoSelectionManager.isPointInPolygon(-10f, 50f, square))
        assertFalse(LassoSelectionManager.isPointInPolygon(150f, 50f, square))
    }

    @Test
    fun worldBoundsContainsAndOffsetBehaveCorrectly() {
        val bounds = WorldBounds(10f, 20f, 110f, 70f)
        assertEquals(100f, bounds.width, 1e-4f)
        assertEquals(50f, bounds.height, 1e-4f)
        assertTrue(bounds.contains(50f, 40f))
        assertTrue(bounds.contains(5f, 40f, padding = 8f))
        assertFalse(bounds.contains(0f, 40f))

        val moved = bounds.offset(15f, -5f)
        assertEquals(WorldBounds(25f, 15f, 125f, 65f), moved)
    }

    @Test
    fun strokeBitmapRendererNormalizesHeightIntoOcrRangeWhilePreservingAspect() {
        val tiny = StrokeBitmapRenderer.computeOutputLayout(contentWidth = 40f, contentHeight = 20f)
        assertTrue(tiny.bitmapHeight in StrokeBitmapRenderer.MIN_OUTPUT_HEIGHT_PX..StrokeBitmapRenderer.MAX_OUTPUT_HEIGHT_PX)
        assertTrue(tiny.bitmapWidth > tiny.bitmapHeight)

        val tall = StrokeBitmapRenderer.computeOutputLayout(contentWidth = 600f, contentHeight = 500f)
        assertTrue(tall.bitmapHeight in StrokeBitmapRenderer.MIN_OUTPUT_HEIGHT_PX..StrokeBitmapRenderer.MAX_OUTPUT_HEIGHT_PX)
        assertTrue(tall.bitmapWidth <= StrokeBitmapRenderer.MAX_OUTPUT_WIDTH_PX)
    }

    @Test
    fun mathBlockJsonCodecRoundTripsComplexLatexWithBackslashesAndQuotes() {
        val original = listOf(
            MathBlock(
                id = "mb-1",
                pageId = "page-42",
                latex = """\int_{0}^{\infty} e^{-x^2}\,dx = \frac{\sqrt{\pi}}{2}""",
                x = 120.5f,
                y = 240.25f,
                width = 310f,
                height = 96f,
                fontSize = 64f,
                textColorArgb = 0xFF1C1F26.toInt(),
            ),
            MathBlock(
                id = "mb-2",
                pageId = "page-42",
                latex = """\text{"Euler"}:\; e^{i\pi} + 1 = 0""",
                x = 50f,
                y = 400f,
                width = 260f,
                height = 72f,
                fontSize = 56f,
                textColorArgb = 0xFF1E5AA8.toInt(),
            ),
        )

        val encoded = MathBlockJsonCodec.encode(original)
        val decoded = MathBlockJsonCodec.decode(encoded, fallbackPageId = "page-42")
        assertEquals(original, decoded)
    }

    @Test
    fun textBlockJsonCodecRoundTripsEnglishTraditionalChineseQuotesAndNewlines() {
        val original = listOf(
            TextBlock(
                id = "tb-1",
                pageId = "page-42",
                text = "Example 1:\n微積分基本定理 \"FTC\"",
                x = 88.5f,
                y = 312.0f,
                width = 240f,
                height = 68f,
                fontSize = 44f,
                color = 0xFF1C1F26.toInt(),
            ),
            TextBlock(
                id = "tb-2",
                pageId = "page-42",
                text = "Theorem (Gauss)",
                x = 120f,
                y = 510.25f,
                width = 220f,
                height = 54f,
                fontSize = 38f,
                color = 0xFF1E5AA8.toInt(),
            ),
        )

        val encoded = TextBlockJsonCodec.encode(original)
        val decoded = TextBlockJsonCodec.decode(encoded, fallbackPageId = "page-42")
        assertEquals(original, decoded)
    }
}
