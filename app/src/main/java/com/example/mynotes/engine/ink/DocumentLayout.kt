package com.example.mynotes.engine.ink

import androidx.compose.ui.geometry.Offset
import kotlin.math.floor
import kotlin.math.min

/**
 * Pure-Kotlin geometry layout for the continuous vertical multi-page document canvas.
 *
 * Each page is laid out vertically in Document World Space with A4 aspect ratio (`1000 x 1414`,
 * ratio `0.7072f`) separated by [PAGE_GAP_WORLD]. Individual page strokes & math blocks remain in
 * **page-local coordinates** `(0..PAGE_WIDTH_WORLD, 0..PAGE_HEIGHT_WORLD)` so page insertions,
 * deletions, and reorders never need to rewrite `.ink` or `.math.json` files.
 */
object DocumentLayout {
    const val PAGE_WIDTH_WORLD = 1000f
    const val PAGE_HEIGHT_WORLD = 1414f
    const val PAGE_ASPECT_RATIO = PAGE_WIDTH_WORLD / PAGE_HEIGHT_WORLD // ~0.7072f (A4)
    const val PAGE_GAP_WORLD = 28f
    const val PAGE_STRIDE_WORLD = PAGE_HEIGHT_WORLD + PAGE_GAP_WORLD

    const val FIT_WIDTH_FILL_FRACTION = 0.92f
    const val DEFAULT_TOP_PADDING_PX = 24f
    const val HORIZONTAL_PAN_PADDING_PX = 32f
    const val BOTTOM_OVERSCROLL_PADDING_PX = 64f

    fun pageTopWorld(pageIndex: Int): Float = pageIndex.coerceAtLeast(0) * PAGE_STRIDE_WORLD

    fun pageBottomWorld(pageIndex: Int): Float = pageTopWorld(pageIndex) + PAGE_HEIGHT_WORLD

    fun totalDocumentHeightWorld(pageCount: Int): Float {
        if (pageCount <= 0) return PAGE_HEIGHT_WORLD
        return (pageCount - 1) * PAGE_STRIDE_WORLD + PAGE_HEIGHT_WORLD
    }

    /**
     * Resolves which page index a Document World Y coordinate belongs to.
     */
    fun pageIndexForWorldY(worldY: Float, pageCount: Int): Int {
        if (pageCount <= 1) return 0
        return floor(worldY / PAGE_STRIDE_WORLD).toInt().coerceIn(0, pageCount - 1)
    }

    /**
     * Converts a Document World point `(worldX, worldY)` into page-local coordinates for [pageIndex].
     */
    fun worldToPageLocal(worldX: Float, worldY: Float, pageIndex: Int): WorldPoint = WorldPoint(
        x = worldX,
        y = worldY - pageTopWorld(pageIndex),
    )

    /**
     * Converts a page-local point `(localX, localY)` on [pageIndex] into Document World coordinates.
     */
    fun pageLocalToWorld(localX: Float, localY: Float, pageIndex: Int): WorldPoint = WorldPoint(
        x = localX,
        y = localY + pageTopWorld(pageIndex),
    )

    /**
     * Returns the inclusive range of page indices currently visible inside the viewport
     * (plus [prefetchMarginPages] above and below for smooth scrolling).
     */
    fun visiblePageRange(
        viewport: CanvasViewportTransform,
        viewportHeightPx: Float,
        pageCount: Int,
        prefetchMarginPages: Int = 1,
    ): IntRange {
        if (pageCount <= 0) return IntRange.EMPTY
        val worldTop = (-viewport.offset.y) / viewport.scale
        val worldBottom = (viewportHeightPx - viewport.offset.y) / viewport.scale
        val first = (floor(worldTop / PAGE_STRIDE_WORLD).toInt() - prefetchMarginPages)
            .coerceIn(0, pageCount - 1)
        val last = (floor(worldBottom / PAGE_STRIDE_WORLD).toInt() + prefetchMarginPages)
            .coerceIn(0, pageCount - 1)
        return first..last
    }

    /**
     * Determines the active page index based on the vertical center of the current viewport.
     */
    fun activePageIndexForViewport(
        viewport: CanvasViewportTransform,
        viewportHeightPx: Float,
        pageCount: Int,
    ): Int {
        if (pageCount <= 1) return 0
        val worldCenterY = (viewportHeightPx * 0.45f - viewport.offset.y) / viewport.scale
        return pageIndexForWorldY(worldCenterY, pageCount)
    }

    /**
     * Defines `100%` Fit-to-Width scale (`viewportWidth * 0.92f / PAGE_WIDTH_WORLD`).
     */
    fun fitWidthScale(viewportWidthPx: Float): Float {
        if (viewportWidthPx <= 0f) return 1f
        return ((viewportWidthPx * FIT_WIDTH_FILL_FRACTION) / PAGE_WIDTH_WORLD).coerceAtLeast(0.25f)
    }

    /**
     * Builds a [CanvasViewportTransform] cleanly positioned at the top of [pageIndex],
     * horizontally centered inside [viewportWidthPx] and clamped to valid document bounds.
     */
    fun viewportForPage(
        pageIndex: Int,
        viewportWidthPx: Float,
        scale: Float,
        topPaddingPx: Float = DEFAULT_TOP_PADDING_PX,
        viewportHeightPx: Float = 0f,
        pageCount: Int = 1,
    ): CanvasViewportTransform {
        val pageScreenWidth = PAGE_WIDTH_WORLD * scale
        val centeredOffsetX = if (viewportWidthPx > 0f) {
            (viewportWidthPx - pageScreenWidth) * 0.5f
        } else {
            0f
        }
        val offsetY = topPaddingPx - pageTopWorld(pageIndex) * scale
        val raw = CanvasViewportTransform(
            scale = scale,
            offset = Offset(centeredOffsetX, offsetY),
        )
        return if (viewportWidthPx > 0f && viewportHeightPx > 0f) {
            clampViewport(
                viewport = raw,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx,
                pageCount = pageCount,
                topPaddingPx = topPaddingPx,
            )
        } else {
            raw
        }
    }

    /**
     * Auto-centers the page sheet horizontally whenever its scaled width fits inside the viewport,
     * allows clamped horizontal panning when zoomed in wider than the viewport, and clamps
     * vertical scroll strictly within `[minY, topPaddingPx]` so Page 1 never drifts down into void.
     */
    fun clampViewport(
        viewport: CanvasViewportTransform,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        pageCount: Int,
        topPaddingPx: Float = DEFAULT_TOP_PADDING_PX,
    ): CanvasViewportTransform {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return viewport

        val scaledPageWidth = PAGE_WIDTH_WORLD * viewport.scale
        val clampedX = if (scaledPageWidth <= viewportWidthPx) {
            // Auto-center horizontally so zooming out never drifts the sheet off-center
            (viewportWidthPx - scaledPageWidth) * 0.5f
        } else {
            val minX = viewportWidthPx - scaledPageWidth - HORIZONTAL_PAN_PADDING_PX
            val maxX = HORIZONTAL_PAN_PADDING_PX
            viewport.offset.x.coerceIn(minX, maxX)
        }

        val totalDocHeightPx = totalDocumentHeightWorld(pageCount) * viewport.scale
        val minY = min(
            topPaddingPx,
            viewportHeightPx - totalDocHeightPx - BOTTOM_OVERSCROLL_PADDING_PX,
        )
        val clampedY = viewport.offset.y.coerceIn(minY, topPaddingPx)

        return if (clampedX == viewport.offset.x && clampedY == viewport.offset.y) {
            viewport
        } else {
            viewport.copy(offset = Offset(clampedX, clampedY))
        }
    }
}
