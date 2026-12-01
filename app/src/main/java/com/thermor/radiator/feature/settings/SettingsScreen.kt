package com.thermor.radiator.feature.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.thermor.radiator.R
import com.thermor.radiator.feature.settings.data.RefreshInterval
import com.thermor.radiator.ui.theme.RadiatorTheme

/** Settings: connects [SettingsScreen] to its [SettingsViewModel]; the system back gesture closes it too. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BackHandler(onBack = onBack)
    SettingsScreen(
        state = state,
        onBack = onBack,
        onRefreshIntervalSelected = viewModel::onRefreshIntervalSelected,
        modifier = modifier,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onRefreshIntervalSelected: (RefreshInterval) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 24.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.settings_back),
                )
            }
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(start = 4.dp),
            )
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
        }
    }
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
