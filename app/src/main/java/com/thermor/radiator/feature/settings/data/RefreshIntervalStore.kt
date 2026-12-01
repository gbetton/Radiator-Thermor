package com.thermor.radiator.feature.settings.data

import android.content.SharedPreferences
import androidx.core.content.edit

/** Keeps the chosen [RefreshInterval] across app restarts. */
interface RefreshIntervalStore {
    /** The saved interval, or [RefreshInterval.DEFAULT] when none was chosen. */
    fun load(): RefreshInterval

    fun save(interval: RefreshInterval)
}

/** Stores the interval in [preferences], as a number of minutes. */
class SharedPreferencesRefreshIntervalStore(
    private val preferences: SharedPreferences,
) : RefreshIntervalStore {
    override fun load(): RefreshInterval =
        RefreshInterval.fromMinutes(preferences.getLong(KEY_MINUTES, RefreshInterval.DEFAULT.minutes))

    override fun save(interval: RefreshInterval) {
        preferences.edit { putLong(KEY_MINUTES, interval.minutes) }
    }

    companion object {
        const val PREFERENCES_NAME = "settings"
        private const val KEY_MINUTES = "refresh_interval_minutes"
    }
}
