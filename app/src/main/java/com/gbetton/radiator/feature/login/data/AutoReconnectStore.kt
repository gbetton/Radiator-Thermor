package com.gbetton.radiator.feature.login.data

import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * Whether the app may sign in again on its own with the remembered credentials: at launch, when the session
 * expires, and in the background. A logout turns it off, until the user signs in again.
 */
interface AutoReconnectStore {
    var enabled: Boolean
}

class SharedPreferencesAutoReconnectStore(
    private val preferences: SharedPreferences,
) : AutoReconnectStore {
    override var enabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, true)
        set(value) = preferences.edit { putBoolean(KEY_ENABLED, value) }

    companion object {
        const val PREFERENCES_NAME = "session"
        private const val KEY_ENABLED = "auto_reconnect"
    }
}
