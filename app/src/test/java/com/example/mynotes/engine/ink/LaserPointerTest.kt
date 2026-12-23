package com.example.mynotes.engine.ink

import com.example.mynotes.data.local.InMemoryLaserPointerSettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LaserPointerTest {

    @Test
    fun defaultSettingsMatchSamsungNotesDefaults() {
        val defaults = LaserPointerSettings()
        assertEquals(LaserPointerStyle.HOLLOW_LINE, defaults.style)
        assertEquals(LaserPointerColorMode.RAINBOW, defaults.colorMode)
        assertEquals(LaserPointerSettings.DEFAULT_SINGLE_COLOR_ARGB, defaults.singleColorArgb)
    }

    @Test
    fun inMemoryStoreRoundTripsSettings() {
        val store = InMemoryLaserPointerSettingsStore()
        val updated = LaserPointerSettings(
            style = LaserPointerStyle.DOT,
            colorMode = LaserPointerColorMode.SINGLE_COLOR,
            singleColorArgb = LaserPointerSettings.LASER_BLUE_ARGB,
        )
        store.save(updated)
        assertEquals(updated, store.load())
    }

    @Test
    fun pointAlphaHoldsFullOpacityThenClearsAtFiveSeconds() {
        val lifetime = LaserPointerMath.lifetimeForStyle(LaserPointerStyle.HOLLOW_LINE)
        val holdMs = LaserPointerMath.holdDurationForStyle(LaserPointerStyle.HOLLOW_LINE)
        assertEquals(5000L, lifetime)
        assertEquals(LaserPointerMath.TRAIL_HOLD_MS, holdMs)

        // Remains fully visible throughout the hold window
        assertEquals(1f, LaserPointerMath.pointAlpha(1000L, 1000L, lifetime, holdMs), 1e-4f)
        assertEquals(1f, LaserPointerMath.pointAlpha(1000L, 1000L + 4000L, lifetime, holdMs), 1e-4f)
        assertEquals(1f, LaserPointerMath.pointAlpha(1000L, 1000L + holdMs, lifetime, holdMs), 1e-4f)

        // Smoothly fades during the final tail window before clearing right at 5 seconds
        val midFade = LaserPointerMath.pointAlpha(1000L, 1000L + (holdMs + lifetime) / 2L, lifetime, holdMs)
        assertTrue("Mid-fade alpha should be strictly between 0 and 1, got $midFade", midFade in 0.05f..0.95f)
        assertEquals(0f, LaserPointerMath.pointAlpha(1000L, 1000L + lifetime, lifetime, holdMs), 1e-4f)
        assertEquals(0f, LaserPointerMath.pointAlpha(1000L, 1000L + lifetime + 500L, lifetime, holdMs), 1e-4f)
    }

    @Test
    fun appendPointFiltersMicroJitterAndAccumulatesDistance() {
        var pts = emptyList<LaserTrailPoint>()
        pts = LaserPointerMath.appendPointIfNeeded(pts, 10f, 20f, 100L, LaserPointerStyle.HOLLOW_LINE)
        assertEquals(1, pts.size)
        assertEquals(0f, pts.first().cumulativeDistWorld, 1e-4f)

        // Micro move < MIN_SAMPLE_DISTANCE_WORLD within 32ms is ignored
        pts = LaserPointerMath.appendPointIfNeeded(pts, 10.5f, 20.5f, 110L, LaserPointerStyle.HOLLOW_LINE)
        assertEquals(1, pts.size)

        // Larger move appends with exact Euclidean arc distance
        pts = LaserPointerMath.appendPointIfNeeded(pts, 13f, 24f, 120L, LaserPointerStyle.HOLLOW_LINE)
        assertEquals(2, pts.size)
        assertEquals(5f, pts.last().cumulativeDistWorld, 1e-3f)
    }

    @Test
    fun dotStyleRetainsOnlyLatestTipPoint() {
        var pts = emptyList<LaserTrailPoint>()
        pts = LaserPointerMath.appendPointIfNeeded(pts, 0f, 0f, 100L, LaserPointerStyle.DOT)
        pts = LaserPointerMath.appendPointIfNeeded(pts, 50f, 0f, 120L, LaserPointerStyle.DOT)
        pts = LaserPointerMath.appendPointIfNeeded(pts, 50f, 50f, 140L, LaserPointerStyle.DOT)
        assertEquals(1, pts.size)
        assertEquals(50f, pts.single().worldX, 1e-4f)
        assertEquals(50f, pts.single().worldY, 1e-4f)
        assertEquals(100f, pts.single().cumulativeDistWorld, 1e-3f)
    }

    @Test
    fun activeTrailNeverClearsUntilFiveSecondsAfterPenLift() {
        val activeStroke = LaserStroke(
            id = 1L,
            points = listOf(
                LaserTrailPoint(0f, 0f, timestampMs = 100L, cumulativeDistWorld = 0f),
                LaserTrailPoint(20f, 0f, timestampMs = 800L, cumulativeDistWorld = 20f),
            ),
            isActive = true,
            style = LaserPointerStyle.SOLID_LINE,
            colorMode = LaserPointerColorMode.RAINBOW,
            singleColorArgb = LaserPointerSettings.LASER_RED_ARGB,
            endedAtMs = null,
        )

        // Even 10 seconds after drawing started, active stroke (pen still down) stays 100% intact
        val stillDrawing = LaserPointerMath.pruneExpiredStrokes(listOf(activeStroke), nowMs = 10_100L)
        assertEquals(1, stillDrawing.size)
        assertEquals(2, stillDrawing.single().points.size)
        assertEquals(1f, LaserPointerMath.strokeAlpha(stillDrawing.single(), nowMs = 10_100L), 1e-4f)

        // Pen lifts at t = 10_100ms -> countdown starts from 10_100ms
        val liftedStroke = activeStroke.copy(isActive = false, endedAtMs = 10_100L)

        // 4.5 seconds after lift -> still 100% visible and not pruned
        val after4500ms = LaserPointerMath.pruneExpiredStrokes(listOf(liftedStroke), nowMs = 14_600L)
        assertEquals(1, after4500ms.size)
        assertEquals(2, after4500ms.single().points.size)
        assertEquals(1f, LaserPointerMath.strokeAlpha(after4500ms.single(), nowMs = 14_600L), 1e-4f)

        // 4.8 seconds after lift -> smoothly fading out
        val fadeAlpha = LaserPointerMath.strokeAlpha(liftedStroke, nowMs = 14_900L)
        assertTrue("Expected fading alpha in (0, 1), got $fadeAlpha", fadeAlpha in 0.05f..0.95f)

        // Exactly 5.0 seconds after lift -> alpha is 0 and stroke is cleared
        assertEquals(0f, LaserPointerMath.strokeAlpha(liftedStroke, nowMs = 15_100L), 1e-4f)
        val after5s = LaserPointerMath.pruneExpiredStrokes(listOf(liftedStroke), nowMs = 15_100L)
        assertTrue(after5s.isEmpty())
    }

    @Test
    fun activeDotStrokeStaysAliveWhileHeldDown() {
        val activeDot = LaserStroke(
            id = 2L,
            points = listOf(LaserTrailPoint(100f, 200f, timestampMs = 100L, cumulativeDistWorld = 0f)),
            isActive = true,
            style = LaserPointerStyle.DOT,
            colorMode = LaserPointerColorMode.SINGLE_COLOR,
            singleColorArgb = LaserPointerSettings.LASER_GREEN_ARGB,
        )

        val afterWait = LaserPointerMath.pruneExpiredStrokes(listOf(activeDot), nowMs = 5000L)
        assertEquals(1, afterWait.size)
        assertEquals(1f, LaserPointerMath.strokeAlpha(afterWait.single(), nowMs = 5000L), 1e-4f)
    }

    @Test
    fun rainbowAndSingleColorResolutionProduceExpectedOpaqueArgb() {
        val single = LaserPointerMath.resolveColorArgb(
            colorMode = LaserPointerColorMode.SINGLE_COLOR,
            singleColorArgb = 0x00FF1744,
            cumulativeDistWorld = 123f,
            nowMs = 999L,
        )
        assertEquals(0xFFFF1744.toInt(), single)

        val r1 = LaserPointerMath.resolveColorArgb(
            colorMode = LaserPointerColorMode.RAINBOW,
            singleColorArgb = LaserPointerSettings.LASER_RED_ARGB,
            cumulativeDistWorld = 0f,
            nowMs = 0L,
        )
        val r2 = LaserPointerMath.resolveColorArgb(
            colorMode = LaserPointerColorMode.RAINBOW,
            singleColorArgb = LaserPointerSettings.LASER_RED_ARGB,
            cumulativeDistWorld = 240f,
            nowMs = 0L,
        )
        assertEquals(0xFF, (r1 ushr 24) and 0xFF)
        assertEquals(0xFF, (r2 ushr 24) and 0xFF)
        assertNotEquals(r1, r2)
    }
}
