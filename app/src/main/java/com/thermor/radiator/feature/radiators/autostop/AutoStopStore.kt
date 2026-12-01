package com.thermor.radiator.feature.radiators.autostop

import android.content.SharedPreferences
import androidx.core.content.edit
import java.time.Instant
import java.time.LocalTime

/** Keeps the end time of each radiator and the automatic stops that are scheduled. */
interface AutoStopStore {
    /** The radiator's end time, or [DEFAULT_END_TIME] when it has none. */
    fun endTime(radiatorId: String): LocalTime

    fun setEndTime(
        radiatorId: String,
        endTime: LocalTime,
    )

    /** When the radiator is due to be stopped, or null when no stop is scheduled. */
    fun scheduledStop(radiatorId: String): Instant?

    /** Records a scheduled stop, or removes it with null. */
    fun setScheduledStop(
        radiatorId: String,
        at: Instant?,
    )

    /** All scheduled stops, by radiator. */
    fun scheduledStops(): Map<String, Instant>
}

/** [AutoStopStore] in shared preferences, so end times and stops survive app restarts. */
class SharedPreferencesAutoStopStore(
    private val preferences: SharedPreferences,
) : AutoStopStore {
    override fun endTime(radiatorId: String): LocalTime =
        preferences.getString(END_TIME_PREFIX + radiatorId, null)?.let(::parseEndTime) ?: DEFAULT_END_TIME

    override fun setEndTime(
        radiatorId: String,
        endTime: LocalTime,
    ) {
        preferences.edit { putString(END_TIME_PREFIX + radiatorId, endTime.formatEndTime()) }
    }

    override fun scheduledStop(radiatorId: String): Instant? =
        preferences
            .getLong(STOP_PREFIX + radiatorId, NO_STOP)
            .takeIf { it != NO_STOP }
            ?.let(Instant::ofEpochMilli)

    override fun setScheduledStop(
        radiatorId: String,
        at: Instant?,
    ) {
        preferences.edit {
            if (at == null) remove(STOP_PREFIX + radiatorId) else putLong(STOP_PREFIX + radiatorId, at.toEpochMilli())
        }
    }

    override fun scheduledStops(): Map<String, Instant> =
        preferences.all
            .filterKeys { it.startsWith(STOP_PREFIX) }
            .mapNotNull { (key, value) ->
                (value as? Long)?.let {
                    key.removePrefix(STOP_PREFIX) to
                        Instant.ofEpochMilli(it)
                }
            }.toMap()

    companion object {
        const val PREFERENCES_NAME = "radiator_auto_stops"
        private const val END_TIME_PREFIX = "end_time:"
        private const val STOP_PREFIX = "stop:"
        private const val NO_STOP = -1L
    }
}
