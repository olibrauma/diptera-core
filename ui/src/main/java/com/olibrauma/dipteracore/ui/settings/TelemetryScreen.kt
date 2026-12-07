package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.ContinueGap
import androidx.compose.material3.Button
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.Column

import com.olibrauma.dipteracore.ui.common.rememberFormCheck
import com.olibrauma.dipteracore.ui.common.focusOn

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.sending.BackgroundAccess
import com.olibrauma.dipteracore.engine.decision.Availability
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.HarvestPayload
import com.olibrauma.dipteracore.engine.sending.HourMinuteSecond
import com.olibrauma.dipteracore.engine.sending.ParserMatch
import com.olibrauma.dipteracore.engine.sending.ParserNeed
import com.olibrauma.dipteracore.engine.sending.ReportIntervalStore
import com.olibrauma.dipteracore.engine.sending.effectiveFor
import com.olibrauma.dipteracore.engine.sending.endpointFor
import com.olibrauma.dipteracore.engine.sending.parserMatch
import com.olibrauma.dipteracore.engine.sending.parserNeed
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.rememberAccessGranted
import com.olibrauma.dipteracore.ui.common.settingsIntent
import com.olibrauma.dipteracore.ui.common.CodeBlock
import com.olibrauma.dipteracore.ui.common.rememberCodeCopy
import com.olibrauma.dipteracore.ui.common.InfoButton
import com.olibrauma.dipteracore.ui.common.RadioRow
import com.olibrauma.dipteracore.ui.common.SettingsDialog
import com.olibrauma.dipteracore.ui.common.SettingsSheet
import com.olibrauma.dipteracore.ui.common.labelRes
import com.olibrauma.dipteracore.ui.common.text
import com.olibrauma.dipteracore.ui.common.label
import com.olibrauma.dipteracore.ui.common.summary
import com.olibrauma.dipteracore.ui.edition.UnlockOffer
import com.olibrauma.dipteracore.ui.viewmodel.TelemetryViewModel
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel
import java.util.concurrent.TimeUnit

