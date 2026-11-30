package com.thermor.radiator.feature.radiators

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thermor.radiator.R
import com.thermor.radiator.feature.radiators.data.OperatingState
import com.thermor.radiator.feature.radiators.data.Radiator
import com.thermor.radiator.ui.theme.HeatingColor
import java.text.NumberFormat

/**
 * One radiator: its room, whether it heats, the measured temperature and, while it heats, its setpoint.
 * [showDeviceName] adds the radiator's own name under the room, to tell apart radiators of the same room.
 */
@Composable
fun RadiatorCard(
    radiator: Radiator,
    showDeviceName: Boolean = false,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors =
            CardDefaults.cardColors(
                // Slightly see-through, so the embers background still shows around the text.
                containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = CARD_ALPHA),
            ),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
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
            Temperatures(radiator)
        }
    }
}

/**
 * The measured temperature and, while the radiator heats, an arrow to its setpoint, at the same size:
 * "19.5 °C → 21.0 °C". Screen readers get each value with what it is, since the arrow is visual only.
 */
@Composable
private fun Temperatures(radiator: Radiator) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val measured = radiator.measuredTemperature?.let { formatTemperature(it) }
        val measuredDescription =
            measured?.let { stringResource(R.string.radiators_measured_description, it) }
                ?: stringResource(R.string.radiators_measured_unknown_description)
        Text(
            text = measured ?: stringResource(R.string.radiators_temperature_unknown),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { contentDescription = measuredDescription },
        )
        // The setpoint only matters while the radiator heats.
        if (radiator.operatingState == OperatingState.ON && radiator.setpoint != null) {
            val setpoint = formatTemperature(radiator.setpoint)
            val setpointDescription = stringResource(R.string.radiators_setpoint_description, setpoint)
            // Decorative: the descriptions of the two temperatures already say what each one is.
            Icon(
                painter = painterResource(R.drawable.ic_arrow_forward),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(ARROW_SIZE),
            )
            Text(
                text = setpoint,
                style = MaterialTheme.typography.headlineMedium,
                color = OperatingState.ON.color(),
                modifier = Modifier.semantics { contentDescription = setpointDescription },
            )
        }
    }
}

@Composable
private fun formatTemperature(celsius: Double): String {
    val number =
        NumberFormat.getNumberInstance().apply {
            minimumFractionDigits = 1
            maximumFractionDigits = 1
        }
    return stringResource(R.string.radiators_temperature, number.format(celsius))
}

@Composable
private fun OperatingState.color() =
    when (this) {
        OperatingState.ON -> HeatingColor
        OperatingState.OFF, OperatingState.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }

@StringRes
private fun OperatingState.labelRes(): Int =
    when (this) {
        OperatingState.ON -> R.string.radiators_state_on
        OperatingState.OFF -> R.string.radiators_state_off
        OperatingState.UNKNOWN -> R.string.radiators_state_unknown
    }

private const val CARD_ALPHA = 0.85f

/** The icon has inner margins: at this size the arrow itself is a little shorter than the temperature digits. */
private val ARROW_SIZE = 36.dp
