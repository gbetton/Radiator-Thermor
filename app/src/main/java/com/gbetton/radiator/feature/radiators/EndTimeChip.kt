package com.gbetton.radiator.feature.radiators

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.radiators.autostop.formatEndTime
import java.time.Duration
import java.time.LocalTime

/**
 * "Arrêt à 23:00" on the card of a radiator that is on. The time is greyed when no stop is scheduled, for
 * example when the radiator was turned on elsewhere. Tapping the chip opens the time picker; choosing a time
 * schedules the stop.
 */
@Composable
fun EndTimeChip(
    endTime: LocalTime,
    stopScheduled: Boolean,
    onEndTimeChange: (LocalTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val time = endTime.formatEndTime()
    val description =
        stringResource(
            if (stopScheduled) R.string.radiators_end_time_scheduled else R.string.radiators_end_time_not_scheduled,
            time,
        )
    val greyed = MaterialTheme.colorScheme.onSurface.copy(alpha = GREYED_ALPHA)
    AssistChip(
        onClick = { picking = true },
        label = { Text(stringResource(R.string.radiators_end_time_chip, time)) },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_schedule),
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
        },
        colors =
            if (stopScheduled) {
                AssistChipDefaults.assistChipColors()
            } else {
                AssistChipDefaults.assistChipColors(labelColor = greyed, leadingIconContentColor = greyed)
            },
        modifier = modifier.semantics { contentDescription = description },
    )
    if (picking) {
        EndTimePickerDialog(
            initial = endTime,
            onConfirm = {
                picking = false
                onEndTimeChange(it)
            },
            onDismiss = { picking = false },
        )
    }
}

/**
 * The standard Android clock dial, with a button to switch to keyboard input, in 24-hour format. Any time
 * can be confirmed: one already passed today stops the radiator tomorrow.
 */
@OptIn(ExperimentalMaterial3Api::class) // The Material 3 time picker is still experimental.
@Composable
private fun EndTimePickerDialog(
    initial: LocalTime,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    var keyboard by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.radiators_end_time_title)) },
        text = {
            if (keyboard) TimeInput(state = state) else TimePicker(state = state)
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = { keyboard = !keyboard }) {
                    val icon = if (keyboard) R.drawable.ic_schedule else R.drawable.ic_keyboard
                    val label = if (keyboard) R.string.radiators_end_time_dial else R.string.radiators_end_time_keyboard
                    Icon(painter = painterResource(icon), contentDescription = stringResource(label))
                }
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.radiators_end_time_cancel)) }
                    TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) {
                        Text(stringResource(R.string.radiators_end_time_confirm))
                    }
                }
            }
        },
    )
}

private const val GREYED_ALPHA = 0.38f

private val NOTICE_OUTLINE_WIDTH = 2.dp

/**
 * "Chambre restera allumé encore 2 h 30." above the card of a radiator whose end time was just changed: a card
 * like the radiator cards, but opaque with an outline so it stands out from them.
 */
@Composable
fun EndTimeNoticeCard(
    notice: EndTimeNotice,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    NoticeCard(
        text =
            stringResource(
                R.string.radiators_end_time_notice,
                notice.title,
                formatRemaining(resources, notice.remaining),
            ),
        modifier = modifier,
    )
}

/** A short message shown for a few seconds on the list, read aloud by TalkBack. */
@Composable
fun NoticeCard(
    text: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(NOTICE_OUTLINE_WIDTH, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** How long until a stop, rounded to the minute: "2 h 30", "3 h" or "45 min". */
fun formatRemaining(
    resources: Resources,
    remaining: Duration,
): String {
    val minutes = (remaining.seconds + SECONDS_PER_MINUTE / 2) / SECONDS_PER_MINUTE
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        hours == 0L -> resources.getString(R.string.radiators_duration_minutes, rest)
        rest == 0L -> resources.getString(R.string.radiators_duration_hours, hours)
        else -> resources.getString(R.string.radiators_duration_hours_minutes, hours, rest)
    }
}

private const val SECONDS_PER_MINUTE = 60L
private const val MINUTES_PER_HOUR = 60L
