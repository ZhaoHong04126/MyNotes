package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.mynotes.domain.model.ToolType
import com.example.mynotes.engine.ink.StrokeThicknessSlots

/**
 * Snapshot of persisted 3-slot stroke thickness preferences for Pen and Highlighter.
 */
data class StrokeThicknessPrefsState(
    val penSlots: StrokeThicknessSlots = StrokeThicknessSlots.DEFAULT_PEN,
    val highlighterSlots: StrokeThicknessSlots = StrokeThicknessSlots.DEFAULT_HIGHLIGHTER,
    val selectedPenSlot: Int = 0,
    val selectedHighlighterSlot: Int = 1,
)

/**
 * Abstraction for persisting user-customized 3-slot stroke thicknesses across app restarts.
 */
interface StrokeThicknessStore {
    fun load(): StrokeThicknessPrefsState
    fun saveSlotThickness(toolType: ToolType, slotIndex: Int, thickness: Float)
    fun saveSelectedSlot(toolType: ToolType, slotIndex: Int)
}

/**
 * SharedPreferences-backed implementation of [StrokeThicknessStore] providing synchronous startup
 * loading (no default flash) and async non-blocking writes via `apply()`.
 */
class SharedPreferencesStrokeThicknessStore(
    context: Context,
) : StrokeThicknessStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): StrokeThicknessPrefsState {
        val penSlots = StrokeThicknessSlots(
            slot0Thickness = readClamped(ToolType.PEN, 0),
            slot1Thickness = readClamped(ToolType.PEN, 1),
            slot2Thickness = readClamped(ToolType.PEN, 2),
        )
        val highlighterSlots = StrokeThicknessSlots(
            slot0Thickness = readClamped(ToolType.HIGHLIGHTER, 0),
            slot1Thickness = readClamped(ToolType.HIGHLIGHTER, 1),
            slot2Thickness = readClamped(ToolType.HIGHLIGHTER, 2),
        )
        val selectedPenSlot = prefs.getInt(KEY_PEN_SELECTED_SLOT, 0)
            .coerceIn(0, StrokeThicknessSlots.SLOT_COUNT - 1)
        val selectedHighlighterSlot = prefs.getInt(KEY_HIGHLIGHTER_SELECTED_SLOT, 1)
            .coerceIn(0, StrokeThicknessSlots.SLOT_COUNT - 1)

        return StrokeThicknessPrefsState(
            penSlots = penSlots,
            highlighterSlots = highlighterSlots,
            selectedPenSlot = selectedPenSlot,
            selectedHighlighterSlot = selectedHighlighterSlot,
        )
    }

    override fun saveSlotThickness(toolType: ToolType, slotIndex: Int, thickness: Float) {
        if (slotIndex !in 0 until StrokeThicknessSlots.SLOT_COUNT) return
        val normalizedTool = normalizeTool(toolType)
        val clamped = StrokeThicknessSlots.clampThickness(normalizedTool, thickness)
        prefs.edit { putFloat(slotKey(normalizedTool, slotIndex), clamped) }
    }

    override fun saveSelectedSlot(toolType: ToolType, slotIndex: Int) {
        val clampedSlot = slotIndex.coerceIn(0, StrokeThicknessSlots.SLOT_COUNT - 1)
        val key = if (normalizeTool(toolType) == ToolType.HIGHLIGHTER) {
            KEY_HIGHLIGHTER_SELECTED_SLOT
        } else {
            KEY_PEN_SELECTED_SLOT
        }
        prefs.edit { putInt(key, clampedSlot) }
    }

    private fun readClamped(toolType: ToolType, slotIndex: Int): Float {
        val defaultVal = StrokeThicknessSlots.defaultForSlot(toolType, slotIndex)
        val raw = prefs.getFloat(slotKey(toolType, slotIndex), defaultVal)
        return if (raw.isFinite()) {
            StrokeThicknessSlots.clampThickness(toolType, raw)
        } else {
            defaultVal
        }
    }

    private fun normalizeTool(toolType: ToolType): ToolType =
        if (toolType == ToolType.HIGHLIGHTER) ToolType.HIGHLIGHTER else ToolType.PEN

    private fun slotKey(toolType: ToolType, slotIndex: Int): String =
        if (toolType == ToolType.HIGHLIGHTER) {
            "highlighter_slot_${slotIndex}_thickness"
        } else {
            "pen_slot_${slotIndex}_thickness"
        }

    companion object {
        private const val PREFS_NAME = "mynotes_stroke_thickness_prefs"
        private const val KEY_PEN_SELECTED_SLOT = "pen_selected_slot"
        private const val KEY_HIGHLIGHTER_SELECTED_SLOT = "highlighter_selected_slot"
    }
}

/**
 * In-memory [StrokeThicknessStore] useful for unit tests and previews.
 */
class InMemoryStrokeThicknessStore(
    initialState: StrokeThicknessPrefsState = StrokeThicknessPrefsState(),
) : StrokeThicknessStore {

    private var state = initialState

    override fun load(): StrokeThicknessPrefsState = state

    override fun saveSlotThickness(toolType: ToolType, slotIndex: Int, thickness: Float) {
        if (slotIndex !in 0 until StrokeThicknessSlots.SLOT_COUNT) return
        if (toolType == ToolType.HIGHLIGHTER) {
            val clamped = StrokeThicknessSlots.clampThickness(ToolType.HIGHLIGHTER, thickness)
            state = state.copy(highlighterSlots = state.highlighterSlots.withSlot(slotIndex, clamped))
        } else {
            val clamped = StrokeThicknessSlots.clampThickness(ToolType.PEN, thickness)
            state = state.copy(penSlots = state.penSlots.withSlot(slotIndex, clamped))
        }
    }

    override fun saveSelectedSlot(toolType: ToolType, slotIndex: Int) {
        val clamped = slotIndex.coerceIn(0, StrokeThicknessSlots.SLOT_COUNT - 1)
        state = if (toolType == ToolType.HIGHLIGHTER) {
            state.copy(selectedHighlighterSlot = clamped)
        } else {
            state.copy(selectedPenSlot = clamped)
        }
    }
}
