package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.mynotes.engine.ink.EraserMode
import com.example.mynotes.engine.ink.EraserSettings
import com.example.mynotes.engine.ink.EraserSizePreset

/**
 * Abstraction for persisting user eraser preferences (mode, size preset, highlighter-only filter)
 * across app restarts.
 */
interface EraserSettingsStore {
    fun load(): EraserSettings
    fun save(settings: EraserSettings)
}

/**
 * SharedPreferences-backed implementation of [EraserSettingsStore].
 */
class SharedPreferencesEraserSettingsStore(
    context: Context,
) : EraserSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): EraserSettings {
        val modeName = prefs.getString(KEY_MODE, null)
        val mode = EraserMode.entries.firstOrNull { it.name == modeName }
            ?: EraserMode.WHOLE_STROKE

        val sizeName = prefs.getString(KEY_SIZE_PRESET, null)
        val sizePreset = EraserSizePreset.entries.firstOrNull { it.name == sizeName }
            ?: EraserSizePreset.MEDIUM

        val highlighterOnly = prefs.getBoolean(KEY_HIGHLIGHTER_ONLY, false)

        return EraserSettings(
            mode = mode,
            sizePreset = sizePreset,
            eraseHighlighterOnly = highlighterOnly,
        )
    }

    override fun save(settings: EraserSettings) {
        prefs.edit {
            putString(KEY_MODE, settings.mode.name)
            putString(KEY_SIZE_PRESET, settings.sizePreset.name)
            putBoolean(KEY_HIGHLIGHTER_ONLY, settings.eraseHighlighterOnly)
        }
    }

    companion object {
        private const val PREFS_NAME = "mynotes_eraser_prefs"
        private const val KEY_MODE = "eraser_mode"
        private const val KEY_SIZE_PRESET = "eraser_size_preset"
        private const val KEY_HIGHLIGHTER_ONLY = "erase_highlighter_only"
    }
}

/**
 * In-memory [EraserSettingsStore] for unit tests and Compose previews.
 */
class InMemoryEraserSettingsStore(
    initialSettings: EraserSettings = EraserSettings(),
) : EraserSettingsStore {

    private var current: EraserSettings = initialSettings

    override fun load(): EraserSettings = current

    override fun save(settings: EraserSettings) {
        current = settings
    }
}
