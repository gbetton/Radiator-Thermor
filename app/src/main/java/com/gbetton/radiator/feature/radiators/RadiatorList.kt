package com.gbetton.radiator.feature.radiators

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.radiators.data.inSameGroupAs
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The radiator cards, in display order. A long press on a card lets the user drag it to another place
 * within its state group.
 */
@Composable
internal fun RadiatorList(
    state: RadiatorsUiState,
    actions: RadiatorsActions,
    endTimeNotice: EndTimeNotice?,
) {
    // Computed again only when the radiators or their order change, not when a command changes.
    val ordered = remember(state.radiators, state.order) { state.orderedRadiators }
    val sharedRooms =
        remember(state.radiators) {
            state.radiators
                .mapNotNull { it.room }
                .groupingBy { it }
                .eachCount()
                .filterValues { it > 1 }
                .keys
        }
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val reorderState =
        rememberReorderableLazyListState(listState) { from, to ->
            // Only radiator cards have a String key; moves across groups are ignored by onMove.
            val fromId = from.key as? String
            val toId = to.key as? String
            if (fromId != null && toId != null) {
                actions.onMove(fromId, toId)
                haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            }
        }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.error?.let { error ->
            item { ErrorMessage(error = error, actions = actions) }
        }
        itemsIndexed(ordered, key = { _, radiator -> radiator.id }) { index, radiator ->
            ReorderableItem(reorderState, key = radiator.id) { isDragging ->
                Column {
                    if (endTimeNotice?.radiatorId == radiator.id) {
                        EndTimeNoticeCard(notice = endTimeNotice, modifier = Modifier.padding(bottom = 8.dp))
                    }
                    DraggableRadiatorCard(
                        radiator = radiator,
                        isDragging = isDragging,
                        showDeviceName = radiator.room in sharedRooms,
                        state = state,
                        actions = actions,
                        modifier =
                            Modifier.moveActions(
                                radiator = radiator,
                                previous = ordered.getOrNull(index - 1),
                                next = ordered.getOrNull(index + 1),
                                onMove = actions.onMove,
                            ),
                    )
                }
            }
        }
    }
}

/** A radiator card that a long press lets the user drag, raised with a shadow while it is dragged. */
@Composable
private fun ReorderableCollectionItemScope.DraggableRadiatorCard(
    radiator: Radiator,
    isDragging: Boolean,
    showDeviceName: Boolean,
    state: RadiatorsUiState,
    actions: RadiatorsActions,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "drag elevation")
    RadiatorCard(
        radiator = radiator,
        modifier =
            Modifier
                .longPressDraggableHandle(
                    onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
                    onDragStopped = { haptics.performHapticFeedback(HapticFeedbackType.GestureEnd) },
                ).then(modifier),
        elevation = elevation,
        showDeviceName = showDeviceName,
        commandState =
            RadiatorCommandState(
                isPending = radiator.id in state.pendingCommands,
                draftSetpoint = state.draftSetpoints[radiator.id],
                error = state.commandErrors[radiator.id],
            ),
        onPowerChange = { on -> actions.onPowerChange(radiator.id, on) },
        onSetpointStep = { steps -> actions.onSetpointStep(radiator.id, steps) },
        endTime = state.endTimes[radiator.id],
        stopScheduled = radiator.id in state.scheduledStops,
        failedStop = state.failedStops[radiator.id],
        onEndTimeChange = { time -> actions.onEndTimeChange(radiator.id, time) },
    )
}

/**
 * « Monter » and « Descendre » actions for TalkBack, which cannot drag: they swap the radiator with the
 * one before or after it, when that one is in the same group.
 */
@Composable
private fun Modifier.moveActions(
    radiator: Radiator,
    previous: Radiator?,
    next: Radiator?,
    onMove: (String, String) -> Unit,
): Modifier {
    val moveUp = stringResource(R.string.radiators_move_up)
    val moveDown = stringResource(R.string.radiators_move_down)
    return semantics {
        customActions =
            buildList {
                if (previous != null && radiator.inSameGroupAs(previous)) {
                    add(CustomAccessibilityAction(moveUp) { true.also { onMove(radiator.id, previous.id) } })
                }
                if (next != null && radiator.inSameGroupAs(next)) {
                    add(CustomAccessibilityAction(moveDown) { true.also { onMove(radiator.id, next.id) } })
                }
            }
    }
}
