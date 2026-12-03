package com.gbetton.radiator.feature.radiators.data

/**
 * Order in which radiators are shown, in the list and in the status notification: heating radiators first,
 * then those that are off, then those whose state is unknown, then the unreachable ones. Within each group,
 * radiators follow [savedOrder], the order chosen by the user as a list of radiator ids; radiators missing
 * from it come after the others, by room, then by name.
 */
fun List<Radiator>.inDisplayOrder(savedOrder: List<String> = emptyList()): List<Radiator> {
    val ranks = savedOrder.withIndex().associate { (index, id) -> id to index }
    return sortedWith(
        compareBy<Radiator>(
            { DISPLAY_ORDER.indexOf(it.operatingState) },
            { ranks[it.id] ?: Int.MAX_VALUE },
            { it.title.lowercase() },
            { it.name.lowercase() },
        ),
    )
}

/**
 * These radiators, in display order, with the radiator [fromId] moved to the place of [toId]. Null when one
 * of them is missing or when they are not in the same group: a radiator never leaves its group.
 */
fun List<Radiator>.withMove(
    fromId: String,
    toId: String,
): List<Radiator>? {
    val from = indexOfFirst { it.id == fromId }
    val to = indexOfFirst { it.id == toId }
    if (from < 0 || to < 0 || !this[from].inSameGroupAs(this[to])) return null
    return toMutableList().apply { add(to, removeAt(from)) }
}

/** Whether [other] is in the same group as this radiator, so that one can take the place of the other. */
fun Radiator.inSameGroupAs(other: Radiator): Boolean = other.operatingState == operatingState

private val DISPLAY_ORDER =
    listOf(OperatingState.ON, OperatingState.OFF, OperatingState.UNKNOWN, OperatingState.OFFLINE)
