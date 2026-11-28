package com.moneytracker.app.data.local

import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class AiEngineMode {
    AUTO_PIXEL_FIRST,
    ON_DEVICE_ONLY,
    CLOUD_ONLY;

    val label: String
        get() = getLabel(Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device")

    val description: String
        get() = getDescription(Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device")

    /**
     * Returns [apiKey] only when this mode is allowed to call cloud Gemini, and a blank
     * string otherwise. Cloud call sites pass their key through this gate so that
     * On-Device Only never sends data off the device, even when a key is saved.
     */
    fun cloudKeyOrBlank(apiKey: String): String = if (this == ON_DEVICE_ONLY) "" else apiKey

    fun getLabel(deviceModel: String = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device"): String = when (this) {
        AUTO_PIXEL_FIRST -> "Auto ($deviceModel + Cloud)"
        ON_DEVICE_ONLY -> "On-Device Only (100% Offline)"
        CLOUD_ONLY -> "Cloud Only (Google AI Studio)"
    }

    fun getDescription(
        deviceModel: String = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device",
        accelerator: String? = null,
    ): String = when (this) {
        AUTO_PIXEL_FIRST -> {
            val engine = accelerator?.takeIf { it.isNotBlank() } ?: deviceModel
            "Reads bank messages on-device via $engine first. When an API key is saved, the spending assistant and insights use cloud Gemini, with on-device fallback."
        }
        ON_DEVICE_ONLY -> "No data ever leaves your device. All parsing, places, and spending chat run 100% offline."
        CLOUD_ONLY -> "Processes transactions and RAG chat through Google AI Studio Gemini API."
    }
}

class AiPreferences(
    context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val secureHelper = SecurePreferencesHelper(context, PREFS_NAME)

    private val _engineMode = MutableStateFlow(
        runCatching {
            AiEngineMode.valueOf(preferences.getString(KEY_ENGINE_MODE, AiEngineMode.AUTO_PIXEL_FIRST.name) ?: AiEngineMode.AUTO_PIXEL_FIRST.name)
        }.getOrDefault(AiEngineMode.AUTO_PIXEL_FIRST),
    )
    val engineMode: StateFlow<AiEngineMode> = _engineMode

    private val initialApiKeyRead = secureHelper.read(KEY_API_KEY)

    private val _apiKey = MutableStateFlow(
        (initialApiKeyRead as? SecureRead.Value)?.value ?: DEFAULT_API_KEY,
    )
    val apiKey: StateFlow<String> = _apiKey

    // True when a key is stored but can no longer be decrypted; the user must enter it again.
    private val _isApiKeyUnreadable = MutableStateFlow(initialApiKeyRead is SecureRead.Unreadable)
    val isApiKeyUnreadable: StateFlow<Boolean> = _isApiKeyUnreadable

    private val _isAiEnabled = MutableStateFlow(
        preferences.getBoolean(KEY_AI_ENABLED, true),
    )
    val isAiEnabled: StateFlow<Boolean> = _isAiEnabled

    private val _selectedModel = MutableStateFlow(
        preferences.getString(KEY_SELECTED_MODEL, DEFAULT_MODEL) ?: DEFAULT_MODEL,
    )
    val selectedModel: StateFlow<String> = _selectedModel

    /** Returns false when the key could not be stored securely; nothing is written then. */
    fun setApiKey(key: String): Boolean {
        val trimmed = key.trim()
        if (!secureHelper.putSecureString(KEY_API_KEY, trimmed)) return false
        _apiKey.value = trimmed
        _isApiKeyUnreadable.value = false
        return true
    }

    fun setAiEnabled(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_AI_ENABLED, enabled).apply()
        _isAiEnabled.value = enabled
    }

    fun setSelectedModel(model: String) {
        val sanitized = model.trim().ifBlank { DEFAULT_MODEL }
        preferences.edit().putString(KEY_SELECTED_MODEL, sanitized).apply()
        _selectedModel.value = sanitized
    }

    fun resetToDefaultKey() {
        setApiKey(DEFAULT_API_KEY)
    }

    fun setEngineMode(mode: AiEngineMode) {
        preferences.edit().putString(KEY_ENGINE_MODE, mode.name).apply()
        _engineMode.value = mode
    }

    // Whether the user has seen and confirmed the privacy-mode chooser at least once.
    private val _hasChosenPrivacyMode = MutableStateFlow(
        preferences.getBoolean(KEY_PRIVACY_MODE_CHOSEN, false),
    )
    val hasChosenPrivacyMode: StateFlow<Boolean> = _hasChosenPrivacyMode

    fun markPrivacyModeChosen() {
        preferences.edit().putBoolean(KEY_PRIVACY_MODE_CHOSEN, true).apply()
        _hasChosenPrivacyMode.value = true
    }

    // Explicit, one-time consent to send (redacted) message text to Google's Gemini API.
    private val _isCloudConsentGiven = MutableStateFlow(
        preferences.getBoolean(KEY_CLOUD_CONSENT, false),
    )
    val isCloudConsentGiven: StateFlow<Boolean> = _isCloudConsentGiven

    fun setCloudConsent(given: Boolean) {
        preferences.edit().putBoolean(KEY_CLOUD_CONSENT, given).apply()
        _isCloudConsentGiven.value = given
    }

    /** Withdrawing consent also switches to On-Device Only so nothing is sent afterwards. */
    fun withdrawCloudConsent() {
        setCloudConsent(false)
        setEngineMode(AiEngineMode.ON_DEVICE_ONLY)
    }

    /**
     * The API key to use for a cloud call right now, or "" when cloud calls are not allowed
     * (On-Device Only mode, or no consent yet). Every cloud call site must use this.
     */
    fun cloudApiKeyOrBlank(): String =
        resolveCloudApiKey(_engineMode.value, _apiKey.value, _isCloudConsentGiven.value)

    companion object {
        private const val PREFS_NAME = "money_tracker_ai_prefs"
        private const val KEY_API_KEY = "ai_studio_api_key"
        private const val KEY_AI_ENABLED = "ai_parsing_enabled"
        private const val KEY_SELECTED_MODEL = "ai_selected_model"
        private const val KEY_ENGINE_MODE = "ai_engine_mode"
        private const val KEY_CLOUD_CONSENT = "ai_cloud_consent_given"
        private const val KEY_PRIVACY_MODE_CHOSEN = "privacy_mode_chosen"

        fun resolveCloudApiKey(mode: AiEngineMode, apiKey: String, isConsentGiven: Boolean): String =
            if (isConsentGiven) mode.cloudKeyOrBlank(apiKey) else ""

        // Default API key - configured by user via Settings or runtime config
        const val DEFAULT_API_KEY = ""
        const val DEFAULT_MODEL = com.moneytracker.app.ai.GeminiApiClient.DEFAULT_MODEL
        const val FALLBACK_MODEL = com.moneytracker.app.ai.GeminiApiClient.FALLBACK_MODEL

        val AVAILABLE_MODELS = listOf(
            "gemini-3.5-flash-lite" to "Gemini 3.5 Flash Lite (Recommended, 500 RPD)",
            "gemini-3.1-flash-lite" to "Gemini 3.1 Flash Lite (Fast fallback, 500 RPD)",
            "gemini-3.6-flash" to "Gemini 3.6 Flash (High Reasoning, 20 RPD)",
            "gemini-3.8-flash" to "Gemini 3.8 Flash (Latest, 20 RPD)",
        )
    }
}
