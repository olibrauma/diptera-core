package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.common.rememberFormCheck
import com.olibrauma.dipteracore.ui.common.focusOn
import com.olibrauma.dipteracore.ui.common.FieldError

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.metadata.ExpiryAction
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.pageEmpty
import com.olibrauma.dipteracore.ui.common.isWindowHeightCompact
import com.olibrauma.dipteracore.ui.common.ConfirmDialog
import com.olibrauma.dipteracore.ui.common.Hint
import com.olibrauma.dipteracore.ui.common.rememberNotice
import com.olibrauma.dipteracore.ui.common.RadioRow
import com.olibrauma.dipteracore.ui.common.SettingsDialog
import com.olibrauma.dipteracore.ui.common.editSession
import com.olibrauma.dipteracore.ui.common.emptyValue
import com.olibrauma.dipteracore.ui.common.ifConfirmed
import com.olibrauma.dipteracore.ui.common.isFirstRead
import com.olibrauma.dipteracore.ui.common.rememberDateFormat
import com.olibrauma.dipteracore.ui.common.rememberDisplayLocale
import com.olibrauma.dipteracore.ui.viewmodel.SimViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Date

/**
 * The screen gathering ways to end a SIM. Three sections, from the top: termination protection, expiry, and
 * termination. Termination is not shown until protection is off (also a constraint on Soracom's side).
 */
