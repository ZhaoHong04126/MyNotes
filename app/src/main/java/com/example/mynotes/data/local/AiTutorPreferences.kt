package com.example.mynotes.data.local

import android.content.Context
import androidx.core.content.edit

/**
 * Local preferences for the opt-in AI Proof Tutor client.
 *
 * No LLM API keys are ever stored on device — only the user's privacy disclosure acceptance
 * flag and an optional self-hosted FastAPI proxy base URL (blank = offline demo mode).
 */
data class AiTutorSettings(
    val hasAcceptedPrivacyNotice: Boolean = false,
    val backendBaseUrl: String = "",
)

/**
 * Persistence contract for [AiTutorSettings].
 */
interface AiTutorSettingsStore {
    fun load(): AiTutorSettings
    fun save(settings: AiTutorSettings)
    fun markPrivacyNoticeAccepted() {
        save(load().copy(hasAcceptedPrivacyNotice = true))
    }
}

/**
 * SharedPreferences-backed implementation of [AiTutorSettingsStore].
 */
class SharedPreferencesAiTutorSettingsStore(
    context: Context,
) : AiTutorSettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun load(): AiTutorSettings = AiTutorSettings(
        hasAcceptedPrivacyNotice = prefs.getBoolean(KEY_PRIVACY_ACCEPTED, false),
        backendBaseUrl = prefs.getString(KEY_BACKEND_BASE_URL, "").orEmpty().trim(),
    )

    override fun save(settings: AiTutorSettings) {
        prefs.edit {
            putBoolean(KEY_PRIVACY_ACCEPTED, settings.hasAcceptedPrivacyNotice)
            putString(KEY_BACKEND_BASE_URL, settings.backendBaseUrl.trim())
        }
    }

    companion object {
        private const val PREFS_NAME = "mynotes_ai_tutor_prefs"
        private const val KEY_PRIVACY_ACCEPTED = "privacy_notice_accepted"
        private const val KEY_BACKEND_BASE_URL = "backend_base_url"
    }
}

/**
 * In-memory [AiTutorSettingsStore] for unit tests and Compose previews.
 */
class InMemoryAiTutorSettingsStore(
    initialSettings: AiTutorSettings = AiTutorSettings(),
) : AiTutorSettingsStore {

    private var current: AiTutorSettings = initialSettings

    override fun load(): AiTutorSettings = current

    override fun save(settings: AiTutorSettings) {
        current = settings
    }
}
