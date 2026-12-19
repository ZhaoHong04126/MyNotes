package com.example.mynotes.engine.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import com.example.mynotes.domain.model.ToolType
import java.util.Locale
import kotlin.math.pow

/**
 * Curated ink color palette optimized for tablet note-taking readability.
 */
enum class InkColorPreset(
    val displayName: String,
    val colorArgb: Int,
) {
    BLACK("Black", 0xFF1C1F26.toInt()),
    BLUE("Blue", 0xFF1E5AA8.toInt()),
    RED("Red", 0xFFC62828.toInt()),
    GREEN("Green", 0xFF2E7D32.toInt()),
    YELLOW("Yellow", 0xFFF9A825.toInt()),
}

/**
 * Three tactile stroke thickness presets calibrated in **Page World Units**
 * (relative to `DocumentLayout.PAGE_WIDTH_WORLD = 1000f`) so pen widths stay naturally
 * proportional to ruled/grid lines at any tablet DPI and zoom level.
 */
enum class StrokeWidthPreset(
    val displayName: String,
    val penSizePx: Float,
    val highlighterSizePx: Float,
) {
    FINE("Fine", penSizePx = 2.5f, highlighterSizePx = 14.0f),
    MEDIUM("Medium", penSizePx = 5.0f, highlighterSizePx = 22.0f),
    THICK("Thick", penSizePx = 9.0f, highlighterSizePx = 32.0f),
}

/**
 * Customizable 3-slot stroke thickness configuration (in Page World Units) for a drawing tool.
 */
data class StrokeThicknessSlots(
    val slot0Thickness: Float,
    val slot1Thickness: Float,
    val slot2Thickness: Float,
) {
    operator fun get(slotIndex: Int): Float = when (slotIndex) {
        0 -> slot0Thickness
        1 -> slot1Thickness
        2 -> slot2Thickness
        else -> slot0Thickness
    }

    fun withSlot(slotIndex: Int, value: Float): StrokeThicknessSlots = when (slotIndex) {
        0 -> copy(slot0Thickness = value)
        1 -> copy(slot1Thickness = value)
        2 -> copy(slot2Thickness = value)
        else -> this
    }

    fun toList(): List<Float> = listOf(slot0Thickness, slot1Thickness, slot2Thickness)

    companion object {
        const val SLOT_COUNT = 3

        const val PEN_MIN_THICKNESS = 1.0f
        const val PEN_MAX_THICKNESS = 25.0f
        const val HIGHLIGHTER_MIN_THICKNESS = 8.0f
        const val HIGHLIGHTER_MAX_THICKNESS = 50.0f

        /** Calibration factor mapping Page World Units to millimeter display labels (2.5 -> 0.4 mm, 25.0 -> 4.0 mm). */
        const val WORLD_UNITS_TO_MM = 0.16f

        val DEFAULT_PEN = StrokeThicknessSlots(
            slot0Thickness = StrokeWidthPreset.FINE.penSizePx,
            slot1Thickness = StrokeWidthPreset.MEDIUM.penSizePx,
            slot2Thickness = StrokeWidthPreset.THICK.penSizePx,
        )

        val DEFAULT_HIGHLIGHTER = StrokeThicknessSlots(
            slot0Thickness = StrokeWidthPreset.FINE.highlighterSizePx,
            slot1Thickness = StrokeWidthPreset.MEDIUM.highlighterSizePx,
            slot2Thickness = StrokeWidthPreset.THICK.highlighterSizePx,
        )

        fun defaultSlotsFor(toolType: ToolType): StrokeThicknessSlots = when (toolType) {
            ToolType.HIGHLIGHTER -> DEFAULT_HIGHLIGHTER
            else -> DEFAULT_PEN
        }

        fun defaultForSlot(toolType: ToolType, slotIndex: Int): Float =
            defaultSlotsFor(toolType)[slotIndex]

        fun rangeFor(toolType: ToolType): ClosedFloatingPointRange<Float> = when (toolType) {
            ToolType.HIGHLIGHTER -> HIGHLIGHTER_MIN_THICKNESS..HIGHLIGHTER_MAX_THICKNESS
            else -> PEN_MIN_THICKNESS..PEN_MAX_THICKNESS
        }

        fun clampThickness(toolType: ToolType, thickness: Float): Float {
            val range = rangeFor(toolType)
            return thickness.coerceIn(range.start, range.endInclusive)
        }

        fun formatThicknessMm(worldUnits: Float): String {
            val mm = worldUnits * WORLD_UNITS_TO_MM
            return String.format(Locale.US, "%.1f mm", mm)
        }

        /**
         * Computes a visually well-proportioned dot diameter (in dp) for a toolbar slot button
         * so changes across the full slider range are immediately visible inside a 34.dp circle.
         */
        fun toolbarDotDiameterDp(toolType: ToolType, thickness: Float): Float {
            val range = rangeFor(toolType)
            val fraction = ((thickness - range.start) / (range.endInclusive - range.start))
                .coerceIn(0f, 1f)
            return if (toolType == ToolType.HIGHLIGHTER) {
                6f + 16f * fraction.pow(0.85f)
            } else {
                4.5f + 17.5f * fraction.pow(0.65f)
            }
        }
    }
}

