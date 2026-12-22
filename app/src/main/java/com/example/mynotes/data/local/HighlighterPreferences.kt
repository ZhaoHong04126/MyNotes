package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.mynotes.engine.ink.HighlighterSettings

/**
 * Abstraction for persisting independent Highlighter settings (width, opacity, straight-line mode)
 * across app restarts.
 */
interface HighlighterSettingsStore {
    fun load(): HighlighterSettings
    fun save(settings: HighlighterSettings)
}

/**
 * SharedPreferences-backed implementation of [HighlighterSettingsStore].
 */
class SharedPreferencesHighlighterSettingsStore(
    context: Context,
) : HighlighterSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): HighlighterSettings {
        val rawWidth = prefs.getFloat(KEY_WIDTH_WORLD, HighlighterSettings.DEFAULT_WIDTH_WORLD)
        val width = if (rawWidth.isFinite()) {
            HighlighterSettings.clampWidth(rawWidth)
        } else {
            HighlighterSettings.DEFAULT_WIDTH_WORLD
        }

        val rawOpacity = prefs.getFloat(KEY_OPACITY, HighlighterSettings.DEFAULT_OPACITY)
        val opacity = if (rawOpacity.isFinite()) {
            HighlighterSettings.clampOpacity(rawOpacity)
        } else {
            HighlighterSettings.DEFAULT_OPACITY
        }

        val straightLine = prefs.getBoolean(KEY_STRAIGHT_LINE, true)

        return HighlighterSettings(
            widthWorld = width,
            opacity = opacity,
            straightLine = straightLine,
        )
    }

    override fun save(settings: HighlighterSettings) {
        prefs.edit {
            putFloat(KEY_WIDTH_WORLD, HighlighterSettings.clampWidth(settings.widthWorld))
            putFloat(KEY_OPACITY, HighlighterSettings.clampOpacity(settings.opacity))
            putBoolean(KEY_STRAIGHT_LINE, settings.straightLine)
        }
    }

    companion object {
        private const val PREFS_NAME = "mynotes_highlighter_prefs"
        private const val KEY_WIDTH_WORLD = "highlighter_width_world"
        private const val KEY_OPACITY = "highlighter_opacity"
        private const val KEY_STRAIGHT_LINE = "highlighter_straight_line"
    }
}

/**
 * In-memory [HighlighterSettingsStore] for unit tests and previews.
 */
class InMemoryHighlighterSettingsStore(
    initialSettings: HighlighterSettings = HighlighterSettings(),
) : HighlighterSettingsStore {

    private var current: HighlighterSettings = initialSettings

    override fun load(): HighlighterSettings = current

    override fun save(settings: HighlighterSettings) {
        current = HighlighterSettings(
            widthWorld = HighlighterSettings.clampWidth(settings.widthWorld),
            opacity = HighlighterSettings.clampOpacity(settings.opacity),
            straightLine = settings.straightLine,
        )
    }
}