@Composable
fun TerminateScreen(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onBack: () -> Unit) {
    val stored by viewModel.simInfo.collectAsStateWithLifecycle()
    val reach by viewModel.reach.collectAsStateWithLifecycle()
    val loadState by viewModel.simInfoState.collectAsStateWithLifecycle()
    // All of these can change on Soracom's side. Not shown if they could not be confirmed.
    val info = stored.ifConfirmed(loadState)
    val editState by viewModel.editState.collectAsStateWithLifecycle()
    val loading = loadState is EditState.Running
    val firstRead = loadState.isFirstRead(stored)
    val showBlockedNotice = rememberNotice(stringResource(R.string.warn_protection_blocked_by_terminate))
    val guard = rememberWriteGuard(viewModel)
    val write = rememberDirectWrite(viewModel)

    var editingDate by rememberSaveable { mutableStateOf(false) }
    var editingTime by rememberSaveable { mutableStateOf(false) }
    var pickedDateUtc by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingAction by rememberSaveable { mutableStateOf(false) }
    var terminating by rememberSaveable { mutableStateOf(false) }

    // While unread, assume the safe side (protection on).
    val unprotected = info?.terminationEnabled == true
    // If the expiry action is still terminate, protection cannot be turned on (SEM0071; conversely, scheduling
    // termination while protected gives SEM0041). Rather than sending and being refused, the reason is returned in a
    // toast when pressed.
    val terminateScheduled = info?.expiryAction == ExpiryAction.TERMINATE.value
    val hasExpiry = info?.expiryTimeMillis != null


    SettingsPage(
        title = stringResource(R.string.catalog_terminate_title),
        onBack = onBack,
        onReachChange = { if (info == null) viewModel.loadSimInfo() },
        onRefresh = { viewModel.loadSimInfo() },
        isLoading = loading,
        empty = pageEmpty(reach, SettingsCatalog.subscriber.icon, loadState),
        pinned = { frame ->
            MainSwitchBar(
                title = stringResource(R.string.term_termination_protection),
                checked = !unprotected,
                enabled = info != null,
                onCheckedChange = { protect ->
                    guard.run {
                        when {
                            protect && terminateScheduled -> showBlockedNotice()
                            protect -> write { viewModel.setTerminationProtection(true) }
                            // Turning it back on restores it, so it is turned off right away without confirming.
                            else -> write { viewModel.setTerminationProtection(false) }
                        }
                    }
                },
                modifier = frame,
            )
        },
    ) {
        stage(0) {
            // Read failures are shown by the empty state ([com.olibrauma.dipteracore.ui.common.pageEmpty]). Switch write
            // failures are shown by the snackbar, and failures inside a dialog by the dialog.
            // Expiry can be changed regardless of protection. Requiring protection off to fix the expiry is backwards.
            section {
                switch(
                    title = stringResource(R.string.terminate_expiry),
                    checked = hasExpiry,
                    enabled = info != null,
                    onCheckedChange = { on ->
                        guard.run {
                            // Do not make the user choose something the moment it is turned on. Set the default and let them fix it in the row below.
                            write {
                                if (on) {
                                    viewModel.updateExpiry(defaultExpiryMillis(), ExpiryAction.DO_NOTHING)
                                } else {
                                    viewModel.clearExpiryTime()
                                }
                            }
                        }
                    },
                )
                value(
                    title = stringResource(R.string.terminate_date),
                    value = info?.expiryTimeMillis?.takeIf { hasExpiry }?.let { formatDate(it) },
                    loading = firstRead,
                    onEdit = guard { editingDate = true }.takeIf { hasExpiry },
                )
                value(
                    title = stringResource(R.string.terminate_time),
                    value = info?.expiryTimeMillis?.takeIf { hasExpiry }?.let { formatTime(it) },
                    loading = firstRead,
                    onEdit = guard { editingTime = true }.takeIf { hasExpiry },
                )
                value(
                    title = stringResource(R.string.terminate_expiry_action),
                    value = if (hasExpiry) expiryActionLabel(info.expiryAction) else emptyValue,
                    loading = firstRead,
                    onEdit = guard { editingAction = true }.takeIf { hasExpiry },
                )
            }
        }
        if (unprotected) {
            stage(1) {
                button(
                    label = stringResource(R.string.terminate_sim_title),
                    onClick = guard { terminating = true },
                    destructive = SimRisks.Terminate.destructive,
                )
            }
        }
    }

    // Choose date then time, and send only once at the end. Sending when the date is fixed would briefly set an expiry of
    // "new date × old time", and if the action is terminate, that moment would take effect.
    if (editingDate) {
        ExpiryDateDialog(
            currentMillis = info?.expiryTimeMillis,
            onPicked = { utcDate ->
                pickedDateUtc = utcDate
                editingDate = false
                editingTime = true
            },
            onDismiss = {
                editingDate = false
                pickedDateUtc = null
            },
        )
    }
    if (editingTime) {
        ExpiryTimeDialog(
            currentMillis = info?.expiryTimeMillis,
            dateUtcMillis = pickedDateUtc,
            currentAction = info?.expiryAction,
            viewModel = viewModel,
            onDismiss = {
                editingTime = false
                pickedDateUtc = null
            },
        )
    }
    if (editingAction) {
        ExpiryActionDialog(
            currentMillis = info?.expiryTimeMillis,
            currentAction = info?.expiryAction,
            terminateAllowed = unprotected,
            viewModel = viewModel,
            onDismiss = { editingAction = false },
        )
    }
    if (terminating) {
        TerminateDialog(viewModel = viewModel, onDismiss = { terminating = false })
    }
}

// Everything is shown in the device's time zone. Format and locale come from the screen's language.
@Composable
private fun formatDate(millis: Long): String =
    rememberDateFormat(R.string.date_format, rememberDisplayLocale()).format(Date(millis))

@Composable
private fun formatTime(millis: Long): String =
    rememberDateFormat(R.string.expiry_time_format, rememberDisplayLocale()).format(Date(millis))

/** The default when an expiry is set: the same time 28 days later. Seconds, which cannot be chosen, are dropped. */
private fun defaultExpiryMillis(): Long =
    ZonedDateTime.now().plusDays(DEFAULT_EXPIRY_DAYS).truncatedTo(ChronoUnit.MINUTES).toInstant().toEpochMilli()

private const val DEFAULT_EXPIRY_DAYS = 28L

