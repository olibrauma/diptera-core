package com.olibrauma.dipteracore.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.PayloadExtra
import com.olibrauma.dipteracore.engine.payload.SensorGroup
import com.olibrauma.dipteracore.engine.payload.SensorKind
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.rememberNotice
import com.olibrauma.dipteracore.ui.common.helpRes
import com.olibrauma.dipteracore.ui.common.withLatinGaps
import com.olibrauma.dipteracore.ui.common.labelRes
import com.olibrauma.dipteracore.ui.common.text
import com.olibrauma.dipteracore.ui.common.label
import com.olibrauma.dipteracore.ui.viewmodel.TelemetryViewModel

/**
 * What goes in the body. One level below [TelemetryScreen]. Grouped by origin: things in the same section appear and
 * disappear together.
 */
@Composable
fun PayloadScreen(viewModel: TelemetryViewModel = viewModel(factory = TelemetryViewModel.Factory), onBack: () -> Unit) {
    val model by viewModel.deviceModel.collectAsStateWithLifecycle()
    val selection by viewModel.sensorSelection.collectAsStateWithLifecycle()

    SettingsPage(
        title = stringResource(R.string.payload_row),
        onBack = onBack,
    ) {
        stage(0) {
            // From most certain: the device itself → around the device → positioning (does not come indoors).
            section(stringResource(R.string.section_payload_record)) {
                SensorGroup.DEVICE.kinds.forEach { row(sensorRow(model, selection, it, viewModel::setSensorEnabled)) }
                extraRows(model, PayloadExtra.TIME, PayloadExtra.KIND).forEach { row(it) }
            }
            section(stringResource(R.string.section_payload_sensors)) {
                SensorGroup.ENVIRONMENT.kinds.forEach { row(sensorRow(model, selection, it, viewModel::setSensorEnabled)) }
            }
            section(stringResource(R.string.section_payload_location)) {
                SensorGroup.FIX.kinds.forEach { row(sensorRow(model, selection, it, viewModel::setSensorEnabled)) }
            }
        }
    }
}

/**
 * The row for one kind. While emulating a model it only becomes untouchable; the row is always shown (so what the model
 * lacks can be read).
 */
private fun sensorRow(
    model: DeviceModel,
    selection: SensorSelection,
    kind: SensorKind,
    onToggle: (SensorKind, Boolean) -> Unit,
): SettingsRow = { shapes ->
    // Why it is untouchable: decided by the model, or location is off.
    val showLockedNotice = rememberNotice(if (!model.choosable) model.lockedReason() else stringResource(R.string.payload_needs_location))
    switchRow(
        title = stringResource(kind.labelRes),
        checked = kind in model.effective(selection),
        onCheckedChange = { onToggle(kind, it) },
        enabled = model.canChoose(kind, selection),
        onLocked = showLockedNotice,
        // Even "battery" means different things per model, so the key name and range are shown in place.
        subtitle = model.hint(kind)?.text(),
        help = kind.helpRes?.let { stringResource(it) },
    )(shapes)
}

/** The row for things in the body that are not measured values. Whether they are included is decided by the model, so it is untouchable (pressing says so). */
private fun extraRows(
    model: DeviceModel,
    vararg extras: PayloadExtra,
): List<SettingsRow> = extras.map { extra ->
    { shapes ->
        switchRow(
            title = stringResource(extra.labelRes),
            checked = extra in model.extras,
            onCheckedChange = {},
            enabled = false,
            onLocked = rememberNotice(model.lockedReason()),
            subtitle = model.hint(extra)?.text(),
        )(shapes)
    }
}

/** The reason it is untouchable: decided by the model. */
@Composable
private fun DeviceModel.lockedReason(): String =
    stringResource(R.string.payload_locked_by_model, label()).withLatinGaps()
