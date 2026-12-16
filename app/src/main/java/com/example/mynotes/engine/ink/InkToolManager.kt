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
        const val HIGHLIGHTER_MIN_THICKNESS = 6.0f
        const val HIGHLIGHTER_MAX_THICKNESS = 48.0f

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
     * Uses official `StockBrushes` families for pressure/tilt dynamics.
     */
    fun createBrush(config: BrushToolConfig): Brush = when (config.toolType) {
        ToolType.HIGHLIGHTER -> Brush.createWithColorIntArgb(
            family = StockBrushes.highlighter(),
            colorIntArgb = withAlpha(config.colorArgb, config.highlighterAlpha),
            size = config.sizePx,
            epsilon = DEFAULT_EPSILON,
        )
        ToolType.PEN, ToolType.ERASER, ToolType.LASSO -> Brush.createWithColorIntArgb(
            family = StockBrushes.pressurePen(),
            colorIntArgb = config.colorArgb,
            size = config.sizePx,
            epsilon = DEFAULT_EPSILON,
        )
    }

    fun createBrush(
        toolType: ToolType,
        colorPreset: InkColorPreset,
        widthPreset: StrokeWidthPreset,
    ): Brush = createBrush(
        toolType = toolType,
        colorPreset = colorPreset,
        sizePx = resolveSizePx(toolType, widthPreset),
    )

    fun createBrush(
        toolType: ToolType,
        colorPreset: InkColorPreset,
        sizePx: Float,
    ): Brush = createBrush(
        BrushToolConfig(
            toolType = toolType,
            colorArgb = colorPreset.colorArgb,
            sizePx = StrokeThicknessSlots.clampThickness(toolType, sizePx),
            highlighterAlpha = DEFAULT_HIGHLIGHTER_ALPHA,
        ),
    )
}