/** The date and time in the device's time zone. Used as the dialog's initial value. */
private fun localDateTimeOf(millis: Long): ZonedDateTime =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

@Composable
private fun expiryActionLabel(raw: String?): String = when (raw) {
    "doNothing" -> stringResource(R.string.expiry_action_do_nothing)
    "terminate" -> stringResource(R.string.catalog_terminate_title)
    // Cannot be chosen here, but a value set in the console is shown as is.
    "deleteSession" -> stringResource(R.string.expiry_action_delete_session)
    "deactivate" -> stringResource(R.string.expiry_action_deactivate)
    "suspend" -> stringResource(R.string.expiry_action_suspend)
    null -> stringResource(R.string.terminate_unset)
    else -> raw
}

/**
 * Chooses the date. Nothing is sent here; the chosen day is passed to the time dialog. DatePicker returns 00:00 UTC of
 * the chosen day, so only year, month and day are taken and recombined with the time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpiryDateDialog(
    currentMillis: Long?,
    onPicked: (utcDateMillis: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val local = remember(currentMillis) { localDateTimeOf(currentMillis ?: defaultExpiryMillis()) }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = utcMidnightOf(local.toLocalDate()),
        selectableDates = FromTodayOn,
    )
    // When the window height is compact, the calendar view does not fit in the dialog and the date row overlaps the buttons.
    // Per Material's guidance, use input mode (DisplayMode.Input) and hide the mode toggle button.
    val compactHeight = isWindowHeightCompact()
    LaunchedEffect(compactHeight) { if (compactHeight) state.displayMode = DisplayMode.Input }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let(onPicked) },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.action_next)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(state = state, showModeToggle = !compactHeight)
    }
}

/** Past days cannot be chosen. */
@OptIn(ExperimentalMaterial3Api::class)
private val FromTodayOn = object : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long): Boolean =
        utcTimeMillis >= utcMidnightOf(LocalDate.now())

    override fun isSelectableYear(year: Int): Boolean = year >= LocalDate.now().year
}

/**
 * Chooses the time and sends here for the first time. [dateUtcMillis] is the day when coming from the date dialog, or
 * null when opened directly from the time row (the current date is used).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpiryTimeDialog(
    currentMillis: Long?,
    dateUtcMillis: Long?,
    currentAction: String?,
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onDismiss: () -> Unit,
) {
    val session = editSession(viewModel, onDismiss)
    val running = session.running
    val local = remember(currentMillis) { localDateTimeOf(currentMillis ?: defaultExpiryMillis()) }
    val date = dateUtcMillis ?: utcMidnightOf(local.toLocalDate())
    val state = rememberTimePickerState(
        initialHour = local.hour,
        initialMinute = local.minute,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    // The display mode is a value class without a Saver, so whether it is input mode is saved as a Boolean.
    var inputMode by rememberSaveable { mutableStateOf(false) }
    val mode = if (inputMode) TimePickerDisplayMode.Input else TimePickerDisplayMode.Picker

    TimePickerDialog(
        onDismissRequest = { if (!running) session.dismiss() },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.updateExpiry(
                        toEpochMillis(date, state.hour, state.minute),
                        ExpiryAction.entries.firstOrNull { it.value == currentAction },
                    )
                },
                enabled = !running,
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = session.dismiss, enabled = !running) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        title = { TimePickerDialogDefaults.Title(displayMode = mode) },
        modeToggleButton = {
            TimePickerDialogDefaults.DisplayModeToggle(
                onDisplayModeChange = { inputMode = !inputMode },
                displayMode = mode,
            )
        },
    ) {
        if (mode == TimePickerDisplayMode.Input) TimeInput(state = state) else TimePicker(state = state)
        // Which day the time is for is known only here. The time zone is added too.
        Hint(
            stringResource(
                R.string.expiry_date_with_zone,
                formatDate(toEpochMillis(date, state.hour, state.minute)),
                ZoneId.systemDefault().id,
            ),
        )
        session.Messages()
    }
}

/**
 * The action on expiry. Only "Do nothing" and "Terminate" mean anything for a vSIM. The API only accepts it together
 * with the date and time, so the current date and time are sent again as is.
 */
