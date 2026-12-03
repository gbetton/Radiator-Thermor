package com.gbetton.radiator.feature.addradiator

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.addradiator.data.PairingError
import com.gbetton.radiator.feature.addradiator.data.Room
import com.gbetton.radiator.ui.component.LoadingButton
import com.gbetton.radiator.ui.component.StepScreen
import com.gbetton.radiator.ui.theme.RadiatorTheme

/**
 * Add flow: connects [AddRadiatorScreen] to its [AddRadiatorViewModel]. [onDone] receives the URL of the
 * added radiator; the back arrow and the system back gesture leave the flow and call [onBack], except while
 * the radiator is being added.
 */
@Composable
fun AddRadiatorRoute(
    viewModel: AddRadiatorViewModel,
    onBack: () -> Unit,
    onDone: (radiatorUrl: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // While the radiator is being added, back does nothing: the flow ends on its own once it is added.
    val leave = { if (viewModel.leave()) onBack() }
    BackHandler(onBack = leave)
    LaunchedEffect(state.addedRadiatorUrl) {
        state.addedRadiatorUrl?.let(onDone)
    }
    AddRadiatorScreen(
        state = state,
        actions =
            AddRadiatorActions(
                onBack = leave,
                onSearch = viewModel::search,
                onSelectRoom = viewModel::selectRoom,
                onNewRoomNameChange = viewModel::onNewRoomNameChange,
                onAdd = viewModel::add,
            ),
        modifier = modifier,
    )
}

/** User actions on the add flow. */
data class AddRadiatorActions(
    val onBack: () -> Unit = {},
    val onSearch: () -> Unit = {},
    /** Chooses the room with this id, or a new room when null. */
    val onSelectRoom: (String?) -> Unit = {},
    val onNewRoomNameChange: (String) -> Unit = {},
    val onAdd: () -> Unit = {},
)

@Composable
fun AddRadiatorScreen(
    state: AddRadiatorUiState,
    actions: AddRadiatorActions,
    modifier: Modifier = Modifier,
) {
    StepScreen(
        title = stringResource(R.string.add_radiator_title),
        step = state.step.ordinal + 1,
        stepCount = AddRadiatorStep.entries.size,
        onBack = actions.onBack,
        modifier = modifier,
    ) {
        when (state.step) {
            AddRadiatorStep.PREPARE -> PrepareStep(state, actions)
            AddRadiatorStep.SEARCH -> SearchStep()
            AddRadiatorStep.ROOM -> RoomStep(state, actions)
        }
    }
}

@Composable
private fun PrepareStep(
    state: AddRadiatorUiState,
    actions: AddRadiatorActions,
) {
    Text(text = stringResource(R.string.add_radiator_prepare), style = MaterialTheme.typography.bodyLarge)
    state.error?.let { ErrorText(stringResource(it.messageRes())) }
    LoadingButton(text = stringResource(R.string.add_radiator_search), isLoading = false, onClick = actions.onSearch)
}

@Composable
private fun SearchStep() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        CircularProgressIndicator()
        Text(
            text = stringResource(R.string.add_radiator_searching),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun RoomStep(
    state: AddRadiatorUiState,
    actions: AddRadiatorActions,
) {
    Text(text = stringResource(R.string.add_radiator_room), style = MaterialTheme.typography.titleMedium)
    Column(modifier = Modifier.selectableGroup()) {
        state.rooms.forEach { room ->
            RoomOption(label = room.name, selected = state.selectedRoomOid == room.oid) {
                actions.onSelectRoom(room.oid)
            }
        }
        RoomOption(label = stringResource(R.string.add_radiator_new_room), selected = state.selectedRoomOid == null) {
            actions.onSelectRoom(null)
        }
    }
    if (state.selectedRoomOid == null) {
        OutlinedTextField(
            value = state.newRoomName,
            onValueChange = actions.onNewRoomNameChange,
            label = { Text(text = stringResource(R.string.add_radiator_room_name)) },
            singleLine = true,
            isError = state.roomNameMissing,
            supportingText =
                if (state.roomNameMissing) {
                    { Text(text = stringResource(R.string.add_radiator_room_name_missing)) }
                } else {
                    null
                },
            keyboardOptions =
                KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    LoadingButton(
        text = stringResource(R.string.add_radiator_add),
        isLoading = state.isLoading,
        onClick = actions.onAdd,
    )
}

@Composable
private fun RoomOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The row handles the click, so the radio button has none of its own.
        RadioButton(selected = selected, onClick = null)
        Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun ErrorText(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@StringRes
private fun PairingError.messageRes(): Int =
    when (this) {
        PairingError.NETWORK -> R.string.add_radiator_error_network
        PairingError.SESSION_EXPIRED -> R.string.add_radiator_error_session_expired
        PairingError.SERVICE_UNAVAILABLE -> R.string.add_radiator_error_service_unavailable
        PairingError.NO_BRIDGE -> R.string.add_radiator_error_no_bridge
        PairingError.NOT_FOUND -> R.string.add_radiator_error_not_found
        PairingError.SEVERAL_RADIATORS -> R.string.add_radiator_error_several_radiators
        PairingError.UNSUPPORTED -> R.string.add_radiator_error_unsupported
        PairingError.FAILED -> R.string.add_radiator_error_failed
    }

@Preview
@Composable
private fun AddRadiatorScreenPreview() {
    RadiatorTheme {
        AddRadiatorScreen(
            state =
                AddRadiatorUiState(
                    step = AddRadiatorStep.ROOM,
                    rooms = listOf(Room("1", "Bureau"), Room("2", "Chambre")),
                    selectedRoomOid = "1",
                ),
            actions = AddRadiatorActions(),
        )
    }
}
