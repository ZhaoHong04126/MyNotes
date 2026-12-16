package com.example.mynotes.engine.ink

import android.annotation.SuppressLint
import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushBehavior.OutOfRange
import androidx.ink.brush.BrushBehavior.Source
import androidx.ink.brush.BrushBehavior.Target
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushTip
import androidx.ink.brush.EasingFunction
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.InputToolType
import androidx.ink.brush.StockBrushes

/**
 * Five distinct pen styles mapped to Jetpack Ink [BrushFamily] dynamics:
 * 1. [FOUNTAIN] (鋼筆) — `StockBrushes.pressurePen()`, crisp tapering general handwriting.
 * 2. [CALLIGRAPHY] (書法筆) — Slanted ribbon nib with thin horizontal / thick vertical contrast.
 * 3. [BALLPOINT] (原子筆) — `StockBrushes.marker()`, uniform clean weight for math equations.
 * 4. [PENCIL] (鉛筆) — Softer `0.72f` graphite alpha + tilt-responsive shading width.
 * 5. [BRUSH] (毛筆) — Wide `0.3x`–`2.2x` pressure-driven expressive strokes.
 */
enum class PenStyle(
    val displayNameZh: String,
    val subtitleZh: String,
    val defaultThicknessWorld: Float,
    val alphaMultiplier: Float,
    val storageFamilyId: Byte,
) {
    FOUNTAIN(
        displayNameZh = "鋼筆",
        subtitleZh = "俐落筆鋒・日常書寫",
        defaultThicknessWorld = 4.0f,
        alphaMultiplier = 1.0f,
        storageFamilyId = 0,
    ),
    CALLIGRAPHY(
        displayNameZh = "書法筆",
        subtitleZh = "斜切平頭・橫細豎粗",
        defaultThicknessWorld = 6.0f,
        alphaMultiplier = 1.0f,
        storageFamilyId = 3,
    ),
    BALLPOINT(
        displayNameZh = "原子筆",
        subtitleZh = "均勻線寬・數學公式",
        defaultThicknessWorld = 3.0f,
        alphaMultiplier = 1.0f,
        storageFamilyId = 2,
    ),
    PENCIL(
        displayNameZh = "鉛筆",
        subtitleZh = "柔和石墨・傾斜陰影",
        defaultThicknessWorld = 5.0f,
        alphaMultiplier = 0.72f,
        storageFamilyId = 4,
    ),
    BRUSH(
        displayNameZh = "毛筆",
        subtitleZh = "寬幅壓感・粗細變化",
        defaultThicknessWorld = 10.0f,
        alphaMultiplier = 1.0f,
        storageFamilyId = 5,
    );

    companion object {
        const val PENCIL_ALPHA: Float = 0.72f

        const val STORAGE_ID_FOUNTAIN: Byte = 0
        const val STORAGE_ID_BALLPOINT: Byte = 2
        const val STORAGE_ID_CALLIGRAPHY: Byte = 3
        const val STORAGE_ID_PENCIL: Byte = 4
        const val STORAGE_ID_BRUSH: Byte = 5

        fun fromNameOrDefault(name: String?): PenStyle =
            entries.firstOrNull { it.name == name } ?: FOUNTAIN

        fun fromStorageFamilyId(id: Byte): PenStyle? =
            entries.firstOrNull { it.storageFamilyId == id }

        fun defaultThicknessMap(): Map<PenStyle, Float> =
            entries.associateWith { it.defaultThicknessWorld }
    }
}

/**
 * Persisted multi-style Pen preferences, including active [PenStyle], per-style default/custom
 * stroke thickness (in Page World Units), and smart straight-line drawing mode.
 */
data class PenSettings(
    val activeStyle: PenStyle = PenStyle.FOUNTAIN,
    val straightLine: Boolean = false,
    val thicknessByStyle: Map<PenStyle, Float> = PenStyle.defaultThicknessMap(),
) {
    fun thicknessFor(style: PenStyle): Float =
        clampThickness(thicknessByStyle[style] ?: style.defaultThicknessWorld)

    val activeThicknessWorld: Float
        get() = thicknessFor(activeStyle)

    fun withThicknessFor(style: PenStyle, thicknessWorld: Float): PenSettings =
        copy(
            thicknessByStyle = thicknessByStyle + (style to clampThickness(thicknessWorld)),
        )

    companion object {
        const val MIN_THICKNESS_WORLD = StrokeThicknessSlots.PEN_MIN_THICKNESS
        const val MAX_THICKNESS_WORLD = StrokeThicknessSlots.PEN_MAX_THICKNESS

        fun clampThickness(thicknessWorld: Float): Float =
            thicknessWorld.coerceIn(MIN_THICKNESS_WORLD, MAX_THICKNESS_WORLD)
    }
}

/**
 * Lazily constructed singleton Jetpack Ink [BrushFamily] definitions for all 5 [PenStyle]s.
 *
 * Kept separate from [PenStyle] metadata so pure-JVM unit tests can inspect [PenStyle] and
 * [PenSettings] without triggering Jetpack Ink native JNI loading.
 */
@SuppressLint("RestrictedApi")
@OptIn(ExperimentalInkCustomBrushApi::class)
object PenBrushFamilies {

    private val stylusOnly = setOf(InputToolType.STYLUS)

