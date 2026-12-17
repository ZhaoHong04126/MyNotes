package com.example.mynotes.engine.ink

import kotlin.math.hypot

/**
 * Visual style for the Reading Mode Laser Pointer (mirrors Samsung Notes):
 * - [SOLID_LINE]: Glowing solid-core trail that fades smoothly over time.
 * - [HOLLOW_LINE]: Luminous white-core laser beam with colored outer glow (default).
 * - [DOT]: Glowing hollow white-core laser dot cursor.
 */
enum class LaserPointerStyle(val displayNameZh: String) {
    SOLID_LINE("實心光束"),
    HOLLOW_LINE("中空光束"),
    DOT("雷射光點"),
}

/**
 * Color mode for the Laser Pointer:
 * - [RAINBOW]: Flowing neon rainbow spectrum along the trail / over time (default).
 * - [SINGLE_COLOR]: User-selected vivid single laser color.
 */
enum class LaserPointerColorMode(val displayNameZh: String) {
    RAINBOW("彩虹"),
    SINGLE_COLOR("單色"),
}

/**
 * Persisted configuration for the Reading Mode Laser Pointer.
 */
data class LaserPointerSettings(
    val style: LaserPointerStyle = LaserPointerStyle.HOLLOW_LINE,
    val colorMode: LaserPointerColorMode = LaserPointerColorMode.RAINBOW,
    val singleColorArgb: Int = DEFAULT_SINGLE_COLOR_ARGB,
) {
    companion object {
        const val LASER_RED_ARGB: Int = 0xFFFF1744.toInt()
        const val LASER_ORANGE_ARGB: Int = 0xFFFF6D00.toInt()
        const val LASER_YELLOW_ARGB: Int = 0xFFFFD600.toInt()
        const val LASER_GREEN_ARGB: Int = 0xFF00E676.toInt()
        const val LASER_BLUE_ARGB: Int = 0xFF00B0FF.toInt()
        const val LASER_PURPLE_ARGB: Int = 0xFFD500F9.toInt()

        const val DEFAULT_SINGLE_COLOR_ARGB: Int = LASER_RED_ARGB

        val SINGLE_COLOR_PRESETS: List<Pair<Int, String>> = listOf(
            LASER_RED_ARGB to "雷射紅",
            LASER_ORANGE_ARGB to "霓虹橘",
            LASER_YELLOW_ARGB to "螢光黃",
            LASER_GREEN_ARGB to "雷射綠",
            LASER_BLUE_ARGB to "冰藍",
            LASER_PURPLE_ARGB to "霓虹紫",
        )
    }
}

/**
 * A single world-coordinate sample point in a transient fading laser trail.
 */
data class LaserTrailPoint(
    val worldX: Float,
    val worldY: Float,
    val timestampMs: Long,
    val cumulativeDistWorld: Float,
)

/**
 * A continuous laser gesture stroke anchored in document world coordinates so that fading trails
 * stay aligned with the underlying note content even if the user scrolls or zooms.
 */
data class LaserStroke(
    val id: Long,
    val points: List<LaserTrailPoint>,
    val isActive: Boolean,
    val style: LaserPointerStyle,
    val colorMode: LaserPointerColorMode,
    val singleColorArgb: Int,
    val endedAtMs: Long? = null,
)

/**
 * Pure geometry, lifecycle aging, and rainbow-color math for the Laser Pointer engine.
 */
object LaserPointerMath {
    /** Total lifetime (5 seconds) of trail points for [LaserPointerStyle.SOLID_LINE] and [LaserPointerStyle.HOLLOW_LINE]. */
    const val TRAIL_LIFETIME_MS: Long = 5000L

    /** Full-visibility hold duration before the brief fade-out finishes at [TRAIL_LIFETIME_MS]. */
    const val TRAIL_HOLD_MS: Long = 4600L

    /** Brief linger fade duration after lifting the pointer in [LaserPointerStyle.DOT] mode. */
    const val DOT_FADE_LIFETIME_MS: Long = 360L

    /** Minimum world-unit spacing between consecutive sampled trail points to keep curves smooth. */
    const val MIN_SAMPLE_DISTANCE_WORLD: Float = 2.5f

    /** Hue advance in degrees per world unit along a rainbow laser trail. */
    const val RAINBOW_DEGREES_PER_WORLD_UNIT: Float = 0.45f

    /** Ambient rainbow hue rotation speed in degrees per second. */
    const val RAINBOW_DEGREES_PER_SECOND: Float = 90f

    fun lifetimeForStyle(style: LaserPointerStyle): Long = when (style) {
        LaserPointerStyle.SOLID_LINE,
        LaserPointerStyle.HOLLOW_LINE,
        -> TRAIL_LIFETIME_MS
        LaserPointerStyle.DOT -> DOT_FADE_LIFETIME_MS
    }

    fun holdDurationForStyle(style: LaserPointerStyle): Long = when (style) {
        LaserPointerStyle.SOLID_LINE,
        LaserPointerStyle.HOLLOW_LINE,
        -> TRAIL_HOLD_MS
        LaserPointerStyle.DOT -> 0L
    }