/**
 * Factory and helper for building Jetpack Ink [Brush] instances from app tool settings.
 */
object InkToolManager {
    private const val DEFAULT_EPSILON = 0.05f
    const val DEFAULT_HIGHLIGHTER_ALPHA = 0.35f
    const val DEFAULT_ERASER_RADIUS_PX = 18f

    /**
     * Resolves the effective stroke size in world pixels for the given tool and width preset.
     */
    fun resolveSizePx(toolType: ToolType, widthPreset: StrokeWidthPreset): Float = when (toolType) {
        ToolType.HIGHLIGHTER -> widthPreset.highlighterSizePx
        else -> widthPreset.penSizePx
    }

    /**
     * Applies translucent alpha to an ARGB color integer while preserving RGB channels.
     */
    fun withAlpha(colorArgb: Int, alphaFraction: Float): Int {
        val clampedAlpha = (alphaFraction.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (clampedAlpha shl 24) or (colorArgb and 0x00FFFFFF)
    }

    /**
     * Builds a Jetpack Ink [Brush] for drawing tools (`PEN` or `HIGHLIGHTER`).
     * Uses official `StockBrushes` and [PenBrushFamilies] for pen-style-specific pressure/tilt dynamics.
     */
    fun createBrush(config: BrushToolConfig): Brush = when (config.toolType) {
        ToolType.HIGHLIGHTER -> Brush.createWithColorIntArgb(
            family = StockBrushes.highlighter(),
            colorIntArgb = withAlpha(config.colorArgb, config.highlighterAlpha),
            size = config.sizePx,
            epsilon = DEFAULT_EPSILON,
        )
        ToolType.PEN, ToolType.SHAPE, ToolType.ERASER, ToolType.LASSO, ToolType.TEXT -> {
            val effectiveColor = if (config.penStyle.alphaMultiplier < 0.999f) {
                withAlpha(config.colorArgb, config.penStyle.alphaMultiplier)
            } else {
                config.colorArgb
            }
            Brush.createWithColorIntArgb(
                family = PenBrushFamilies.familyFor(config.penStyle),
                colorIntArgb = effectiveColor,
                size = config.sizePx,
                epsilon = DEFAULT_EPSILON,
            )
        }
    }

    fun createBrush(
        toolType: ToolType,
        colorPreset: InkColorPreset,
        widthPreset: StrokeWidthPreset,
        penStyle: PenStyle = PenStyle.FOUNTAIN,
    ): Brush = createBrush(
        toolType = toolType,
        colorPreset = colorPreset,
        sizePx = resolveSizePx(toolType, widthPreset),
        penStyle = penStyle,
    )

    fun createBrush(
        toolType: ToolType,
        colorPreset: InkColorPreset,
        sizePx: Float,
        penStyle: PenStyle = PenStyle.FOUNTAIN,
    ): Brush = createBrush(
        toolType = toolType,
        colorArgb = colorPreset.colorArgb,
        sizePx = sizePx,
        penStyle = penStyle,
    )

    fun createBrush(
        toolType: ToolType,
        colorArgb: Int,
        sizePx: Float,
        highlighterAlpha: Float = DEFAULT_HIGHLIGHTER_ALPHA,
        penStyle: PenStyle = PenStyle.FOUNTAIN,
    ): Brush = createBrush(
        BrushToolConfig(
            toolType = toolType,
            penStyle = penStyle,
            colorArgb = colorArgb or (0xFF shl 24),
            sizePx = StrokeThicknessSlots.clampThickness(toolType, sizePx),
            highlighterAlpha = highlighterAlpha.coerceIn(0.05f, 1f),
        ),
    )
}

/**
 * Curated default ink colors (strictly Black, Blue, Red), quick-pick study colors,
 * and ARGB / Hex / HSV conversion utilities for the customizable toolbar color palette.
 */
object InkColorPalette {
    val BLACK_ARGB: Int = 0xFF1A1C1E.toInt()
    val BLUE_ARGB: Int = 0xFF1565C0.toInt()
    val RED_ARGB: Int = 0xFFC62828.toInt()

    /** The 3 core default Pen colors always pinned at the start of the Pen toolbar. */
    val DEFAULT_COLORS: List<Int> = listOf(
        BLACK_ARGB,
        BLUE_ARGB,
        RED_ARGB,
    )

    const val DEFAULT_COLOR_COUNT: Int = 3

