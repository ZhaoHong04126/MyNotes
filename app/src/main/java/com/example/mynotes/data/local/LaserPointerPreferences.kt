package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit
import com.example.mynotes.engine.ink.LaserPointerColorMode
import com.example.mynotes.engine.ink.LaserPointerSettings
import com.example.mynotes.engine.ink.LaserPointerStyle

/**
 * Abstraction for persisting Reading Mode Laser Pointer preferences across app restarts.
 */
interface LaserPointerSettingsStore {
    fun load(): LaserPointerSettings
    fun save(settings: LaserPointerSettings)
}

/**
 * SharedPreferences-backed implementation of [LaserPointerSettingsStore].
 */
class SharedPreferencesLaserPointerSettingsStore(
    context: Context,
) : LaserPointerSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): LaserPointerSettings {
        val styleName = prefs.getString(KEY_STYLE, null)
        val style = LaserPointerStyle.entries.firstOrNull { it.name == styleName }
            ?: LaserPointerStyle.HOLLOW_LINE

        val colorModeName = prefs.getString(KEY_COLOR_MODE, null)
        val colorMode = LaserPointerColorMode.entries.firstOrNull { it.name == colorModeName }
            ?: LaserPointerColorMode.RAINBOW

        val singleColorArgb = prefs.getInt(
            KEY_SINGLE_COLOR_ARGB,
            LaserPointerSettings.DEFAULT_SINGLE_COLOR_ARGB,
        )

        return LaserPointerSettings(
            style = style,
            colorMode = colorMode,
            singleColorArgb = singleColorArgb,
        )
    }

    override fun save(settings: LaserPointerSettings) {
        prefs.edit {
            putString(KEY_STYLE, settings.style.name)
            putString(KEY_COLOR_MODE, settings.colorMode.name)
            putInt(KEY_SINGLE_COLOR_ARGB, settings.singleColorArgb)
        }
    }

    companion object {
        private const val PREFS_NAME = "mynotes_laser_pointer_prefs"
        private const val KEY_STYLE = "laser_style"
        private const val KEY_COLOR_MODE = "laser_color_mode"
        private const val KEY_SINGLE_COLOR_ARGB = "laser_single_color_argb"
    }
}

/**
 * In-memory [LaserPointerSettingsStore] for unit tests and Compose previews.
 */
class InMemoryLaserPointerSettingsStore(
    initialSettings: LaserPointerSettings = LaserPointerSettings(),
) : LaserPointerSettingsStore {

    private var current: LaserPointerSettings = initialSettings

    override fun load(): LaserPointerSettings = current

    override fun save(settings: LaserPointerSettings) {
        current = settings
    }
}