/** Settings for sending: the model to emulate, what to send at what interval, and how. */
@Composable
fun TelemetryScreen(
    viewModel: TelemetryViewModel = viewModel(factory = TelemetryViewModel.Factory),
    sim: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onPayloadRequested: () -> Unit,
    onBack: () -> Unit,
    /** The prompt when trying to choose a locked device ([com.olibrauma.dipteracore.ui.edition.EditionUi.unlockOffer]). */
    unlockOffer: @Composable () -> UnlockOffer? = { null },
    /** Opens an edition settings destination from the prompt's link. */
    onEditionEntryRequested: (route: String) -> Unit = {},
) {
    val model by viewModel.deviceModel.collectAsStateWithLifecycle()
    val modelAvailability by viewModel.modelAvailability.collectAsStateWithLifecycle()
    val offer = unlockOffer()
    // Choosing a locked device and pressing [Done] shows the prompt ([UnlockGate]). Once unlocked, that device is used.
    val modelGate = rememberUnlockGate(offer, stringResource(R.string.device_unavailable))
    val chooseModel: (DeviceModel) -> Unit = { m ->
        modelGate.attempt({ modelAvailability.getValue(m.id) }) { viewModel.setDeviceModel(m) }
    }
    val selection by viewModel.sensorSelection.collectAsStateWithLifecycle()
    val interval by viewModel.reportIntervalMillis.collectAsStateWithLifecycle()
    val storedFormat by viewModel.payloadFormat.collectAsStateWithLifecycle()
    val storedProtocol by viewModel.protocol.collectAsStateWithLifecycle()
    val group by viewModel.groupSettings.collectAsStateWithLifecycle()
    val backgroundAccess by viewModel.backgroundAccess.collectAsStateWithLifecycle()
    val shownAccess = backgroundAccess.filter { it.applies }.sorted().toSet()
    val granted = rememberAccessGranted(shownAccess)
    val context = LocalContext.current
    var choosingModel by rememberSaveable { mutableStateOf(false) }
    var editingInterval by rememberSaveable { mutableStateOf(false) }
    var choosingFormat by rememberSaveable { mutableStateOf(false) }
    var choosingProtocol by rememberSaveable { mutableStateOf(false) }

    // What is possible changes with the model. The selection itself is kept and shown adjusted to values that work for this model.
    val formats = model.formats
    val protocols = model.protocols
    val format = storedFormat.effectiveFor(model)
    val protocol = storedProtocol.effectiveFor(model)

    // The combination of these three decides the parser that should be in the group. Agreement is a relation between
    // "what is selected now" and "what is in the group now", so it is checked again on open and when the combination
    // changes. Pulling reads it again too.
    val checking by sim.metadataChecking.collectAsStateWithLifecycle()
    val access by viewModel.metadataAccess.collectAsStateWithLifecycle()
    val need = remember(model, format, protocol) { parserNeed(model, format, protocol) }
    LaunchedEffect(model, format, protocol) { sim.checkMetadataAccess() }

    SettingsPage(
        title = stringResource(R.string.title_telemetry),
        onBack = onBack,
        onRefresh = { sim.checkMetadataAccess() },
        isLoading = checking,
    ) {
        stage(0) {
            // A section without a heading. Every option below is decided by this, so it belongs to no section.
            section {
                value(
                    title = stringResource(R.string.device_row),
                    value = model.label(),
                    onEdit = { choosingModel = true },
                    maxLines = 2,
                )
            }
            section(stringResource(R.string.section_measurement)) {
                chevron(
                    title = stringResource(R.string.payload_row),
                    value = stringResource(R.string.payload_row_note),
                    onClick = onPayloadRequested,
                )
                value(
                    title = stringResource(R.string.interval_row),
                    value = intervalLabel(interval),
                    onEdit = { editingInterval = true },
                )
                // Whether to keep the interval during sleep. The toggle is Android's "Alarms & reminders" permission
                // itself; the app holds no separate value (holding one would allow "on" while the permission is revoked).
                // Pressing opens this app's page for that permission. Re-read on return ([rememberAccessGranted]).
                val exact = BackgroundAccess.EXACT_ALARMS
                if (exact in shownAccess) {
                    val on = granted[exact] == true
                    switch(
                        title = stringResource(R.string.exact_interval_row),
                        checked = on,
                        onCheckedChange = { context.startActivity(exact.settingsIntent(context)) },
                        subtitle = stringResource(if (on) R.string.exact_interval_on else R.string.exact_interval_off),
                    )
                }
            }
            // How to send. What is decided goes below what decides it. The destination is decided by the protocol, so it
            // cannot be chosen. Things with only one option are not offered as choices either.
            section(stringResource(R.string.section_sending)) {
                value(
                    title = stringResource(R.string.payload_format_row),
                    value = stringResource(format.labelRes),
                    onEdit = { choosingFormat = true }.takeIf { formats.size > 1 },
                )
                value(
                    title = stringResource(R.string.protocol_row),
                    value = stringResource(protocol.labelRes),
                    onEdit = { choosingProtocol = true }.takeIf { protocols.size > 1 },
                )
                value(
                    title = stringResource(R.string.term_endpoint),
                    value = endpointFor(model, protocol),
                    monospace = true,
                )
            }
            // Agreement between the [Send] choices (format, protocol) and the group settings. Placed right below [Send].
            if (parserAgreementShown(need, group?.binaryParserEnabled, group?.binaryParserFormat, access)) {
                block {
                    ParserAgreement(
                        need = need,
                        enabled = group?.binaryParserEnabled,
                        actual = group?.binaryParserFormat,
                        access = access,
                    )
                }
            }
        }
    }

    if (choosingFormat) {
        ChoiceSheet(
            title = stringResource(R.string.payload_format_row),
            options = formats,
            label = { stringResource(it.labelRes) },
            current = format,
            onSelect = { viewModel.setPayloadFormat(it); choosingFormat = false },
            onDismiss = { choosingFormat = false },
        )
    }
    if (choosingProtocol) {
        ChoiceSheet(
            title = stringResource(R.string.protocol_row),
            options = protocols,
            label = { stringResource(it.labelRes) },
            current = protocol,
            onSelect = { viewModel.setProtocol(it); choosingProtocol = false },
            onDismiss = { choosingProtocol = false },
        )
    }
    if (editingInterval) {
        IntervalDialog(
            current = interval,
            onSave = { viewModel.setReportInterval(it); editingInterval = false },
            onDismiss = { editingInterval = false },
        )
    }
    if (choosingModel) {
        ChoiceSheet(
            title = stringResource(R.string.device_row),
            options = viewModel.deviceModels,
            label = { it.label() },
            supporting = { it.summary() },
            current = model,
            onSelect = { chooseModel(it); choosingModel = false },
            onDismiss = { choosingModel = false },
            // Some models' shape is unclear from the name alone, so the (i) opens the JSON actually sent.
            // The sample is built the same way as sending, with the current sensor selection and the time it opened ([HarvestPayload.sample]).
            // Samples of locked devices can be seen too. Compare what you would get, then [Done] shows the prompt.
            help = { HarvestPayload.sample(it, selection) },
            locked = offer?.let { o ->
                Locked(badge = o.badge, test = { modelAvailability.getValue(it.id) != Availability.AVAILABLE }, onChosen = chooseModel)
            },
            // Headings come from the definitions (whether it reproduces a product is decided by the app that added the definition).
            heading = { it.group?.text() },
        )
    }
    modelGate.Host(onLink = onEditionEntryRequested)
}

