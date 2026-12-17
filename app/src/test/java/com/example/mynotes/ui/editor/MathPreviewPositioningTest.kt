package com.example.mynotes.ui.editor

import com.example.mynotes.engine.ink.DocumentLayout
import com.example.mynotes.engine.ink.WorldBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MathPreviewPositioningTest {

    @Test
    fun prefersRightSideWhenSpacePermits() {
        val pos = MathPreviewPositioning.computeCardScreenPosition(
            selLeftPx = 100f,
            selTopPx = 220f,
            selRightPx = 380f,
            selBottomPx = 340f,
            cardWidthPx = 332f,
            cardHeightPx = 188f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 800f,
            gapPx = 16f,
            marginPx = 12f,
        )
        assertEquals(396f, pos.x, 1e-3f)
        assertEquals(220f, pos.y, 1e-3f)
    }

    @Test
    fun fallsBackBelowWhenNearRightEdge() {
        val pos = MathPreviewPositioning.computeCardScreenPosition(
            selLeftPx = 760f,
            selTopPx = 180f,
            selRightPx = 1100f,
            selBottomPx = 280f,
            cardWidthPx = 332f,
            cardHeightPx = 188f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 800f,
            gapPx = 16f,
            marginPx = 12f,
        )
        assertEquals(296f, pos.y, 1e-3f)
        assertTrue(pos.x >= 12f)
        assertTrue(pos.x + 332f <= 1200f - 12f)
    }

    @Test
    fun fallsBackAboveWhenNearBottomRightEdge() {
        val pos = MathPreviewPositioning.computeCardScreenPosition(
            selLeftPx = 760f,
            selTopPx = 620f,
            selRightPx = 1120f,
            selBottomPx = 740f,
            cardWidthPx = 332f,
            cardHeightPx = 188f,
            viewportWidthPx = 1200f,
            viewportHeightPx = 800f,
            gapPx = 16f,
            marginPx = 12f,
        )
        assertEquals(620f - 16f - 188f, pos.y, 1e-3f)
        assertTrue(pos.x + 332f <= 1200f - 12f)
    }

    @Test
    fun keepBothPlacesBesideOrBelowInsidePageBounds() {
        val leftFormula = WorldBounds(left = 80f, top = 260f, right = 380f, bottom = 360f)
        val beside = MathPreviewPositioning.computeKeepBothBlockOrigin(
            selectionBounds = leftFormula,
            blockWidth = 300f,
            blockHeight = 100f,
        )
        assertEquals(404f, beside.x, 1e-3f)
        assertEquals(260f, beside.y, 1e-3f)

        val wideFormula = WorldBounds(left = 100f, top = 260f, right = 880f, bottom = 360f)
        val below = MathPreviewPositioning.computeKeepBothBlockOrigin(
            selectionBounds = wideFormula,
            blockWidth = 780f,
            blockHeight = 100f,
        )
        assertEquals(100f, below.x, 1e-3f)
        assertEquals(384f, below.y, 1e-3f)
        assertTrue(below.y + 100f <= DocumentLayout.PAGE_HEIGHT_WORLD)
    }
}
