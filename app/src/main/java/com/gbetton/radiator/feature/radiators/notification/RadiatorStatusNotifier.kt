package com.gbetton.radiator.feature.radiators.notification

import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.inDisplayOrder

/** Shows in the status bar whether radiators are heating. */
interface RadiatorStatusNotifier {
    /** Shows the status icon if at least one of [radiators] is on, and removes it otherwise. */
    fun update(radiators: List<Radiator>)

    /** Removes the status icon, for example when the user signs out. */
    fun clear()
}

/** What the status icon tells: the rooms of the radiators that are heating, in list order. */
data class HeatingStatus(
    val rooms: List<String>,
)

/** The heating status of these radiators, in the order chosen by the user, or null when none of them is on. */
fun List<Radiator>.heatingStatus(savedOrder: List<String> = emptyList()): HeatingStatus? =
    filter { it.operatingState == OperatingState.ON }
        .inDisplayOrder(savedOrder)
        .map { it.title }
        .takeIf { it.isNotEmpty() }
        ?.let(::HeatingStatus)
