package com.gbetton.radiator.feature.settings.data

/** How often the background check refreshes the status bar icon. */
enum class RefreshInterval(
    val minutes: Long,
) {
    // 15 minutes is the shortest period Android allows for periodic background work.
    FIFTEEN_MINUTES(minutes = 15),
    THIRTY_MINUTES(minutes = 30),
    ONE_HOUR(minutes = 60),
    ;

    companion object {
        val DEFAULT = FIFTEEN_MINUTES

        /** The interval of [minutes], or [DEFAULT] when no interval matches. */
        fun fromMinutes(minutes: Long): RefreshInterval = entries.firstOrNull { it.minutes == minutes } ?: DEFAULT
    }
}
