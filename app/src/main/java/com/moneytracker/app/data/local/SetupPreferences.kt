package com.moneytracker.app.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SetupPreferences(
    context: Context,
) {
    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _isInitialSetupComplete = MutableStateFlow(
        preferences.getBoolean(KEY_INITIAL_SETUP_COMPLETE, true),
    )

    val isInitialSetupComplete: StateFlow<Boolean> = _isInitialSetupComplete

    fun markInitialSetupComplete(isComplete: Boolean = true) {
        preferences.edit().putBoolean(KEY_INITIAL_SETUP_COMPLETE, isComplete).apply()
        _isInitialSetupComplete.value = isComplete
    }

    /** True once the one-time legacy promotional-record cleanup has run on this install. */
    fun isLegacyPurgeComplete(): Boolean = preferences.getBoolean(KEY_LEGACY_PURGE_COMPLETE, false)

    fun markLegacyPurgeComplete() {
        preferences.edit().putBoolean(KEY_LEGACY_PURGE_COMPLETE, true).apply()
    }

    // Opt-in: defaults to FOREVER, so nothing is ever deleted unless the user chooses.
    private val _messageRetention = MutableStateFlow(
        MessageRetention.fromName(preferences.getString(KEY_MESSAGE_RETENTION, null)),
    )
    val messageRetention: StateFlow<MessageRetention> = _messageRetention

    fun setMessageRetention(retention: MessageRetention) {
        preferences.edit().putString(KEY_MESSAGE_RETENTION, retention.name).apply()
        _messageRetention.value = retention
    }

    fun lastLedgerMaintenanceMillis(): Long = preferences.getLong(KEY_LAST_LEDGER_MAINTENANCE, 0L)

    fun markLedgerMaintenanceRun(timestampMillis: Long) {
        preferences.edit().putLong(KEY_LAST_LEDGER_MAINTENANCE, timestampMillis).apply()
    }

    companion object {
        private const val KEY_LAST_LEDGER_MAINTENANCE = "last_ledger_maintenance_millis"
        private const val KEY_MESSAGE_RETENTION = "message_retention"
        private const val PREFS_NAME = "money_tracker_preferences"
        private const val KEY_INITIAL_SETUP_COMPLETE = "initial_setup_complete"
        private const val KEY_LEGACY_PURGE_COMPLETE = "legacy_promo_purge_complete"
    }
}
