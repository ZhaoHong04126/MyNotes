package com.example.mynotes.engine.ink

import androidx.ink.brush.Brush
import androidx.ink.brush.StockBrushes
import com.example.mynotes.domain.model.ToolType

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
    FINE("Fine", penSizePx = 2.5f, highlighterSizePx = 16.0f),
    MEDIUM("Medium", penSizePx = 5.0f, highlighterSizePx = 24.0f),
    THICK("Thick", penSizePx = 9.0f, highlighterSizePx = 34.0f),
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
        BrushToolConfig(
            toolType = toolType,
            colorArgb = colorPreset.colorArgb,
            sizePx = resolveSizePx(toolType, widthPreset),
            highlighterAlpha = DEFAULT_HIGHLIGHTER_ALPHA,
        ),
    )
}