/**
 * Options not usable now. [badge] is added to the name, and [Done] calls [onChosen] without deciding (the caller shows
 * the unlock prompt).
 */
private class Locked<T>(
    val badge: String,
    val test: (T) -> Boolean,
    val onChosen: (T) -> Unit,
)

/** Reads like "1 min 30 s". Zero units are not shown. */
@Composable
private fun intervalLabel(millis: Long): String {
    val (h, m, sec) = HourMinuteSecond.of(millis)
    return listOfNotNull(
        h.takeIf { it > 0 }?.let { stringResource(R.string.interval_hours, it) },
        m.takeIf { it > 0 }?.let { stringResource(R.string.interval_minutes, it) },
        sec.takeIf { it > 0 }?.let { stringResource(R.string.interval_seconds, it) },
    ).joinToString(" ")
}

/**
 * Sets the send interval. Input is seconds only, shown converted to hours, minutes and seconds below the field.
 *
 * Typed numbers are not truncated by digits. Input is accepted as far as it goes, what to do is shown below the field,
 * and only saving is blocked. Only characters that make up numbers are accepted (digits, decimal point, minus sign).
 */
@Composable
private fun IntervalDialog(
    current: Long,
    onSave: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var seconds by rememberSaveable(current) { mutableStateOf(TimeUnit.MILLISECONDS.toSeconds(current).toString()) }
    val typed = seconds.trim()
    val entered = typed.toLongOrNull()
    val digitsOnly = typed.isNotEmpty() && typed.all { it.isDigit() }
    val problem = when {
        typed.isEmpty() -> R.string.interval_empty
        entered == null && !digitsOnly -> R.string.interval_not_a_number
        // Digits only but unreadable means it does not fit in a Long. Show "within 24 hours".
        entered == null -> R.string.interval_too_long
        entered < ReportIntervalStore.MIN_SECONDS -> R.string.interval_too_short
        entered > ReportIntervalStore.MAX_SECONDS -> R.string.interval_too_long
        else -> null
    }
    val check = rememberFormCheck()
    SettingsDialog(
        title = stringResource(R.string.interval_row),
        confirmLabel = stringResource(R.string.action_save),
        onConfirm = { entered?.let { onSave(TimeUnit.SECONDS.toMillis(it)) } },
        onDismiss = onDismiss,
        // The reason is already shown below the field before pressing. When pressed, move to the field.
        check = check,
        problems = if (problem != null) listOf(IntervalField) else emptyList(),
    ) {
        OutlinedTextField(
            value = seconds,
            onValueChange = { text -> seconds = text.filter { it.isDigit() || it == '.' || it == '-' } },
            label = { Text(stringResource(R.string.interval_field_label)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            isError = problem != null,
            supportingText = {
                Text(problem?.let { stringResource(it) } ?: intervalLabel(TimeUnit.SECONDS.toMillis(entered!!)))
            },
            modifier = Modifier.fillMaxWidth().focusOn(check, IntervalField),
        )
    }
}

/** The key of [IntervalDialog]'s field ([com.olibrauma.dipteracore.ui.common.FormCheck]). */
private const val IntervalField = "interval"

/** Whether [ParserAgreement] shows anything. If not, no block is placed on the page. */
private fun parserAgreementShown(
    need: ParserNeed?,
    enabled: Boolean?,
    actual: String?,
    access: MetadataAccess,
): Boolean = if (enabled == null) {
    access == MetadataAccess.DISABLED
} else {
    parserMatch(need, enabled, actual) != ParserMatch.OK
}

/**
 * How what is about to be sent fits the group's binary parser. Shown only when they do not match. The transfer
 * succeeds and only the content is wrong, so the records give no clue.
 *
 * Silent when the group settings could not be read. But if the metadata service is disabled, it can never be checked,
 * so that is shown. The metadata service has no endpoint to rewrite settings, so a string is shown for the user to
 * paste into the console.
 */
@Composable
private fun ParserAgreement(
    need: ParserNeed?,
    enabled: Boolean?,
    actual: String?,
    access: MetadataAccess,
) {
    if (enabled == null) {
        if (access == MetadataAccess.DISABLED) {
            SettingsAlert(
                title = stringResource(R.string.metadata_disabled_title),
                body = stringResource(R.string.metadata_disabled_body),
                tone = AlertTone.Warning,
            )
        }
        return
    }
    val match = parserMatch(need, enabled, actual)
    if (match == ParserMatch.OK) return
    // Whether off or mismatched, what remains in Harvest is unreadable as values. The symptom and the fix (paste the
    // recommended string) are the same, so it is shown with the same severity.
    SettingsAlert(
        title = stringResource(R.string.parser_title),
        tone = AlertTone.Warning,
        code = need?.recommended,
        copyLabel = stringResource(R.string.payload_format_copy),
        copiedLabel = stringResource(R.string.payload_format_copied),
    )
}

/**
 * A sheet for choosing one from a fixed set. Without [help], choosing decides immediately.
 *
 * With [help], an (i) is added beside the title, and pressing it opens a sample of the selected option below the title.
 * Choosing again changes the sample too. **Choosing does not decide right away; [Done] at the bottom of the sheet
 * decides** (so samples can be compared). The sample opens above the options. The sheet is anchored at the bottom and
 * grows upward, so the options and [Done] do not move. Which sample it is is shown by a name above it.
 */
@Composable
private fun <T> ChoiceSheet(
    title: String,
    options: List<T>,
    label: @Composable (T) -> String,
    current: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    help: ((T) -> String)? = null,
    /** Options not usable now (only with [help]). */
    locked: Locked<T>? = null,
    /**
     * Option headings (only with [help]). Options with null are listed first without a heading, and the rest are grouped
     * under headings. If everything under a heading is [locked], the badge is added once to the heading rather than to each row.
     */
    heading: (@Composable (T) -> String?)? = null,
    /** A line added below the name (only with [help]). */
    supporting: (@Composable (T) -> String?)? = null,
) {
    if (help == null) {
        // Options without samples are decided as soon as chosen.
        SettingsSheet(title = title, onDismiss = onDismiss) { close ->
            options.forEach { value ->
                RadioRow(selected = value == current, onClick = { close { onSelect(value) } }) {
                    Text(label(value), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        return
    }
    // Options with samples are not decided when chosen; compare samples, then [Done] decides.
    // The undecided choice is saved with rememberSaveable as the option's index (to survive configuration changes; the option type may not be saveable in a Bundle).
    var pendingIndex by rememberSaveable { mutableIntStateOf(options.indexOf(current)) }
    val pending = options.getOrElse(pendingIndex) { current }
    var sampleOpen by rememberSaveable { mutableStateOf(false) }
    SettingsSheet(
        title = title,
        onDismiss = onDismiss,
        // One (i) right next to the title "Device" (so it reads as explaining the title). While open, it shows the
        // selected option's sample.
        titleAction = {
            InfoButton(
                contentDescription = stringResource(R.string.device_sample_help),
                open = sampleOpen,
                onClick = { sampleOpen = !sampleOpen },
            )
        },
    ) { close ->
        // The sample area grows and shrinks (the sheet is anchored at the bottom and grows upward). If the area switched
        // abruptly on show/hide, the sheet would look like it reappeared.
        val size = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
        val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        AnimatedVisibility(
            visible = sampleOpen,
            enter = expandVertically(size) + fadeIn(fade),
            exit = shrinkVertically(size) + fadeOut(fade),
        ) {
            Column {
                Text(
                    label(pending),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                )
                // The frame height is fixed, and reselecting rewrites only the content (so the frame does not grow and
                // shrink and jolt the options). Long samples scroll inside the frame.
                // Rebuilt on each reselection (with the time then). The values are made up, so copying identifies no one.
                val sample = remember(pending) { help(pending) }
                CodeBlock(
                    text = sample,
                    copy = rememberCodeCopy(label(pending), sample, sensitive = false),
                    height = SampleHeight,
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        // Ones without headings first, then the rest by heading. Heading order is the order of first appearance among the options.
        val titles = options.map { heading?.invoke(it) }
        val groups = options.indices.groupBy({ titles[it] }, { options[it] }).entries.sortedBy { it.key != null }
        groups.forEach { (title, members) ->
            val allLocked = locked != null && members.all(locked.test)
            if (title != null) {
                SectionLabel(
                    if (allLocked) stringResource(R.string.heading_with_badge, title, locked.badge) else title,
                    inset = 0.dp,
                    top = ContinueGap,
                )
            }
            members.forEach { value ->
                RadioRow(
                    selected = value == pending,
                    onClick = { pendingIndex = options.indexOf(value) },
                    // If added to the heading, not repeated on the rows.
                    trailing = locked?.takeIf { !allLocked && it.test(value) }?.let { locked ->
                        {
                            Text(
                                locked.badge,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    supporting = supporting?.invoke(value),
                ) {
                    Text(label(value), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Spacer(Modifier.height(ContinueGap))
        // The sheet's main action, so filled. If unchanged, deciding closes without changing anything. If an unusable one
        // is chosen, it closes without deciding and shows the unlock prompt.
        Button(
            onClick = {
                close {
                    when {
                        locked?.test?.invoke(pending) == true -> { onDismiss(); locked.onChosen(pending) }
                        pending != current -> onSelect(pending)
                        else -> onDismiss()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.action_decide)) }
    }
}

/** The height of the sample frame in the sheet. Unchanged when switching devices. */
private val SampleHeight = 240.dp
