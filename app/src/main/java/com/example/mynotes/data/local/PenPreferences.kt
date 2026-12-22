package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.mynotes.engine.ink.PenSettings
import com.example.mynotes.engine.ink.PenStyle

/**
 * Abstraction for persisting the active [PenStyle], per-style thickness preferences,
 * and straight-line mode across app restarts.
 */
interface PenSettingsStore {
    fun load(): PenSettings
    fun save(settings: PenSettings)
}

/**
 * SharedPreferences-backed implementation of [PenSettingsStore] providing synchronous startup
 * loading (no default flash) and async non-blocking writes via `apply()`.
 */
class SharedPreferencesPenSettingsStore(
    context: Context,
) : PenSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): PenSettings {
        val activeStyle = PenStyle.fromNameOrDefault(prefs.getString(KEY_ACTIVE_STYLE, null))
        val straightLine = prefs.getBoolean(KEY_STRAIGHT_LINE, false)

        val thicknessByStyle = PenStyle.entries.associateWith { style ->
            val raw = prefs.getFloat(thicknessKeyFor(style), style.defaultThicknessWorld)
            if (raw.isFinite()) {
                PenSettings.clampThickness(raw)
            } else {
                style.defaultThicknessWorld
            }
        }

        return PenSettings(
            activeStyle = activeStyle,
            straightLine = straightLine,
            thicknessByStyle = thicknessByStyle,
        )
    }

    override fun save(settings: PenSettings) {
        prefs.edit {
            putString(KEY_ACTIVE_STYLE, settings.activeStyle.name)
            putBoolean(KEY_STRAIGHT_LINE, settings.straightLine)

            for (style in PenStyle.entries) {
                putFloat(thicknessKeyFor(style), settings.thicknessFor(style))
            }
        }
    }

    private fun thicknessKeyFor(style: PenStyle): String = "pen_thickness_${style.name}"

    companion object {
        private const val PREFS_NAME = "mynotes_pen_prefs"
        private const val KEY_ACTIVE_STYLE = "pen_active_style"
        private const val KEY_STRAIGHT_LINE = "pen_straight_line"
    }
}

/**
 * In-memory [PenSettingsStore] for unit tests and Compose previews.
 */
class InMemoryPenSettingsStore(
    initialSettings: PenSettings = PenSettings(),
) : PenSettingsStore {

    private var current: PenSettings = normalize(initialSettings)

    override fun load(): PenSettings = current

    override fun save(settings: PenSettings) {
        current = normalize(settings)
    }

    private fun normalize(settings: PenSettings): PenSettings = PenSettings(
        activeStyle = settings.activeStyle,
        straightLine = settings.straightLine,
        thicknessByStyle = PenStyle.entries.associateWith { style ->
            settings.thicknessFor(style)
        },
    )
}
