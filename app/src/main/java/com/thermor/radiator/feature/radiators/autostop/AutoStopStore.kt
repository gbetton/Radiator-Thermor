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

    /** Name shown for the radiator when its automatic stop fails, saved when the stop is scheduled. */
    fun title(radiatorId: String): String?

    fun setTitle(
        radiatorId: String,
        title: String,
    )

    /** End time of the radiator's last automatic stop if it failed, or null. */
    fun failedStop(radiatorId: String): LocalTime?

    /** Records a failed automatic stop, or clears it with null. */
    fun setFailedStop(
        radiatorId: String,
        endTime: LocalTime?,
    )

    /** Whether the user was already sent to the "Alarms & reminders" settings. */
    var exactAlarmPermissionAsked: Boolean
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

    override fun title(radiatorId: String): String? = preferences.getString(TITLE_PREFIX + radiatorId, null)

    override fun setTitle(
        radiatorId: String,
        title: String,
    ) {
        preferences.edit { putString(TITLE_PREFIX + radiatorId, title) }
    }

    override fun failedStop(radiatorId: String): LocalTime? =
        preferences.getString(FAILED_PREFIX + radiatorId, null)?.let(::parseEndTime)

    override fun setFailedStop(
        radiatorId: String,
        endTime: LocalTime?,
    ) {
        preferences.edit {
            if (endTime == null) {
                remove(FAILED_PREFIX + radiatorId)
            } else {
                putString(FAILED_PREFIX + radiatorId, endTime.formatEndTime())
            }
        }
    }

    override var exactAlarmPermissionAsked: Boolean
        get() = preferences.getBoolean(EXACT_ALARM_ASKED, false)
        set(value) {
            preferences.edit { putBoolean(EXACT_ALARM_ASKED, value) }
        }

    companion object {
        const val PREFERENCES_NAME = "radiator_auto_stops"
        private const val FAILED_PREFIX = "failed:"
        private const val EXACT_ALARM_ASKED = "exact_alarm_asked"
        private const val TITLE_PREFIX = "title:"
        private const val END_TIME_PREFIX = "end_time:"
        private const val STOP_PREFIX = "stop:"
        private const val NO_STOP = -1L
    }
}
