package com.gbetton.radiator.feature.radiators

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.autostop.formatEndTime
import com.gbetton.radiator.feature.radiators.data.CommandError
import com.gbetton.radiator.feature.radiators.data.OperatingState
import com.gbetton.radiator.feature.radiators.data.Radiator
import com.gbetton.radiator.ui.theme.HeatingColor
import java.text.NumberFormat
import java.time.LocalTime

/**
 * One radiator: its room, whether it heats with a switch to change it, the measured temperature and,
 * while it heats, its setpoint with − and + buttons and its end time ([endTime], [stopScheduled]), and the
 * failure of its last automatic stop ([failedStop]).
 * [showDeviceName] adds the radiator's own name under the room, to tell apart radiators of the same room.
 * [elevation] raises the card, for example while the user drags it.
 */
@Composable
fun RadiatorCard(
    radiator: Radiator,
    modifier: Modifier = Modifier,
    elevation: Dp = 0.dp,
    showDeviceName: Boolean = false,
    commandState: RadiatorCommandState = RadiatorCommandState(),
    onPowerChange: (Boolean) -> Unit = {},
    onSetpointStep: (Int) -> Unit = {},
    endTime: LocalTime? = null,
    stopScheduled: Boolean = false,
    onEndTimeChange: (LocalTime) -> Unit = {},
    failedStop: LocalTime? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = elevation),
        colors =
            CardDefaults.cardColors(
                // Slightly see-through, so the embers background still shows around the text.
                containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = CARD_ALPHA),
            ),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = radiator.title, style = MaterialTheme.typography.titleMedium)
                    if (showDeviceName) {
                        Text(
                            text = radiator.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(radiator.operatingState.labelRes()),
                        style = MaterialTheme.typography.labelLarge,
                        color = radiator.operatingState.color(),
                    )
                }
                PowerControl(radiator = radiator, isPending = commandState.isPending, onPowerChange = onPowerChange)
            }
            // An unreachable radiator has no up-to-date temperature to show.
            if (radiator.operatingState != OperatingState.OFFLINE) {
                Temperatures(
                    radiator = radiator,
                    commandState = commandState,
                    onSetpointStep = onSetpointStep,
                    modifier = Modifier.align(Alignment.End),
                )
            }
            // The end time only matters while the radiator heats (issue #5).
            if (endTime != null && radiator.canSwitchPower && radiator.operatingState == OperatingState.ON) {
                EndTimeChip(endTime = endTime, stopScheduled = stopScheduled, onEndTimeChange = onEndTimeChange)
            }
            // Shown until the user acts on the radiator, in case the failure notification could not be shown.
            failedStop?.let { time ->
                Text(
                    text = stringResource(R.string.autostop_failed_text, time.formatEndTime()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            commandState.error?.let { error ->
                Text(
                    text = stringResource(error.messageRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

/** The on/off switch, replaced by a progress indicator while a command is not confirmed. */
@Composable
private fun PowerControl(
    radiator: Radiator,
    isPending: Boolean,
    onPowerChange: (Boolean) -> Unit,
) {
    Box(modifier = Modifier.size(POWER_CONTROL_SIZE), contentAlignment = Alignment.Center) {
        if (isPending) {
            val pending = stringResource(R.string.radiators_command_pending)
            CircularProgressIndicator(
                modifier = Modifier.size(PROGRESS_SIZE).semantics { contentDescription = pending },
                strokeWidth = PROGRESS_STROKE_WIDTH,
            )
        } else if (radiator.canSwitchPower && radiator.operatingState != OperatingState.OFFLINE) {
            val description = stringResource(R.string.radiators_power_description, radiator.title)
            Switch(
                checked = radiator.operatingState == OperatingState.ON,
                onCheckedChange = onPowerChange,
                modifier = Modifier.semantics { contentDescription = description },
            )
        }
    }
}

/**
 * The measured temperature and, while the radiator heats, an arrow to its setpoint at the same size,
 * with − and + around it when the setpoint can be changed: "19.5 °C → − 21.0 °C +". A setpoint chosen
 * and not confirmed yet shows in the regular text color; it turns orange once the radiator confirms it.
 */
@Composable
private fun Temperatures(
    radiator: Radiator,
    commandState: RadiatorCommandState,
    onSetpointStep: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val measured = radiator.measuredTemperature?.let { formatTemperature(it) }
        val measuredDescription =
            measured?.let { stringResource(R.string.radiators_measured_description, it) }
                ?: stringResource(R.string.radiators_measured_unknown_description)
        Text(
            text = measured ?: stringResource(R.string.radiators_temperature_unknown),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { contentDescription = measuredDescription },
        )
        val shownSetpoint = commandState.draftSetpoint ?: radiator.setpoint
        // The setpoint only matters while the radiator heats.
        if (radiator.operatingState == OperatingState.ON && shownSetpoint != null) {
            // Decorative: the descriptions of the two temperatures already say what each one is.
            Icon(
                painter = painterResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ARROW_SIZE),
            )
            val range = radiator.setpointRange
            if (range != null) {
                StepButton(
                    iconRes = R.drawable.ic_remove,
                    descriptionRes = R.string.radiators_setpoint_decrease,
                    enabled = shownSetpoint > range.start,
                    onClick = { onSetpointStep(-1) },
                )
            }
            val setpoint = formatTemperature(shownSetpoint)
            val setpointDescription = stringResource(R.string.radiators_setpoint_description, setpoint)
            Text(
                text = setpoint,
                style = MaterialTheme.typography.headlineMedium,
                color = if (commandState.draftSetpoint != null) Color.Unspecified else HeatingColor,
                modifier = Modifier.semantics { contentDescription = setpointDescription },
            )
            if (range != null) {
                StepButton(
                    iconRes = R.drawable.ic_add,
                    descriptionRes = R.string.radiators_setpoint_increase,
                    enabled = shownSetpoint < range.endInclusive,
                    onClick = { onSetpointStep(1) },
                )
            }
        }
    }
}

@Composable
private fun StepButton(
    @DrawableRes iconRes: Int,
    @StringRes descriptionRes: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(STEP_BUTTON_SIZE)) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = stringResource(descriptionRes),
            modifier = Modifier.size(STEP_ICON_SIZE),
        )
    }
}

@Composable
private fun formatTemperature(celsius: Double): String {
    // A change of language recreates the screen, so the format can be kept between recompositions.
    val number =
        remember {
            NumberFormat.getNumberInstance().apply {
                minimumFractionDigits = 1
                maximumFractionDigits = 1
            }
        }
    return stringResource(R.string.radiators_temperature, number.format(celsius))
}

@Composable
private fun OperatingState.color() =
    when (this) {
        OperatingState.ON -> HeatingColor
        OperatingState.OFF, OperatingState.UNKNOWN, OperatingState.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

@StringRes
private fun OperatingState.labelRes(): Int =
    when (this) {
        OperatingState.ON -> R.string.radiators_state_on
        OperatingState.OFF -> R.string.radiators_state_off
        OperatingState.UNKNOWN -> R.string.radiators_state_unknown
        OperatingState.OFFLINE -> R.string.radiators_state_offline
    }

@StringRes
private fun CommandError.messageRes(): Int =
    when (this) {
        CommandError.NETWORK -> R.string.radiators_command_error_network
        CommandError.SESSION_EXPIRED -> R.string.radiators_command_error_session_expired
        CommandError.SERVICE_UNAVAILABLE -> R.string.radiators_command_error_service_unavailable
        CommandError.REJECTED -> R.string.radiators_command_error_rejected
        CommandError.NO_CONFIRMATION -> R.string.radiators_command_error_no_confirmation
    }

private const val CARD_ALPHA = 0.85f

/** Size of a Material 3 switch, so the card does not move when the progress indicator replaces it. */
private val POWER_CONTROL_SIZE = DpSize(width = 52.dp, height = 32.dp)

private val PROGRESS_SIZE = 24.dp

private val PROGRESS_STROKE_WIDTH = 2.dp

/** Visual size; Material keeps a 48 dp touch target around the button. */
private val STEP_BUTTON_SIZE = 29.dp

private val STEP_ICON_SIZE = 19.dp

/** The icon has inner margins: at this size the arrow itself is clearly shorter than the temperature digits. */
private val ARROW_SIZE = 29.dp
