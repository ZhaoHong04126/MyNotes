package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.InkColorPalette

/**
 * Snapshot of the decoupled Pen and Highlighter toolbar ink color palettes.
 * - Pen defaults to 3 core colors: Black, Blue, Red.
 * - Highlighter defaults to 5 pastel colors: Pastel Yellow, Soft Pink, Mint Green, Sky Blue, Lavender.
 */
data class InkColorPalettePrefsState(
    val penColors: List<Int> = InkColorPalette.DEFAULT_COLORS,
    val selectedPenColorIndex: Int = 0,
    val highlighterColors: List<Int> = InkColorPalette.DEFAULT_HIGHLIGHTER_COLORS,
    val selectedHighlighterColorIndex: Int = 0,
) {
    // Convenience aliases matching Pen defaults for tests/callers
    val colors: List<Int> get() = penColors
    val selectedColorIndex: Int get() = selectedPenColorIndex
    val selectedColorArgb: Int
        get() = penColors.getOrElse(selectedPenColorIndex) { InkColorPalette.BLACK_ARGB }
    val selectedHighlighterColorArgb: Int
        get() = highlighterColors.getOrElse(selectedHighlighterColorIndex) {
            InkColorPalette.HIGHLIGHTER_YELLOW_ARGB
        }
}

/**
 * Abstraction for persisting independent Pen and Highlighter color palettes across app restarts.
 */
interface InkColorPaletteStore {
    fun load(): InkColorPalettePrefsState
    fun savePalette(toolType: ToolType, colors: List<Int>)
    fun saveSelectedColorIndex(toolType: ToolType, index: Int)

    // Convenience defaults for Pen
    fun savePalette(colors: List<Int>) = savePalette(ToolType.PEN, colors)
    fun saveSelectedColorIndex(index: Int) = saveSelectedColorIndex(ToolType.PEN, index)
}

/**
 * SharedPreferences-backed implementation of [InkColorPaletteStore] storing Pen and Highlighter
 * palettes under separate keys so switching tools never overwrites the other tool's colors.
 */
