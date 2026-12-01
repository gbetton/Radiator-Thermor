package com.thermor.radiator.feature.radiators.autostop

import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** End time of a radiator that has not been given one. */
val DEFAULT_END_TIME: LocalTime = LocalTime.parse("23:00")

private val END_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Formats an end time as "23:00". */
fun LocalTime.formatEndTime(): String = format(END_TIME_FORMAT)

/** Reads an end time written as "HH:mm", or returns null for anything else, such as "25:00" or "9h". */
fun parseEndTime(text: String): LocalTime? =
    try {
        LocalTime.parse(text, END_TIME_FORMAT)
    } catch (_: DateTimeParseException) {
        null
    }

/** The next time [endTime] comes after [now]: later today, or tomorrow when it has already passed. */
fun nextStopAfter(
    endTime: LocalTime,
    now: ZonedDateTime,
): ZonedDateTime {
    val today = now.with(endTime).withSecond(0).withNano(0)
    return if (today.isAfter(now)) today else today.plusDays(1)
}

/** Whether [endTime] is still to come today. */
fun isUpcoming(
    endTime: LocalTime,
    now: ZonedDateTime,
): Boolean = endTime.isAfter(now.toLocalTime())

/**
 * End time given to a radiator turned on after its end time: 30 minutes from [now], rounded to the nearest
 * half hour, for example 23:12 gives 23:30 and 23:30 gives 00:00.
 */
fun endTimeSoonAfter(now: ZonedDateTime): LocalTime {
    val target = now.toLocalTime().plusMinutes(DELAY_MINUTES)
    val minutesOfDay = target.hour * MINUTES_PER_HOUR + target.minute
    val rounded = (minutesOfDay + HALF_HOUR / 2) / HALF_HOUR * HALF_HOUR
    return LocalTime.MIDNIGHT.plusMinutes(rounded.toLong())
}

private const val DELAY_MINUTES = 30L
private const val HALF_HOUR = 30
private const val MINUTES_PER_HOUR = 60