    /**
     * Returns normalized remaining life in `[0f, 1f]` where `1f` is fully visible and `0f` is expired.
     * Points remain at full `1f` opacity during [holdMs], then smoothly ease out until [lifetimeMs].
     */
    fun pointAlpha(
        pointTimestampMs: Long,
        nowMs: Long,
        lifetimeMs: Long,
        holdMs: Long = 0L,
    ): Float {
        if (lifetimeMs <= 0L) return 0f
        val ageMs = (nowMs - pointTimestampMs).coerceAtLeast(0L)
        if (ageMs >= lifetimeMs) return 0f
        val effectiveHold = holdMs.coerceIn(0L, lifetimeMs)
        if (ageMs <= effectiveHold) return 1f
        val fadeDuration = (lifetimeMs - effectiveHold).coerceAtLeast(1L)
        val linear = 1f - ((ageMs - effectiveHold).toFloat() / fadeDuration.toFloat())
        return linear * linear
    }

    /**
     * Appends a new sample point in world coordinates if it is sufficiently far from the previous
     * sample (or if the list is empty), updating cumulative world arc length for rainbow mapping.
     */
    fun appendPointIfNeeded(
        points: List<LaserTrailPoint>,
        worldX: Float,
        worldY: Float,
        nowMs: Long,
        style: LaserPointerStyle,
    ): List<LaserTrailPoint> {
        if (style == LaserPointerStyle.DOT) {
            val prevDist = points.lastOrNull()?.let { prev ->
                prev.cumulativeDistWorld + hypot(worldX - prev.worldX, worldY - prev.worldY)
            } ?: 0f
            return listOf(
                LaserTrailPoint(
                    worldX = worldX,
                    worldY = worldY,
                    timestampMs = nowMs,
                    cumulativeDistWorld = prevDist,
                ),
            )
        }
        val last = points.lastOrNull()
        if (last == null) {
            return listOf(
                LaserTrailPoint(
                    worldX = worldX,
                    worldY = worldY,
                    timestampMs = nowMs,
                    cumulativeDistWorld = 0f,
                ),
            )
        }
        val dist = hypot(worldX - last.worldX, worldY - last.worldY)
        if (dist < MIN_SAMPLE_DISTANCE_WORLD) {
            // Refresh timestamp of latest point if user holds the stylus stationary so the tip stays lit
            if (nowMs - last.timestampMs >= 32L) {
                return points.dropLast(1) + last.copy(timestampMs = nowMs)
            }
            return points
        }
        return points + LaserTrailPoint(
            worldX = worldX,
            worldY = worldY,
            timestampMs = nowMs,
            cumulativeDistWorld = last.cumulativeDistWorld + dist,
        )
    }

    /**
     * Returns normalized opacity in `[0f, 1f]` for an entire [LaserStroke].
     * While the pointer is still touching the screen ([LaserStroke.isActive] == true), the trail
     * remains at full `1f` opacity. Countdown begins only after the pointer lifts ([LaserStroke.endedAtMs]).
     */
    fun strokeAlpha(stroke: LaserStroke, nowMs: Long): Float {
        if (stroke.isActive) return 1f
        val liftMs = stroke.endedAtMs ?: stroke.points.lastOrNull()?.timestampMs ?: return 0f
        return pointAlpha(
            pointTimestampMs = liftMs,
            nowMs = nowMs,
            lifetimeMs = lifetimeForStyle(stroke.style),
            holdMs = holdDurationForStyle(stroke.style),
        )
    }

    /**
     * Prunes finished strokes once their post-lift lifetime has elapsed.
     * Active strokes (pointer still down) are never pruned.
     */
    fun pruneExpiredStrokes(strokes: List<LaserStroke>, nowMs: Long): List<LaserStroke> {
        if (strokes.isEmpty()) return emptyList()
        val result = ArrayList<LaserStroke>(strokes.size)
        for (stroke in strokes) {
            if (stroke.isActive) {
                if (stroke.style == LaserPointerStyle.DOT) {
                    result.add(stroke.copy(points = stroke.points.takeLast(1)))
                } else {
                    result.add(stroke)
                }
                continue
            }
            val liftMs = stroke.endedAtMs ?: stroke.points.lastOrNull()?.timestampMs ?: continue
            val lifetime = lifetimeForStyle(stroke.style)
            if (stroke.points.isNotEmpty() && nowMs - liftMs < lifetime) {
                result.add(stroke)
            }
        }
        return result
    }

    /**
     * Computes a vivid neon rainbow ARGB color for a given arc distance and clock time.
     * Pure HSV-to-RGB conversion (zero Android framework dependency for JVM unit tests).
     */
    fun rainbowArgb(cumulativeDistWorld: Float, nowMs: Long): Int {
        val rawHue = (
            cumulativeDistWorld * RAINBOW_DEGREES_PER_WORLD_UNIT +
                (nowMs.toDouble() / 1000.0 * RAINBOW_DEGREES_PER_SECOND).toFloat()
            ) % 360f
        val hue = if (rawHue < 0f) rawHue + 360f else rawHue
        return hsvToOpaqueArgb(hue = hue, saturation = 0.92f, value = 1.0f)
    }

    internal fun hsvToOpaqueArgb(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (rf, gf, bf) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rf + m) * 255f).toInt().coerceIn(0, 255)
        val g = ((gf + m) * 255f).toInt().coerceIn(0, 255)
        val b = ((bf + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun resolveColorArgb(
        colorMode: LaserPointerColorMode,
        singleColorArgb: Int,
        cumulativeDistWorld: Float,
        nowMs: Long,
    ): Int = when (colorMode) {
        LaserPointerColorMode.RAINBOW -> rainbowArgb(cumulativeDistWorld, nowMs)
        LaserPointerColorMode.SINGLE_COLOR -> singleColorArgb or (0xFF shl 24)
    }
}
