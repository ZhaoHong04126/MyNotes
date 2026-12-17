package com.example.mynotes.engine.ink

import com.example.mynotes.domain.model.MathBlock
import com.example.mynotes.domain.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeClipboardAndStyleTest {

    @Test
    fun mergeColorPreservingAlphaKeepsPenPencilAndHighlighterTranslucency() {
        val red = 0xFFC62828.toInt()
        val blue = 0xFF1565C0.toInt()

        // Opaque pen stays opaque
        assertEquals(red, LassoSelectionManager.mergeColorPreservingAlpha(0xFF1A1C1E.toInt(), red))

        // Pencil alpha (~0xB8) preserved when changing to blue
        val pencilBlack = 0xB81A1C1E.toInt()
        assertEquals(0xB81565C0.toInt(), LassoSelectionManager.mergeColorPreservingAlpha(pencilBlack, blue))

        // Highlighter alpha (0x59) preserved when changing to red
        val highlighterYellow = 0x59FFEB3B
        assertEquals(0x59C62828, LassoSelectionManager.mergeColorPreservingAlpha(highlighterYellow, red))
    }

    @Test
    fun computeTranslationToCenterCentersBoundsAndClampsInsidePageMargins() {
        val bounds = WorldBounds(left = 100f, top = 200f, right = 300f, bottom = 300f)

        // Centered cleanly in the middle of the page
        val deltaMid = StrokePastePlacement.computeTranslationToCenter(
            sourceBounds = bounds,
            targetCenterLocal = WorldPoint(500f, 600f),
        )
        val placedMid = bounds.offset(deltaMid.x, deltaMid.y)
        assertEquals(400f, placedMid.left, 1e-3f)
        assertEquals(550f, placedMid.top, 1e-3f)
        assertEquals(600f, placedMid.right, 1e-3f)
        assertEquals(650f, placedMid.bottom, 1e-3f)

        // Tap near bottom-right corner clamps cleanly within margins
        val deltaCorner = StrokePastePlacement.computeTranslationToCenter(
            sourceBounds = bounds,
            targetCenterLocal = WorldPoint(995f, 1410f),
        )
        val placedCorner = bounds.offset(deltaCorner.x, deltaCorner.y)
        assertTrue(placedCorner.right <= DocumentLayout.PAGE_WIDTH_WORLD - StrokePastePlacement.PAGE_MARGIN_WORLD + 1e-3f)
        assertTrue(placedCorner.bottom <= DocumentLayout.PAGE_HEIGHT_WORLD - StrokePastePlacement.PAGE_MARGIN_WORLD + 1e-3f)
        assertTrue(placedCorner.left >= StrokePastePlacement.PAGE_MARGIN_WORLD - 1e-3f)
        assertTrue(placedCorner.top >= StrokePastePlacement.PAGE_MARGIN_WORLD - 1e-3f)
    }

    @Test
    fun computeAutoPasteTranslationHandlesCopyCascadeCutFirstPasteAndCrossPageFallback() {
        val bounds = WorldBounds(left = 200f, top = 300f, right = 400f, bottom = 380f)
        val fallback = WorldPoint(500f, 700f)

        // First paste after Copy on same visible page cascades by +28, +28
        val copyFirst = StrokePastePlacement.computeAutoPasteTranslation(
            sourceBounds = bounds,
            samePageVisible = true,
            wasCut = false,
            pasteCount = 0,
            fallbackCenterLocal = fallback,
        )
        assertEquals(StrokePastePlacement.CASCADE_OFFSET_WORLD, copyFirst.x, 1e-3f)
        assertEquals(StrokePastePlacement.CASCADE_OFFSET_WORLD, copyFirst.y, 1e-3f)

        // Second paste after Copy cascades by +56, +56
        val copySecond = StrokePastePlacement.computeAutoPasteTranslation(
            sourceBounds = bounds,
            samePageVisible = true,
            wasCut = false,
            pasteCount = 1,
            fallbackCenterLocal = fallback,
        )
        assertEquals(StrokePastePlacement.CASCADE_OFFSET_WORLD * 2f, copySecond.x, 1e-3f)
        assertEquals(StrokePastePlacement.CASCADE_OFFSET_WORLD * 2f, copySecond.y, 1e-3f)

        // First paste after Cut on same visible page lands back at original location (0, 0)
        val cutFirst = StrokePastePlacement.computeAutoPasteTranslation(
            sourceBounds = bounds,
            samePageVisible = true,
            wasCut = true,
            pasteCount = 0,
            fallbackCenterLocal = fallback,
        )
        assertEquals(0f, cutFirst.x, 1e-3f)
        assertEquals(0f, cutFirst.y, 1e-3f)

        // Second paste after Cut cascades by +28, +28
        val cutSecond = StrokePastePlacement.computeAutoPasteTranslation(
            sourceBounds = bounds,
            samePageVisible = true,
            wasCut = true,
            pasteCount = 1,
            fallbackCenterLocal = fallback,
        )
        assertEquals(StrokePastePlacement.CASCADE_OFFSET_WORLD, cutSecond.x, 1e-3f)
        assertEquals(StrokePastePlacement.CASCADE_OFFSET_WORLD, cutSecond.y, 1e-3f)

        // Paste on another page centers at fallbackCenterLocal
        val otherPage = StrokePastePlacement.computeAutoPasteTranslation(
            sourceBounds = bounds,
            samePageVisible = false,
            wasCut = false,
            pasteCount = 0,
            fallbackCenterLocal = fallback,
        )
        val placedOther = bounds.offset(otherPage.x, otherPage.y)
        assertEquals(500f, (placedOther.left + placedOther.right) * 0.5f, 1e-3f)
        assertEquals(700f, (placedOther.top + placedOther.bottom) * 0.5f, 1e-3f)
    }

    @Test
    fun blockClipboardStoreTracksMathAndTextPayloadsAndActiveKind() {
        StrokeClipboardStore.clear()
        BlockClipboardStore.clear()
        assertFalse(StrokeClipboardStore.hasAnyContent)
        assertNull(StrokeClipboardStore.resolvedActiveKind())

        val math = MathBlock(
            id = "m-1",
            pageId = "page-1",
            latex = """\int_a^b f(x)dx""",
            x = 120f,
            y = 180f,
            width = 240f,
            height = 90f,
        )
        BlockClipboardStore.putMath(block = math, sourcePageId = "page-1", wasCut = false)
        assertTrue(BlockClipboardStore.hasContent)
        assertTrue(StrokeClipboardStore.hasAnyContent)
        assertEquals(ClipboardContentKind.MATH_BLOCK, StrokeClipboardStore.resolvedActiveKind())
        val mathPayload = BlockClipboardStore.current as CopiedBlockPayload.Math
        assertEquals(120f, mathPayload.boundsLocal.left, 1e-3f)
        assertEquals(360f, mathPayload.boundsLocal.right, 1e-3f)
        assertEquals(0, mathPayload.pasteCount)

        BlockClipboardStore.incrementPasteCount()
        assertEquals(1, BlockClipboardStore.current?.pasteCount)

        val text = TextBlock(
            id = "t-1",
            pageId = "page-2",
            text = "Sum",
            x = 200f,
            y = 400f,
            width = 160f,
            height = 60f,
        )
        BlockClipboardStore.putText(block = text, sourcePageId = "page-2", wasCut = true)
        assertEquals(ClipboardContentKind.TEXT_BLOCK, StrokeClipboardStore.resolvedActiveKind())
        val textPayload = BlockClipboardStore.current as CopiedBlockPayload.Text
        assertTrue(textPayload.wasCut)
        assertEquals("Sum", textPayload.block.text)
        assertEquals(0, textPayload.pasteCount)

        BlockClipboardStore.clear()
        assertFalse(BlockClipboardStore.hasContent)
        assertNull(StrokeClipboardStore.resolvedActiveKind())
    }
}
