package com.gbetton.radiator.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.feature.settings.data.RefreshInterval
import com.gbetton.radiator.feature.settings.data.RemovalError
import com.gbetton.radiator.ui.component.BackHeader
import com.gbetton.radiator.ui.component.FormMessage
import com.gbetton.radiator.ui.theme.RadiatorTheme

/**
 * Settings: connects [SettingsScreen] to its [SettingsViewModel]; the system back gesture closes it too.
 * [radiators] are those of the radiator list, which refreshes from [SettingsViewModel.removals]. [onLogOut]
 * runs when the user logs out.
 */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onLogOut: () -> Unit,
    radiators: List<Radiator>,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    LaunchedEffect(radiators) { viewModel.onRadiatorsChanged(radiators) }
    LaunchedEffect(viewModel) { viewModel.logouts.collect { onLogOut() } }
    DisposableEffect(viewModel) {
        viewModel.onShow()
        onDispose { viewModel.onLeave() }
    }
    SettingsScreen(
        state = state,
        onBack = onBack,
        onRefreshIntervalSelected = viewModel::onRefreshIntervalSelected,
        modifier = modifier,
        removalActions =
            RadiatorRemovalActions(
                onRemove = viewModel::askRemoval,
                onConfirm = viewModel::confirmRemoval,
                onCancel = viewModel::cancelRemoval,
            ),
        logoutActions = LogoutActions(onLogOut = viewModel::requestLogout, onDismiss = viewModel::dismissLogoutBlocked),
    )
}

/** User actions to log out: the icon, and closing the dialog that refuses it. */
data class LogoutActions(
    val onLogOut: () -> Unit = {},
    val onDismiss: () -> Unit = {},
)

/** User actions to remove a radiator: ask, then confirm or cancel in the dialog. */
data class RadiatorRemovalActions(
    val onRemove: (Radiator) -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onCancel: () -> Unit = {},
)

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onRefreshIntervalSelected: (RefreshInterval) -> Unit,
    modifier: Modifier = Modifier,
    removalActions: RadiatorRemovalActions = RadiatorRemovalActions(),
    logoutActions: LogoutActions = LogoutActions(),
) {
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BackHeader(title = stringResource(R.string.settings_title), onBack = onBack) {
            IconButton(onClick = logoutActions.onLogOut) {
                Icon(
                    painter = painterResource(R.drawable.ic_logout),
                    contentDescription = stringResource(R.string.settings_log_out),
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_refresh_interval_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (!state.backgroundCheckEnabled) {
                Text(
                    text = stringResource(R.string.settings_refresh_interval_disabled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.selectableGroup()) {
                RefreshInterval.entries.forEach { interval ->
                    IntervalOption(
                        label = interval.labelRes(),
                        selected = interval == state.refreshInterval,
                        onSelect = { onRefreshIntervalSelected(interval) },
                    )
                }
            }
            RadiatorsSection(state = state, actions = removalActions)
        }
    }
    state.radiatorToRemove?.let { RemovalDialog(radiator = it, actions = removalActions) }
    if (state.logoutBlockedBy.isNotEmpty()) LogoutBlockedDialog(state.logoutBlockedBy, logoutActions.onDismiss)
}

@Composable
private fun IntervalOption(
    @StringRes label: Int,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The whole row handles the click, so the radio button itself does not.
        RadioButton(selected = selected, onClick = null)
        Text(text = stringResource(label), modifier = Modifier.padding(start = 16.dp))
    }
}

/** The account's radiators, each with a button to remove it, and the outcome of the last removal. */
@Composable
private fun RadiatorsSection(
    state: SettingsUiState,
    actions: RadiatorRemovalActions,
) {
    Text(
        text = stringResource(R.string.settings_radiators_title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 24.dp).semantics { heading() },
    )
    if (state.radiators.isEmpty()) {
        Text(
            text = stringResource(R.string.settings_radiators_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    state.radiators.forEach { radiator ->
        RadiatorRow(
            radiator = radiator,
            removing = state.removingId == radiator.id,
            enabled = state.removingId == null,
        ) {
            actions.onRemove(radiator)
        }
    }
    state.removedName?.let {
        FormMessage(
            text = stringResource(R.string.settings_radiator_removed, it),
            isError = false,
        )
    }
    state.removalError?.let { FormMessage(text = stringResource(it.messageRes()), isError = true) }
}

@Composable
private fun RadiatorRow(
    radiator: Radiator,
    removing: Boolean,
    enabled: Boolean,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = radiator.displayName, modifier = Modifier.weight(1f))
        if (removing) {
            CircularProgressIndicator(modifier = Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
        } else {
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.settings_remove_radiator, radiator.displayName),
                )
            }
        }
    }
}

@Composable
private fun RemovalDialog(
    radiator: Radiator,
    actions: RadiatorRemovalActions,
) {
    AlertDialog(
        onDismissRequest = actions.onCancel,
        title = { Text(stringResource(R.string.settings_remove_title, radiator.displayName)) },
        text = { Text(stringResource(R.string.settings_remove_text)) },
        confirmButton = {
            TextButton(onClick = actions.onConfirm) {
                Text(text = stringResource(R.string.settings_remove_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = actions.onCancel) { Text(stringResource(R.string.settings_remove_cancel)) }
        },
    )
}

/** Explains that automatic stops, which sign in again on their own, keep the user from logging out. */
@Composable
private fun LogoutBlockedDialog(
    radiators: List<String>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_log_out_blocked_title)) },
        text = { Text(stringResource(R.string.settings_log_out_blocked_text, radiators.joinToString(", "))) },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
            ) { Text(stringResource(R.string.settings_log_out_blocked_ok)) }
        },
    )
}

@StringRes
private fun RemovalError.messageRes(): Int =
    when (this) {
        RemovalError.NETWORK -> R.string.settings_remove_error_network
        RemovalError.SERVICE_UNAVAILABLE -> R.string.settings_remove_error_service_unavailable
        RemovalError.SESSION_EXPIRED -> R.string.settings_remove_error_session_expired
        RemovalError.NOT_FOUND -> R.string.settings_remove_error_not_found
        RemovalError.REJECTED -> R.string.settings_remove_error_rejected
    }

@StringRes
private fun RefreshInterval.labelRes(): Int =
    when (this) {
        RefreshInterval.FIFTEEN_MINUTES -> R.string.settings_refresh_interval_15_minutes
        RefreshInterval.THIRTY_MINUTES -> R.string.settings_refresh_interval_30_minutes
        RefreshInterval.ONE_HOUR -> R.string.settings_refresh_interval_1_hour
    }

@Preview
@Composable
private fun SettingsScreenPreview() {
    RadiatorTheme {
        SettingsScreen(
            state = SettingsUiState(backgroundCheckEnabled = false),
            onBack = {},
            onRefreshIntervalSelected = {},
        )
    }
}