    private val calligraphyFamily: BrushFamily by lazy {
        BrushFamily(
            tip = BrushTip(
                scaleX = 0.24f,
                scaleY = 1.25f,
                cornerRounding = 0.14f,
                rotationDegrees = 135f,
                behaviors = listOf(
                    // Subtle pressure accent on ribbon thickness
                    BrushBehavior(
                        source = Source.NORMALIZED_PRESSURE,
                        target = Target.SIZE_MULTIPLIER,
                        sourceValueRangeStart = 0.15f,
                        sourceValueRangeEnd = 1.0f,
                        targetModifierRangeStart = 0.85f,
                        targetModifierRangeEnd = 1.28f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseTimeMillis = 25L,
                        enabledToolTypes = stylusOnly,
                    ),
                    // Tilt broadens ribbon width for expressive flat-nib lettering
                    BrushBehavior(
                        source = Source.TILT_IN_RADIANS,
                        target = Target.WIDTH_MULTIPLIER,
                        sourceValueRangeStart = 0.15f,
                        sourceValueRangeEnd = 1.10f,
                        targetModifierRangeStart = 1.0f,
                        targetModifierRangeEnd = 1.35f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseTimeMillis = 25L,
                        enabledToolTypes = stylusOnly,
                    ),
                ),
            ),
            clientBrushFamilyId = "mynotes.pen.calligraphy.v1",
            inputModel = BrushFamily.SlidingWindowModel(),
        )
    }

    private val pencilFamily: BrushFamily by lazy {
        BrushFamily(
            tip = BrushTip(
                scaleX = 1.0f,
                scaleY = 0.85f,
                cornerRounding = 0.85f,
                behaviors = listOf(
                    // S Pen tilt widens the stroke to simulate graphite side-shading
                    BrushBehavior(
                        source = Source.TILT_IN_RADIANS,
                        target = Target.SIZE_MULTIPLIER,
                        sourceValueRangeStart = 0.25f,
                        sourceValueRangeEnd = 1.15f,
                        targetModifierRangeStart = 1.0f,
                        targetModifierRangeEnd = 2.15f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseCurve = EasingFunction.Predefined.EASE_IN_OUT,
                        responseTimeMillis = 25L,
                        enabledToolTypes = stylusOnly,
                    ),
                    // Gentle pressure response on graphite width
                    BrushBehavior(
                        source = Source.NORMALIZED_PRESSURE,
                        target = Target.SIZE_MULTIPLIER,
                        sourceValueRangeStart = 0.05f,
                        sourceValueRangeEnd = 1.0f,
                        targetModifierRangeStart = 0.78f,
                        targetModifierRangeEnd = 1.18f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseTimeMillis = 20L,
                        enabledToolTypes = stylusOnly,
                    ),
                    // Lighter pressure produces softer graphite shading density
                    BrushBehavior(
                        source = Source.NORMALIZED_PRESSURE,
                        target = Target.OPACITY_MULTIPLIER,
                        sourceValueRangeStart = 0.0f,
                        sourceValueRangeEnd = 0.85f,
                        targetModifierRangeStart = 0.65f,
                        targetModifierRangeEnd = 1.0f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseTimeMillis = 20L,
                        enabledToolTypes = stylusOnly,
                    ),
                ),
            ),
            clientBrushFamilyId = "mynotes.pen.pencil.v1",
            inputModel = BrushFamily.SlidingWindowModel(),
        )
    }

    private val brushFamily: BrushFamily by lazy {
        BrushFamily(
            tip = BrushTip(
                scaleX = 1.0f,
                scaleY = 1.0f,
                cornerRounding = 1.0f,
                behaviors = listOf(
                    // Wide 0.3x -> 2.2x dynamic pressure range for expressive calligraphy brush strokes
                    BrushBehavior(
                        source = Source.NORMALIZED_PRESSURE,
                        target = Target.SIZE_MULTIPLIER,
                        sourceValueRangeStart = 0.0f,
                        sourceValueRangeEnd = 1.0f,
                        targetModifierRangeStart = 0.30f,
                        targetModifierRangeEnd = 2.20f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseCurve = EasingFunction.Predefined.EASE_IN_OUT,
                        responseTimeMillis = 20L,
                        enabledToolTypes = stylusOnly,
                    ),
                    // Smooth natural brush-tip taper at the end of a stroke
                    BrushBehavior(
                        source = Source.DISTANCE_REMAINING_IN_MULTIPLES_OF_BRUSH_SIZE,
                        target = Target.SIZE_MULTIPLIER,
                        sourceValueRangeStart = 2.5f,
                        sourceValueRangeEnd = 0.0f,
                        targetModifierRangeStart = 1.0f,
                        targetModifierRangeEnd = 0.45f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                    ),
                    // Subtle extra ink flow on downward strokes
                    BrushBehavior(
                        source = Source.NORMALIZED_DIRECTION_Y,
                        target = Target.SIZE_MULTIPLIER,
                        sourceValueRangeStart = 0.35f,
                        sourceValueRangeEnd = 0.75f,
                        targetModifierRangeStart = 1.0f,
                        targetModifierRangeEnd = 1.15f,
                        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
                        responseTimeMillis = 25L,
                    ),
                ),
            ),
            clientBrushFamilyId = "mynotes.pen.brush.v1",
            inputModel = BrushFamily.SlidingWindowModel(),
        )
    }

    fun familyFor(style: PenStyle): BrushFamily = when (style) {
        PenStyle.FOUNTAIN -> StockBrushes.pressurePen()
        PenStyle.CALLIGRAPHY -> calligraphyFamily
        PenStyle.BALLPOINT -> StockBrushes.marker()
        PenStyle.PENCIL -> pencilFamily
        PenStyle.BRUSH -> brushFamily
    }

    fun styleForFamily(family: BrushFamily): PenStyle? = when (family) {
        StockBrushes.pressurePen() -> PenStyle.FOUNTAIN
        StockBrushes.marker() -> PenStyle.BALLPOINT
        calligraphyFamily -> PenStyle.CALLIGRAPHY
        pencilFamily -> PenStyle.PENCIL
        brushFamily -> PenStyle.BRUSH
        else -> null
    }
}