    val HIGHLIGHTER_YELLOW_ARGB: Int = 0xFFFFEB3B.toInt()
    val HIGHLIGHTER_PINK_ARGB: Int = 0xFFF48FB1.toInt()
    val HIGHLIGHTER_MINT_ARGB: Int = 0xFFA5D6A7.toInt()
    val HIGHLIGHTER_SKY_ARGB: Int = 0xFF90CAF9.toInt()
    val HIGHLIGHTER_LAVENDER_ARGB: Int = 0xFFCE93D8.toInt()

    /** The 5 pastel default Highlighter colors independent of the Pen palette. */
    val DEFAULT_HIGHLIGHTER_COLORS: List<Int> = listOf(
        HIGHLIGHTER_YELLOW_ARGB,
        HIGHLIGHTER_PINK_ARGB,
        HIGHLIGHTER_MINT_ARGB,
        HIGHLIGHTER_SKY_ARGB,
        HIGHLIGHTER_LAVENDER_ARGB,
    )

    const val DEFAULT_HIGHLIGHTER_COLOR_COUNT: Int = 5

    fun defaultColorsFor(toolType: ToolType): List<Int> =
        if (toolType == ToolType.HIGHLIGHTER) DEFAULT_HIGHLIGHTER_COLORS else DEFAULT_COLORS

    fun defaultColorCountFor(toolType: ToolType): Int =
        if (toolType == ToolType.HIGHLIGHTER) DEFAULT_HIGHLIGHTER_COLOR_COUNT else DEFAULT_COLOR_COUNT

    fun isDefaultColorIndex(toolType: ToolType, index: Int): Boolean =
        index in 0 until defaultColorCountFor(toolType)

    data class NamedStudyColor(
        val nameZh: String,
        val colorArgb: Int,
    )

    /** Curated study colors shown in the Custom Color Picker quick grid. */
    val PRESET_STUDY_COLORS: List<NamedStudyColor> = listOf(
        NamedStudyColor("翠綠", 0xFF2E7D32.toInt()),
        NamedStudyColor("亮黃", 0xFFF9A825.toInt()),
        NamedStudyColor("琥珀橘", 0xFFEF6C00.toInt()),
        NamedStudyColor("紫羅蘭", 0xFF7B1FA2.toInt()),
        NamedStudyColor("青綠", 0xFF00796B.toInt()),
        NamedStudyColor("玫粉", 0xFFD81B60.toInt()),
        NamedStudyColor("咖啡棕", 0xFF6D4C41.toInt()),
        NamedStudyColor("灰藍", 0xFF607D8B.toInt()),
    )

    fun toOpaqueArgb(colorArgb: Int): Int = colorArgb or (0xFF shl 24)

    fun isDefaultColorIndex(index: Int): Boolean = index in 0 until DEFAULT_COLOR_COUNT

    fun formatHexRgb(colorArgb: Int): String =
        String.format(Locale.US, "#%06X", colorArgb and 0x00FFFFFF)

    /**
     * Parses a `#RRGGBB` or `RRGGBB` hex string into an opaque ARGB integer, or returns `null`.
     */
    fun parseHexRgb(input: String): Int? {
        val cleaned = input.trim().removePrefix("#")
        if (cleaned.length != 6) return null
        val rgb = cleaned.toIntOrNull(16) ?: return null
        return (0xFF shl 24) or (rgb and 0x00FFFFFF)
    }

    fun chineseDisplayName(colorArgb: Int): String {
        val opaque = toOpaqueArgb(colorArgb)
        return when (opaque) {
            BLACK_ARGB -> "黑色"
            BLUE_ARGB -> "藍色"
            RED_ARGB -> "紅色"
            HIGHLIGHTER_YELLOW_ARGB -> "柔黃"
            HIGHLIGHTER_PINK_ARGB -> "粉紅"
            HIGHLIGHTER_MINT_ARGB -> "薄荷綠"
            HIGHLIGHTER_SKY_ARGB -> "天空藍"
            HIGHLIGHTER_LAVENDER_ARGB -> "薰衣草紫"
            else -> PRESET_STUDY_COLORS.firstOrNull { it.colorArgb == opaque }?.nameZh
                ?: formatHexRgb(opaque)
        }
    }

    /**
     * Pure-Kotlin HSV (`hue` in `0..360`, `saturation` in `0..1`, `value` in `0..1`) to opaque ARGB.
     */
    fun hsvToArgb(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * Pure-Kotlin opaque ARGB to HSV (`Triple(hue 0..360, saturation 0..1, value 0..1)`).
     */
    fun argbToHsv(colorArgb: Int): Triple<Float, Float, Float> {
        val r = ((colorArgb shr 16) and 0xFF) / 255f
        val g = ((colorArgb shr 8) and 0xFF) / 255f
        val b = (colorArgb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min

        val hue = when {
            delta < 1e-6f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (max < 1e-6f) 0f else delta / max
        return Triple(hue, sat, max)
    }
}
