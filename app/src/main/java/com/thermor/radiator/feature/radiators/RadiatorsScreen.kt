package com.thermor.radiator.feature.radiators

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thermor.radiator.R
import com.thermor.radiator.feature.radiators.data.OperatingState
import com.thermor.radiator.feature.radiators.data.Radiator
import com.thermor.radiator.feature.radiators.data.RadiatorsError
import com.thermor.radiator.feature.radiators.data.inDisplayOrder
import com.thermor.radiator.ui.theme.RadiatorTheme

/** Radiator list: connects [RadiatorsScreen] to its [RadiatorsViewModel] and refreshes it while visible. */
@Composable
fun RadiatorsRoute(
    onSignOut: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RadiatorsViewModel = viewModel(factory = RadiatorsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    RequestNotificationPermission(onGranted = viewModel::onNotificationPermissionGranted)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepRefreshed() }
    }
    RadiatorsScreen(
        state = state,
        actions =
            RadiatorsActions(
                onRefresh = viewModel::refresh,
                onSignOut = onSignOut,
                onOpenSettings = onOpenSettings,
                onPowerChange = viewModel::setPower,
                onSetpointStep = viewModel::changeSetpoint,
            ),
        modifier = modifier,
    )
}

/**
 * Asks once, when the list first shows, for the permission Android 13 and later require to show the
 * status bar icon. Android itself stops asking after the user refuses twice.
 */
@Composable
private fun RequestNotificationPermission(onGranted: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) onGranted()
        }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** User actions on the radiator list. */
data class RadiatorsActions(
    val onRefresh: () -> Unit = {},
    /** Signs out so the user can sign in again, offered when the session has expired. */
    val onSignOut: () -> Unit = {},
    val onOpenSettings: () -> Unit = {},
    /** Turns the radiator with the given id on (true) or off (false). */
    val onPowerChange: (String, Boolean) -> Unit = { _, _ -> },
    /** Moves the setpoint of the radiator with the given id by a number of 0.5 °C steps. */
    val onSetpointStep: (String, Int) -> Unit = { _, _ -> },
)

@OptIn(ExperimentalMaterial3Api::class) // PullToRefreshBox is still experimental in Material 3.
@Composable
fun RadiatorsScreen(
    state: RadiatorsUiState,
    actions: RadiatorsActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.radiators_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = actions.onOpenSettings) {
                Icon(
                    painter = painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.radiators_open_settings),
                )
            }
        }
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = actions.onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            when {
                state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                state.radiators.isEmpty() -> EmptyOrError(state = state, actions = actions)
                else -> RadiatorList(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun RadiatorList(
    state: RadiatorsUiState,
    actions: RadiatorsActions,
) {
    // Computed again only when the radiators change, not when a command or a draft setpoint changes.
    val ordered = remember(state.radiators) { state.radiators.inDisplayOrder() }
    val sharedRooms =
        remember(state.radiators) {
            state.radiators
                .mapNotNull { it.room }
                .groupingBy { it }
                .eachCount()
                .filterValues { it > 1 }
                .keys
        }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.error?.let { error ->
            item { ErrorMessage(error = error, actions = actions) }
        }
        items(ordered, key = { it.id }) { radiator ->
            RadiatorCard(
                radiator = radiator,
                showDeviceName = radiator.room in sharedRooms,
                commandState =
                    RadiatorCommandState(
                        isPending = radiator.id in state.pendingCommands,
                        draftSetpoint = state.draftSetpoints[radiator.id],
                        error = state.commandErrors[radiator.id],
                    ),
                onPowerChange = { on -> actions.onPowerChange(radiator.id, on) },
                onSetpointStep = { steps -> actions.onSetpointStep(radiator.id, steps) },
            )
        }
    }
}

/** Shown when there is no radiator to list: the error if loading failed, otherwise an empty account. */
@Composable
private fun EmptyOrError(
    state: RadiatorsUiState,
    actions: RadiatorsActions,
) {
    // Scrollable, so pull to refresh also works when there is nothing to list.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item {
            val error = state.error
            if (error != null) {
                ErrorMessage(error = error, actions = actions)
            } else {
                Text(
                    text = stringResource(R.string.radiators_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ErrorMessage(
    error: RadiatorsError,
    actions: RadiatorsActions,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(error.messageRes()),
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (error == RadiatorsError.SESSION_EXPIRED) {
            Button(onClick = actions.onSignOut) { Text(text = stringResource(R.string.radiators_sign_in_again)) }
        } else {
            Button(onClick = actions.onRefresh) { Text(text = stringResource(R.string.radiators_retry)) }
        }
    }
}

@StringRes
private fun RadiatorsError.messageRes(): Int =
    when (this) {
        RadiatorsError.NETWORK -> R.string.radiators_error_network
        RadiatorsError.SESSION_EXPIRED -> R.string.radiators_error_session_expired
        RadiatorsError.SERVICE_UNAVAILABLE -> R.string.radiators_error_service_unavailable
    }

@Preview
@Composable
private fun RadiatorsScreenPreview() {
    RadiatorTheme {
        Box {
            RadiatorsScreen(
                state =
                    RadiatorsUiState(
                        isLoading = false,
                        radiators =
                            listOf(
                                Radiator("io://g/1#1", "Radiateur 1", 19.5, OperatingState.OFF, 19.0, room = "Bureau"),
                                Radiator("io://g/2#1", "Radiateur 2", 20.25, OperatingState.ON, 21.0, room = "Salon"),
                                Radiator("io://g/3#1", "Radiateur 3", 20.5, OperatingState.ON, 21.0, room = "Salon"),
                            ),
                    ),
                actions = RadiatorsActions(),
            )
        }
    }
}
