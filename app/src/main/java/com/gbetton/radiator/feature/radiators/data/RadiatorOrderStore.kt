package com.gbetton.radiator.feature.radiators.data

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Keeps the order of the radiators chosen by the user across app restarts. */
interface RadiatorOrderStore {
    /** The saved order, as radiator ids, or an empty list when the user has not chosen one. */
    fun load(): List<String>

    fun save(order: List<String>)
}

/** Stores the order in [preferences], as a JSON list of radiator ids. */
class SharedPreferencesRadiatorOrderStore(
    private val preferences: SharedPreferences,
) : RadiatorOrderStore {
    override fun load(): List<String> {
        val saved = preferences.getString(KEY_ORDER, null) ?: return emptyList()
        return try {
            Json.decodeFromString<List<String>>(saved)
        } catch (_: SerializationException) {
            // Unreadable order, for example written by a future version: fall back to the default order.
            emptyList()
        }
    }

    override fun save(order: List<String>) {
        preferences.edit { putString(KEY_ORDER, Json.encodeToString(order)) }
    }

    companion object {
        const val PREFERENCES_NAME = "radiators"
        private const val KEY_ORDER = "order"
    }
}
