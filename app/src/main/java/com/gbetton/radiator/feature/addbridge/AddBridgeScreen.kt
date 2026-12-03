package com.gbetton.radiator.feature.addbridge

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gbetton.radiator.R
import com.gbetton.radiator.feature.addbridge.data.BridgeError
import com.gbetton.radiator.feature.addbridge.data.BridgePin
import com.gbetton.radiator.ui.component.FormMessage
import com.gbetton.radiator.ui.component.LoadingButton
import com.gbetton.radiator.ui.component.StepScreen
import com.gbetton.radiator.ui.theme.RadiatorTheme
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/**
 * Bridge flow: connects [AddBridgeScreen] to its [AddBridgeViewModel]. [onHasBridge] runs when the account
 * already has a bridge, [onDone] once the bridge is added; back calls [onBack], except while it is being added.
 */
@Composable
fun AddBridgeRoute(
    viewModel: AddBridgeViewModel,
    onBack: () -> Unit,
    onHasBridge: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val leave = { if (!state.isLoading) onBack() }
    BackHandler(onBack = leave)
    LaunchedEffect(state.hasBridge) { if (state.hasBridge) onHasBridge() }
    LaunchedEffect(state.isDone) { if (state.isDone) onDone() }
    AddBridgeScreen(
        state = state,
        actions =
            AddBridgeActions(
                onBack = leave,
                onNext = viewModel::next,
                onPinChange = viewModel::onPinChange,
                onScan = { scanQrCode(context, viewModel::onQrScanned, viewModel::onScanUnavailable) },
                onAdd = viewModel::addBridge,
            ),
        modifier = modifier,
    )
}

/** Scans a QR code with the Google Play services scanner, which needs no camera permission from the app. */
private fun scanQrCode(
    context: Context,
    onScanned: (String) -> Unit,
    onUnavailable: () -> Unit,
) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
    GmsBarcodeScanning
        .getClient(context, options)
        .startScan()
        .addOnSuccessListener { barcode -> barcode.rawValue?.let(onScanned) }
        // Cancelling the scan is not a failure: the user simply types the PIN.
        .addOnFailureListener { onUnavailable() }
}

/** User actions on the bridge flow. */
data class AddBridgeActions(
    val onBack: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onPinChange: (String) -> Unit = {},
    val onScan: () -> Unit = {},
    val onAdd: () -> Unit = {},
)

@Composable
fun AddBridgeScreen(
    state: AddBridgeUiState,
    actions: AddBridgeActions,
    modifier: Modifier = Modifier,
) {
    StepScreen(
        title = stringResource(R.string.add_bridge_title),
        // The check comes before the two steps the user sees.
        step = maxOf(state.step.ordinal, 1),
        stepCount = AddBridgeStep.entries.size - 1,
        onBack = actions.onBack,
        modifier = modifier,
    ) {
        when (state.step) {
            AddBridgeStep.CHECK -> CheckStep()
            AddBridgeStep.PREPARE -> PrepareStep(actions)
            AddBridgeStep.PIN -> PinStep(state, actions)
        }
    }
}

@Composable
private fun ColumnScope.CheckStep() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(text = stringResource(R.string.add_bridge_checking))
    }
}

@Composable
private fun PrepareStep(actions: AddBridgeActions) {
    Text(text = stringResource(R.string.add_bridge_prepare))
    LoadingButton(text = stringResource(R.string.add_bridge_next), isLoading = false, onClick = actions.onNext)
}

@Composable
private fun ColumnScope.PinStep(
    state: AddBridgeUiState,
    actions: AddBridgeActions,
) {
    Text(text = stringResource(R.string.add_bridge_pin_explanation))
    OutlinedTextField(
        value = state.pin,
        onValueChange = actions.onPinChange,
        label = { Text(stringResource(R.string.add_bridge_pin)) },
        placeholder = { Text(PIN_PLACEHOLDER) },
        isError = state.pinIncomplete,
        supportingText =
            if (state.pinIncomplete) {
                (
                    {
                        Text(
                            stringResource(R.string.add_bridge_pin_incomplete),
                        )
                    }
                )
            } else {
                null
            },
        singleLine = true,
        enabled = !state.isLoading,
        visualTransformation = PinVisualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { actions.onAdd() }),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(
        onClick = actions.onScan,
        enabled = !state.isLoading,
        modifier = Modifier.align(Alignment.CenterHorizontally),
    ) {
        Text(text = stringResource(R.string.add_bridge_scan))
    }
    state.scanProblem?.let { FormMessage(text = stringResource(it.messageRes()), isError = true) }
    state.error?.let { FormMessage(text = stringResource(it.messageRes()), isError = true) }
    if (state.isLoading) {
        Text(
            text = stringResource(R.string.add_bridge_progress),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    LoadingButton(
        text = stringResource(R.string.add_bridge_submit),
        isLoading = state.isLoading,
        onClick = actions.onAdd,
    )
}

/** Shows the digits grouped by 4 with dashes, as on the label, while the field keeps the digits only. */
private object PinVisualTransformation : VisualTransformation {
    private const val GROUP = 4

    override fun filter(text: AnnotatedString): TransformedText {
        val formatted = BridgePin.format(text.text)
        val mapping =
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int = offset + (offset - 1).coerceAtLeast(0) / GROUP

                override fun transformedToOriginal(offset: Int): Int =
                    (offset - offset / (GROUP + 1)).coerceIn(0, text.length)
            }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}

/** Shows the expected format; digits are not words to translate. */
private const val PIN_PLACEHOLDER = "0000-0000-0000"

@StringRes
private fun ScanProblem.messageRes(): Int =
    when (this) {
        ScanProblem.NO_PIN -> R.string.add_bridge_scan_no_pin
        ScanProblem.UNAVAILABLE -> R.string.add_bridge_scan_unavailable
    }

@StringRes
private fun BridgeError.messageRes(): Int =
    when (this) {
        BridgeError.NETWORK -> R.string.add_bridge_error_network
        BridgeError.SERVICE_UNAVAILABLE -> R.string.add_bridge_error_service_unavailable
        BridgeError.SESSION_EXPIRED -> R.string.add_bridge_error_session_expired
        BridgeError.REJECTED -> R.string.add_bridge_error_rejected
        BridgeError.FAILED -> R.string.add_bridge_error_failed
        BridgeError.TIMEOUT -> R.string.add_bridge_error_timeout
    }

@Preview
@Composable
private fun AddBridgeScreenPreview() {
    RadiatorTheme {
        AddBridgeScreen(
            state = AddBridgeUiState(step = AddBridgeStep.PIN, pin = "12345678"),
            actions = AddBridgeActions(),
        )
    }
}
