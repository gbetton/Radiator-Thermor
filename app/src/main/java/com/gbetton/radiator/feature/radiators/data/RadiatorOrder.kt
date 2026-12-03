package com.gbetton.radiator.feature.radiators.data

/**
 * Order in which radiators are shown, in the list and in the status notification: heating radiators first,
 * then those that are off, then those whose state is unknown, then the unreachable ones; by room, then by
 * name, within each group.
 */
fun List<Radiator>.inDisplayOrder(): List<Radiator> =
    sortedWith(
        compareBy<Radiator>(
            { DISPLAY_ORDER.indexOf(it.operatingState) },
            { it.title.lowercase() },
            { it.name.lowercase() },
        ),
    )

private val DISPLAY_ORDER =
    listOf(OperatingState.ON, OperatingState.OFF, OperatingState.UNKNOWN, OperatingState.OFFLINE)
