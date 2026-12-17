package com.example.mynotes.engine.ocr

import com.example.mynotes.data.local.MathBlockJsonCodec
import com.example.mynotes.data.local.TextBlockJsonCodec
import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.TextBlock
import com.example.mynotes.engine.ink.LassoSelectionManager
import com.example.mynotes.engine.ink.ResizeCorner
import com.example.mynotes.engine.ink.SelectionResizeTransform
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

    @Test
    fun lassoSelectsMathAndTextBlocksWhenEnclosedTouchedOrContainingLoop() {
        val mathInside = MathBlock(
            id = "m-in",
            pageId = "p1",
            latex = """\int_a^b f(x)dx""",
            x = 120f,
            y = 120f,
            width = 160f,
            height = 80f,
        )
        val mathOutside = MathBlock(
            id = "m-out",
            pageId = "p1",
            latex = "x+1",
            x = 600f,
            y = 600f,
            width = 80f,
            height = 40f,
        )
        val textCrossed = TextBlock(
            id = "t-cross",
            pageId = "p1",
            text = "Henry",
            x = 260f,
            y = 260f,
            width = 140f,
            height = 50f,
        )
        val textOutside = TextBlock(
            id = "t-out",
            pageId = "p1",
            text = "Far",
            x = 700f,
            y = 100f,
            width = 80f,
            height = 40f,
        )

        val lassoPoly = listOf(
            WorldPoint(100f, 100f),
            WorldPoint(320f, 100f),
            WorldPoint(320f, 300f),
            WorldPoint(100f, 300f),
        )

        val hitMaths = LassoSelectionManager.findSelectedMathBlockIds(
            listOf(mathInside, mathOutside),
            lassoPoly,
        )
        val hitTexts = LassoSelectionManager.findSelectedTextBlockIds(
            listOf(textCrossed, textOutside),
            lassoPoly,
        )

        assertEquals(setOf("m-in"), hitMaths)
        assertEquals(setOf("t-cross"), hitTexts)

        // Small lasso drawn entirely inside mathInside should also select mathInside
        val tinyInnerLoop = listOf(
            WorldPoint(150f, 140f),
            WorldPoint(180f, 140f),
            WorldPoint(180f, 160f),
            WorldPoint(150f, 160f),
        )
        assertEquals(
            setOf("m-in"),
            LassoSelectionManager.findSelectedMathBlockIds(listOf(mathInside, mathOutside), tinyInnerLoop),
        )

        // Combined union bounds span both selected blocks accurately
        val union = LassoSelectionManager.computeCombinedUnionBounds(
            strokes = emptyList(),
            selectedStrokeIndices = emptySet(),
            mathBlocks = listOf(mathInside, mathOutside),
            selectedMathBlockIds = hitMaths,
            textBlocks = listOf(textCrossed, textOutside),
            selectedTextBlockIds = hitTexts,
        )
        assertEquals(WorldBounds(120f, 120f, 400f, 310f), union)
    }

    @Test
    fun cornerResizeScalesProportionallyAroundOppositeAnchorAndClampsCleanly() {
        val initial = WorldBounds(left = 200f, top = 200f, right = 400f, bottom = 300f)

        // Drag bottom-right corner diagonally by (+200, +100) => 2.0x scale, top-left stays anchored at (200, 200)
        val growBr = SelectionResizeTransform.computeResize(
            initialBounds = initial,
            corner = ResizeCorner.BOTTOM_RIGHT,
            dragDeltaLocalX = 200f,
            dragDeltaLocalY = 100f,
        )
        assertEquals(2.0f, growBr.scale, 1e-3f)
        assertEquals(200f, growBr.resizedBounds.left, 1e-3f)
        assertEquals(200f, growBr.resizedBounds.top, 1e-3f)
        assertEquals(600f, growBr.resizedBounds.right, 1e-3f)
        assertEquals(400f, growBr.resizedBounds.bottom, 1e-3f)

        // Drag top-left corner inward by (+100, +50) => 0.5x scale, bottom-right stays anchored at (400, 300)
        val shrinkTl = SelectionResizeTransform.computeResize(
            initialBounds = initial,
            corner = ResizeCorner.TOP_LEFT,
            dragDeltaLocalX = 100f,
            dragDeltaLocalY = 50f,
        )
        assertEquals(0.5f, shrinkTl.scale, 1e-3f)
        assertEquals(300f, shrinkTl.resizedBounds.left, 1e-3f)
        assertEquals(250f, shrinkTl.resizedBounds.top, 1e-3f)
        assertEquals(400f, shrinkTl.resizedBounds.right, 1e-3f)
        assertEquals(300f, shrinkTl.resizedBounds.bottom, 1e-3f)

        // Extreme shrink clamps to minimum box dimensions rather than inverting
        val extremeShrink = SelectionResizeTransform.computeResize(
            initialBounds = initial,
            corner = ResizeCorner.BOTTOM_RIGHT,
            dragDeltaLocalX = -500f,
            dragDeltaLocalY = -500f,
            minWidth = 48f,
            minHeight = 32f,
        )
        assertTrue(extremeShrink.resizedBounds.width >= 47.9f)
        assertTrue(extremeShrink.resizedBounds.height >= 31.9f)
        assertTrue(extremeShrink.scale > 0f)
    }
}