@Composable
private fun ExpiryActionDialog(
    currentMillis: Long?,
    currentAction: String?,
    terminateAllowed: Boolean,
    viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory),
    onDismiss: () -> Unit,
) {
    var selected by remember {
        mutableStateOf(SELECTABLE_ACTIONS.firstOrNull { it.value == currentAction })
    }
    val check = rememberFormCheck()
    // Nothing chosen, or terminate chosen while protection is on (when it was already terminate).
    val problems = if (selected == null || (selected == ExpiryAction.TERMINATE && !terminateAllowed)) {
        listOf(ActionField)
    } else {
        emptyList()
    }
    SettingsDialog(
        title = stringResource(R.string.terminate_expiry_action),
        confirmLabel = stringResource(R.string.title_settings),
        // It opens only when there is an expiry ([currentMillis] is never null).
        onConfirm = { currentMillis?.let { viewModel.updateExpiry(it, selected) } },
        onDismiss = onDismiss,
        edit = viewModel,
        check = check,
        problems = problems,
    ) { running ->
        Column(Modifier.fillMaxWidth().focusOn(check, ActionField)) {
            SELECTABLE_ACTIONS.forEach { action ->
                val destructive = action == ExpiryAction.TERMINATE
                // Terminate cannot be chosen while protected. It would be refused the moment the expiry comes.
                val allowed = !destructive || terminateAllowed
                RadioRow(
                    selected = selected == action,
                    onClick = { selected = action },
                    enabled = allowed && !running,
                    padding = 4.dp,
                ) {
                    Column {
                        Text(
                            expiryActionLabel(action.value),
                            style = MaterialTheme.typography.bodyLarge,
                            color = when {
                                !allowed -> MaterialTheme.colorScheme.onSurfaceVariant
                                destructive -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                        if (!allowed) Hint(stringResource(R.string.terminate_needs_unprotect))
                    }
                }
            }
            if (check.error(ActionField, problems)) {
                FieldError(
                    stringResource(if (selected == null) R.string.choice_missing else R.string.terminate_needs_unprotect),
                )
            }
        }
        if (selected == ExpiryAction.TERMINATE) {
            Hint(
                currentMillis?.let {
                    stringResource(R.string.terminate_scheduled_at, formatDate(it), formatTime(it))
                } ?: stringResource(R.string.terminate_scheduled_on_expiry),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The key of [ExpiryActionDialog]'s choices ([com.olibrauma.dipteracore.ui.common.FormCheck]). */
private const val ActionField = "action"

private val SELECTABLE_ACTIONS = listOf(ExpiryAction.DO_NOTHING, ExpiryAction.TERMINATE)

/** Converts to the form DatePicker takes (00:00 UTC of the chosen day). */
private fun utcMidnightOf(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** Combines the date (00:00 UTC) and time into one UNIX time in the device's time zone ([zone]). */
internal fun toEpochMillis(
    dateUtcMillis: Long,
    hour: Int,
    minute: Int,
    zone: ZoneId = ZoneId.systemDefault(),
): Long = Instant.ofEpochMilli(dateUtcMillis).atZone(ZoneOffset.UTC).toLocalDate()
    .atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

/** Termination confirmation. The only operation even the console cannot undo, so "Danger". Runs right after confirming. */
@Composable
private fun TerminateDialog(viewModel: SimViewModel = viewModel(factory = SimViewModel.Factory), onDismiss: () -> Unit) = ConfirmDialog(
    risk = SimRisks.Terminate,
    confirmLabel = stringResource(R.string.terminate_confirm),
    edit = viewModel,
    onConfirm = { viewModel.terminateSubscriber() },
    onDismiss = onDismiss,
)