class SharedPreferencesInkColorPaletteStore(
    context: Context,
) : InkColorPaletteStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): InkColorPalettePrefsState {
        val penPalette = loadPenPalette()
        val penSelectedIndex = if (prefs.contains(KEY_PEN_SELECTED_INDEX)) {
            prefs.getInt(KEY_PEN_SELECTED_INDEX, 0).coerceIn(0, penPalette.lastIndex)
        } else {
            val legacySelected = prefs.getString(KEY_LEGACY_SELECTED_COLOR, null)
                ?.let(InkColorPalette::parseHexRgb)
            penPalette.indexOf(legacySelected).takeIf { it >= 0 } ?: 0
        }

        val highlighterPalette = loadHighlighterPalette()
        val highlighterSelectedIndex = prefs.getInt(KEY_HIGHLIGHTER_SELECTED_INDEX, 0)
            .coerceIn(0, highlighterPalette.lastIndex)

        return InkColorPalettePrefsState(
            penColors = penPalette,
            selectedPenColorIndex = penSelectedIndex,
            highlighterColors = highlighterPalette,
            selectedHighlighterColorIndex = highlighterSelectedIndex,
        )
    }

    override fun savePalette(toolType: ToolType, colors: List<Int>) {
        val normalizedTool = normalizeTool(toolType)
        val sanitized = normalizePalette(normalizedTool, colors)
        val encoded = sanitized.joinToString(",") { InkColorPalette.formatHexRgb(it) }
        val key = if (normalizedTool == ToolType.HIGHLIGHTER) {
            KEY_HIGHLIGHTER_PALETTE_COLORS
        } else {
            KEY_PEN_PALETTE_COLORS
        }
        prefs.edit { putString(key, encoded) }
    }

    override fun saveSelectedColorIndex(toolType: ToolType, index: Int) {
        val key = if (normalizeTool(toolType) == ToolType.HIGHLIGHTER) {
            KEY_HIGHLIGHTER_SELECTED_INDEX
        } else {
            KEY_PEN_SELECTED_INDEX
        }
        prefs.edit { putInt(key, index.coerceAtLeast(0)) }
    }

    private fun loadPenPalette(): List<Int> {
        val rawFullPalette = prefs.getString(KEY_PEN_PALETTE_COLORS, null)
        return if (rawFullPalette != null) {
            val parsed = rawFullPalette
                .split(',')
                .mapNotNull(InkColorPalette::parseHexRgb)
            if (parsed.size >= InkColorPalette.DEFAULT_COLOR_COUNT) {
                parsed
            } else {
                InkColorPalette.DEFAULT_COLORS
            }
        } else {
            val legacyCustom = prefs.getString(KEY_LEGACY_CUSTOM_COLORS, null).orEmpty()
                .split(',')
                .mapNotNull(InkColorPalette::parseHexRgb)
                .filter { it !in InkColorPalette.DEFAULT_COLORS }
                .distinct()
            InkColorPalette.DEFAULT_COLORS + legacyCustom
        }
    }

    private fun loadHighlighterPalette(): List<Int> {
        val raw = prefs.getString(KEY_HIGHLIGHTER_PALETTE_COLORS, null) ?: return InkColorPalette.DEFAULT_HIGHLIGHTER_COLORS
        val parsed = raw.split(',').mapNotNull(InkColorPalette::parseHexRgb)
        return if (parsed.size >= InkColorPalette.DEFAULT_HIGHLIGHTER_COLOR_COUNT) {
            parsed
        } else {
            InkColorPalette.DEFAULT_HIGHLIGHTER_COLORS
        }
    }

    private fun normalizeTool(toolType: ToolType): ToolType =
        if (toolType == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN

    companion object {
        private const val PREFS_NAME = "mynotes_ink_color_palette_prefs"
        private const val KEY_PEN_PALETTE_COLORS = "palette_colors_hex_csv"
        private const val KEY_PEN_SELECTED_INDEX = "selected_color_index"
        private const val KEY_HIGHLIGHTER_PALETTE_COLORS = "highlighter_palette_colors_hex_csv"
        private const val KEY_HIGHLIGHTER_SELECTED_INDEX = "highlighter_selected_color_index"
        private const val KEY_LEGACY_CUSTOM_COLORS = "custom_colors_hex_csv"
        private const val KEY_LEGACY_SELECTED_COLOR = "selected_color_hex"

        internal fun normalizePalette(toolType: ToolType, colors: List<Int>): List<Int> {
            val defaults = InkColorPalette.defaultColorsFor(toolType)
            val opaque = colors.map(InkColorPalette::toOpaqueArgb)
            return if (opaque.size >= defaults.size) {
                opaque
            } else {
                opaque + defaults.drop(opaque.size)
            }
        }
    }
}

/**
 * In-memory [InkColorPaletteStore] for unit tests and previews.
 */
class InMemoryInkColorPaletteStore(
    initialState: InkColorPalettePrefsState = InkColorPalettePrefsState(),
) : InkColorPaletteStore {

    private var state = initialState

    override fun load(): InkColorPalettePrefsState = state

    override fun savePalette(toolType: ToolType, colors: List<Int>) {
        if (toolType == ToolType.HIGHLIGHTER) {
            val normalized = SharedPreferencesInkColorPaletteStore.normalizePalette(ToolType.HIGHLIGHTER, colors)
            state = state.copy(
                highlighterColors = normalized,
                selectedHighlighterColorIndex = state.selectedHighlighterColorIndex.coerceIn(0, normalized.lastIndex),
            )
        } else {
            val normalized = SharedPreferencesInkColorPaletteStore.normalizePalette(ToolType.PEN, colors)
            state = state.copy(
                penColors = normalized,
                selectedPenColorIndex = state.selectedPenColorIndex.coerceIn(0, normalized.lastIndex),
            )
        }
    }

    override fun saveSelectedColorIndex(toolType: ToolType, index: Int) {
        state = if (toolType == ToolType.HIGHLIGHTER) {
            state.copy(
                selectedHighlighterColorIndex = index.coerceIn(0, state.highlighterColors.lastIndex),
            )
        } else {
            state.copy(
                selectedPenColorIndex = index.coerceIn(0, state.penColors.lastIndex),
            )
        }
    }
}
