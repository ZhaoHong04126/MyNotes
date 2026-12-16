package com.example.mynotes.engine.ink

import androidx.compose.ui.geometry.Offset
import com.example.mynotes.data.local.InMemoryStrokeThicknessStore
import com.example.mynotes.domain.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InkEngineUnitTest {

    @Test
    fun undoRedoManagerTracksSnapshotsAndClearsRedoOnNewCommit() {
        val manager = UndoRedoManager<List<String>>(initialState = emptyList())
        assertFalse(manager.canUndo)
        assertFalse(manager.canRedo)

        manager.commit(listOf("s1"))
        manager.commit(listOf("s1", "s2"))
        assertTrue(manager.canUndo)
        assertFalse(manager.canRedo)
        assertEquals(listOf("s1", "s2"), manager.currentState)

        assertEquals(listOf("s1"), manager.undo())
        assertTrue(manager.canRedo)
        assertEquals(listOf("s1", "s2"), manager.redo())
        assertFalse(manager.canRedo)

        assertEquals(listOf("s1"), manager.undo())
        manager.commit(listOf("s1", "s3"))
        assertFalse(manager.canRedo)
        assertEquals(listOf("s1", "s3"), manager.currentState)
    }

    @Test
    fun undoRedoManagerCollapsesTransientEraseGestureIntoSingleHistoryStep() {
        val manager = UndoRedoManager(initialState = listOf("a", "b", "c"))
        val preErase = manager.currentState

        manager.updateTransient(listOf("a", "c"))
        manager.updateTransient(listOf("c"))
        assertFalse(manager.canUndo)

        manager.commitFromSnapshot(preErase, manager.currentState)
        assertTrue(manager.canUndo)
        assertEquals(1, manager.undoDepth)
        assertEquals(listOf("a", "b", "c"), manager.undo())
    }

    @Test
    fun undoRedoManagerRespectsMaxHistoryLimit() {
        val manager = UndoRedoManager(initialState = 0, maxHistorySize = 3)
        manager.commit(1)
        manager.commit(2)
        manager.commit(3)
        manager.commit(4)

        assertEquals(3, manager.undoDepth)
        assertEquals(3, manager.undo())
        assertEquals(2, manager.undo())
        assertEquals(1, manager.undo())
        assertNull(manager.undo())
    }

    @Test
    fun inkToolManagerAppliesTranslucentHighlighterAlphaAndSizes() {
        val yellow = InkColorPreset.YELLOW.colorArgb
        val translucent = InkToolManager.withAlpha(yellow, 0.35f)
        val alphaByte = (translucent ushr 24) and 0xFF
        assertEquals(89, alphaByte)
        assertEquals(yellow and 0x00FFFFFF, translucent and 0x00FFFFFF)

        assertTrue(
            InkToolManager.resolveSizePx(ToolType.HIGHLIGHTER, StrokeWidthPreset.MEDIUM) >
                InkToolManager.resolveSizePx(ToolType.PEN, StrokeWidthPreset.MEDIUM),
        )
    }

    @Test
    fun strokeEraserSegmentAabbIntersectionDetectsHitAndMiss() {
        assertTrue(
            StrokeEraser.segmentIntersectsAabb(
                startX = 0f,
                startY = 0f,
                endX = 50f,
                endY = 50f,
                radius = 10f,
                minX = 20f,
                minY = 20f,
                maxX = 40f,
                maxY = 40f,
            ),
        )

        assertFalse(
            StrokeEraser.segmentIntersectsAabb(
                startX = 0f,
                startY = 0f,
                endX = 10f,
                endY = 10f,
                radius = 5f,
                minX = 100f,
                minY = 100f,
                maxX = 140f,
                maxY = 140f,
            ),
        )
    }

    @Test
    fun viewportTransformRoundTripsWorldAndScreenAndAnchorsPinchZoom() {
        val viewport = CanvasViewportTransform(scale = 2.5f, offset = Offset(120f, -80f))
        val screen = viewport.worldToScreen(worldX = 40f, worldY = 60f)
        assertEquals(220f, screen.x, 1e-4f)
        assertEquals(70f, screen.y, 1e-4f)

        val world = viewport.screenToWorld(screen.x, screen.y)
        assertEquals(40f, world.x, 1e-4f)
        assertEquals(60f, world.y, 1e-4f)

        // Pinch-zoom around a screen centroid must keep the world point under the centroid fixed
        val centroid = Offset(300f, 200f)
        val worldBefore = viewport.screenToWorld(centroid.x, centroid.y)
        val zoomed = viewport.applyGesture(centroid = centroid, pan = Offset.Zero, zoom = 1.5f)
        val screenAfter = zoomed.worldToScreen(worldBefore.x, worldBefore.y)
        assertEquals(centroid.x, screenAfter.x, 1e-3f)
        assertEquals(centroid.y, screenAfter.y, 1e-3f)
    }

    @Test
    fun documentLayoutMapsVerticalPagesAndVisibleRangeAccurately() {
        assertEquals(0f, DocumentLayout.pageTopWorld(0), 1e-4f)
        assertEquals(DocumentLayout.PAGE_STRIDE_WORLD, DocumentLayout.pageTopWorld(1), 1e-4f)

        val worldPt = DocumentLayout.pageLocalToWorld(localX = 250f, localY = 300f, pageIndex = 2)
        assertEquals(2, DocumentLayout.pageIndexForWorldY(worldPt.y, pageCount = 5))
        val backToLocal = DocumentLayout.worldToPageLocal(worldPt.x, worldPt.y, pageIndex = 2)
        assertEquals(250f, backToLocal.x, 1e-4f)
        assertEquals(300f, backToLocal.y, 1e-4f)

        val vp = DocumentLayout.viewportForPage(pageIndex = 3, viewportWidthPx = 1200f, scale = 1f)
        assertEquals(3, DocumentLayout.activePageIndexForViewport(vp, viewportHeightPx = 900f, pageCount = 10))
        val visible = DocumentLayout.visiblePageRange(vp, viewportHeightPx = 900f, pageCount = 10, prefetchMarginPages = 1)
        assertTrue(3 in visible)
        assertTrue(2 in visible)
        assertTrue(4 in visible)
        assertFalse(0 in visible)
    }

    @Test
    fun documentLayoutAutoCentersHorizontallyWhenFittingAndClampsTopOffset() {
        val viewportWidth = 1200f
        val viewportHeight = 800f
        val topPadding = 48f

        // 100% Fit-to-Width = 88% of viewport width / PAGE_WIDTH_WORLD
        val fitScale = DocumentLayout.fitWidthScale(viewportWidth)
        assertEquals(1.056f, fitScale, 1e-3f)

        // When zoomed out to 80% of fitScale (scaled width < viewportWidth), horizontal offset MUST stay centered
        // and vertical offset MUST NOT exceed topPadding (no huge gray void at top or left).
        val zoomedOutScale = fitScale * 0.8f
        val drifted = CanvasViewportTransform(scale = zoomedOutScale, offset = Offset(450f, 320f))
        val clamped = DocumentLayout.clampViewport(
            viewport = drifted,
            viewportWidthPx = viewportWidth,
            viewportHeightPx = viewportHeight,
            pageCount = 2,
            topPaddingPx = topPadding,
        )
        val expectedCenteredX = (viewportWidth - DocumentLayout.PAGE_WIDTH_WORLD * zoomedOutScale) * 0.5f
        assertEquals(expectedCenteredX, clamped.offset.x, 1e-3f)
        assertEquals(topPadding, clamped.offset.y, 1e-3f)

        // When zoomed in wider than viewport (200% of fitScale), horizontal panning is allowed within bounds
        val zoomedInScale = fitScale * 2f
        val pannedLeft = CanvasViewportTransform(scale = zoomedInScale, offset = Offset(-400f, -200f))
        val clampedIn = DocumentLayout.clampViewport(
            viewport = pannedLeft,
            viewportWidthPx = viewportWidth,
            viewportHeightPx = viewportHeight,
            pageCount = 2,
            topPaddingPx = topPadding,
        )
        assertEquals(-400f, clampedIn.offset.x, 1e-3f)
        assertEquals(-200f, clampedIn.offset.y, 1e-3f)
    }

    @Test
    fun pageStrokeClipperTrimsAndSplitsOutOfBoundsSegments() {
        // 1. Completely outside -> deleted (empty)
        val outside = listOf(
            TrimmablePoint(-100f, 50f, 0L),
            TrimmablePoint(-20f, 150f, 20L),
        )
        assertTrue(PageStrokeClipper.trimPolylineToRect(outside).isEmpty())

        // 2. Crosses left edge (x = 50 -> x = -50) -> cut precisely at x = 0
        val crossing = listOf(
            TrimmablePoint(50f, 100f, 0L),
            TrimmablePoint(-50f, 200f, 100L),
        )
        val trimmedSingle = PageStrokeClipper.trimPolylineToRect(crossing)
        assertEquals(1, trimmedSingle.size)
        assertEquals(2, trimmedSingle[0].size)
        assertEquals(50f, trimmedSingle[0][0].x, 1e-3f)
        assertEquals(0f, trimmedSingle[0][1].x, 1e-3f)
        assertEquals(150f, trimmedSingle[0][1].y, 1e-3f)
        assertEquals(50L, trimmedSingle[0][1].elapsedTimeMillis)

        // 3. Exits left edge and re-enters later -> splits into 2 separate sub-strokes
        val exitAndReenter = listOf(
            TrimmablePoint(40f, 20f, 0L),
            TrimmablePoint(-40f, 20f, 40L),
            TrimmablePoint(-40f, 80f, 80L),
            TrimmablePoint(40f, 80f, 120L),
        )
        val split = PageStrokeClipper.trimPolylineToRect(exitAndReenter)
        assertEquals(2, split.size)
        assertEquals(40f, split[0].first().x, 1e-3f)
        assertEquals(0f, split[0].last().x, 1e-3f)
        assertEquals(20f, split[0].last().y, 1e-3f)
        assertEquals(0f, split[1].first().x, 1e-3f)
        assertEquals(80f, split[1].first().y, 1e-3f)
        assertEquals(40f, split[1].last().x, 1e-3f)
    }

    @Test
    fun strokeThicknessSlotsSupportDefaultsFormattingScalingAndIndependentToolPersistence() {
        assertEquals(2.5f, StrokeThicknessSlots.DEFAULT_PEN[0], 1e-4f)
        assertEquals(5.0f, StrokeThicknessSlots.DEFAULT_PEN[1], 1e-4f)
        assertEquals(9.0f, StrokeThicknessSlots.DEFAULT_PEN[2], 1e-4f)

        assertEquals(14.0f, StrokeThicknessSlots.DEFAULT_HIGHLIGHTER[0], 1e-4f)
        assertEquals(22.0f, StrokeThicknessSlots.DEFAULT_HIGHLIGHTER[1], 1e-4f)
        assertEquals(32.0f, StrokeThicknessSlots.DEFAULT_HIGHLIGHTER[2], 1e-4f)

        assertEquals("0.2 mm", StrokeThicknessSlots.formatThicknessMm(1.0f))
        assertEquals("0.4 mm", StrokeThicknessSlots.formatThicknessMm(2.5f))
        assertEquals("0.8 mm", StrokeThicknessSlots.formatThicknessMm(5.0f))
        assertEquals("4.0 mm", StrokeThicknessSlots.formatThicknessMm(25.0f))

        // Toolbar dot diameter scales strictly monotonically across Pen and Highlighter ranges
        assertTrue(
            StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.PEN, 2.5f) <
                StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.PEN, 5.0f),
        )
        assertTrue(
            StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.PEN, 5.0f) <
                StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.PEN, 9.0f),
        )
        assertTrue(
            StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.PEN, 9.0f) <
                StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.PEN, 25.0f),
        )
        assertTrue(
            StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.HIGHLIGHTER, 14.0f) <
                StrokeThicknessSlots.toolbarDotDiameterDp(ToolType.HIGHLIGHTER, 32.0f),
        )

        // Independent Pen vs Highlighter persistence with clamping
        val store = InMemoryStrokeThicknessStore()
        assertEquals(0, store.load().selectedPenSlot)
        assertEquals(0, store.load().selectedHighlighterSlot)

        store.saveSlotThickness(ToolType.PEN, 0, 12.5f)
        store.saveSlotThickness(ToolType.PEN, 2, 99f) // clamps to 25.0f
        store.saveSelectedSlot(ToolType.PEN, 1)

        store.saveSlotThickness(ToolType.HIGHLIGHTER, 1, 36.0f)
        store.saveSelectedSlot(ToolType.HIGHLIGHTER, 2)

        val reloaded = store.load()
        assertEquals(12.5f, reloaded.penSlots[0], 1e-4f)
        assertEquals(5.0f, reloaded.penSlots[1], 1e-4f)
        assertEquals(25.0f, reloaded.penSlots[2], 1e-4f)
        assertEquals(1, reloaded.selectedPenSlot)

        assertEquals(14.0f, reloaded.highlighterSlots[0], 1e-4f)
        assertEquals(36.0f, reloaded.highlighterSlots[1], 1e-4f)
        assertEquals(32.0f, reloaded.highlighterSlots[2], 1e-4f)
        assertEquals(2, reloaded.selectedHighlighterSlot)
    }
}
