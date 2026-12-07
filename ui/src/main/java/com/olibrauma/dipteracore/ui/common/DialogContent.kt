package com.olibrauma.dipteracore.ui.common

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.ui.R
import kotlinx.coroutines.launch

/*
 * When to use a dialog or a bottom sheet.
 * - Dialog ([SettingsDialog]): writes to Soracom, things that cannot be undone, and things to confirm before
 *   proceeding. Nothing happens until the confirm button is pressed. Input help and errors are shown inside the field.
 * - Sheet ([SettingsSheet]): choices decided immediately on the device, and content to read.
 */

/**
 * The dialog frame. Only two buttons: the main action on the right and Cancel on the left.
 *
 * Passing [edit] makes the frame handle the write: disable input, show a progress indicator on the main button, show
 * failure below the content, and close on success ([onSuccess]).
 *
 * @param destructive Makes the main button red. **Only for actions this device alone cannot undo** (terminate, change
 *   or leave the group, regenerate keys, unregister a vSIM). No warning icon is shown for any action. Weight is shown by
 *   red and the text.
 * @param cancelable Whether to place the cancel button. Not placed for dialogs that only inform and have nothing to cancel.
 * @param problems Fields missing now ([FormCheck]). **The confirm button is not grayed out.** If pressed while
 *   missing, [check] marks the fields and moves to the first one.
 */
@Composable
internal fun SettingsDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    edit: EditStateHolder? = null,
    onSuccess: () -> Unit = onDismiss,
    check: FormCheck = rememberFormCheck(),
    problems: List<String> = emptyList(),
    destructive: Boolean = false,
    cancelable: Boolean = true,
    /** The cancel button's text. Defaults to "Cancel". "Close" if it only informs and closes. */
    dismissLabel: String? = null,
    content: @Composable ColumnScope.(running: Boolean) -> Unit,
) {
    val session = editSession(edit, onDismiss, onSuccess)
    val running = session.running
    val dismiss = session.dismiss

    AlertDialog(
        onDismissRequest = { if (!running) dismiss() },
        // If the title changes while open (the situation shown changed, for example), cross-fade instead of switching abruptly.
        title = {
            val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            AnimatedContent(title, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "dialogTitle") {
                Text(it)
            }
        },
        text = {
            // The snackbar's small window is placed outside the spaced column. Even at size 0, as a child of the column
            // it gets spacing, and the dialog's height and position would shift each time a message comes and goes.
            Box {
                Column(verticalArrangement = Arrangement.spacedBy(ContinueGap)) {
                    content(running)
                }
                session.Messages()
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (check.pass(problems)) onConfirm() },
                enabled = !running,
                colors = if (destructive) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) { DialogButtonContent(confirmLabel, running) }
        },
        dismissButton = if (cancelable) {
            {
                TextButton(onClick = dismiss, enabled = !running) {
                    Text(dismissLabel ?: stringResource(R.string.action_cancel))
                }
            }
        } else {
            null
        },
    )
}

/**
 * The sheet frame. The content always scrolls. To choose and close, use the `close` passed to the content. Processing
 * runs after the sheet is fully down, so the sheet slides away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSheet(
    title: String,
    onDismiss: () -> Unit,
    /** An action placed right next to the title (an (i) that explains the title, for example). Being adjacent makes clear what it is about. */
    titleAction: (@Composable () -> Unit)? = null,
    /**
     * A frame below the content that fits the remaining height (response code, for example). If longer than what remains
     * after the content and [footer], it scrolls inside the frame (the frame gets only a maximum height). The caller owns
     * the spacing above.
     */
    flexible: (@Composable () -> Unit)? = null,
    /** Actions fixed to the bottom of the sheet ([Close] and so on). Not hidden even with long content. The caller owns the spacing above. */
    footer: (@Composable (close: (after: () -> Unit) -> Unit) -> Unit)? = null,
    content: @Composable ColumnScope.(close: (after: () -> Unit) -> Unit) -> Unit,
) {
    // The half-expanded stop is not used. It appears when the content exceeds half the screen, so when the height
    // changes (opening a sample, for example) the sheet's stop changes and it can settle where the lower options are cut off.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val close: (() -> Unit) -> Unit = { after ->
        scope.launch { sheetState.hide() }.invokeOnCompletion { after() }
    }
    val top: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                titleAction?.invoke()
            }
            Spacer(Modifier.height(SheetTitleGap))
            content(close)
            // Once fully down, return messages to the root without waiting for the window to disappear (returning after
            // would make them vanish meanwhile). While sliding down, the root's position is still behind the sheet.
            ModalMessages(
                leaving = sheetState.currentValue == SheetValue.Hidden && sheetState.targetValue == SheetValue.Hidden,
            )
        }
    }

    val flex: @Composable () -> Unit = { flexible?.invoke() }
    val foot: @Composable () -> Unit = { footer?.invoke(close) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // Measure the bottom actions first, then pass the remaining height to the content and then the remaining frame.
        Layout(
            contents = listOf(top, flex, foot),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SheetPadding)
                .padding(bottom = SheetPadding),
        ) { (topParts, flexParts, footParts), constraints ->
            val loose = constraints.copy(minHeight = 0)
            fun Constraints.upTo(height: Int) = copy(maxHeight = height.coerceAtLeast(0))
            val foot = footParts.map { it.measure(loose) }
            val footHeight = foot.sumOf { it.height }
            val head = topParts.map { it.measure(loose.upTo(constraints.maxHeight - footHeight)) }
            val headHeight = head.sumOf { it.height }
            val flex = flexParts.map { it.measure(loose.upTo(constraints.maxHeight - footHeight - headHeight)) }
            val all = head + flex + foot
            layout(constraints.maxWidth, all.sumOf { it.height }) {
                var y = 0
                all.forEach {
                    it.placeRelative(0, y)
                    y += it.height
                }
            }
        }
    }
}

private val SheetPadding = 24.dp
private val SheetTitleGap = 8.dp

/**
 * Rewrites a one-line value. A description ([supportingText]), if any, is shown inside the field.
 *
 * @param wrapValue Wraps a long value (a 44-character key, for example) to show it all. No line breaks go into the value.
 */
@Composable
internal fun TextEditDialog(
    title: String,
    label: String,
    initialValue: String,
    edit: EditStateHolder,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
    supportingText: String? = null,
    confirmLabel: String = stringResource(R.string.action_save),
    wrapValue: Boolean = false,
    destructive: Boolean = false,
) {
    var text by rememberSaveable { mutableStateOf(initialValue) }
    val check = rememberFormCheck()
    val problems = if (text.isBlank()) listOf(TextField) else emptyList()

    SettingsDialog(
        title = title,
        confirmLabel = confirmLabel,
        // If unchanged, close without writing (do not leave the press with no response).
        onConfirm = { if (text.trim() == initialValue) onDismiss() else onSubmit(text.trim()) },
        onDismiss = onDismiss,
        edit = edit,
        check = check,
        problems = problems,
        destructive = destructive,
    ) { running ->
        val error = check.error(TextField, problems)
        OutlinedTextField(
            value = text,
            onValueChange = { text = if (wrapValue) it.replace("\n", "") else it },
            label = { Text(label) },
            isError = error,
            supportingText = missingText(error) ?: supportingText?.let { { Text(it) } },
            singleLine = !wrapValue,
            textStyle = if (wrapValue) {
                LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace)
            } else {
                LocalTextStyle.current
            },
            enabled = !running,
            modifier = Modifier.fillMaxWidth().focusOn(check, TextField),
        )
    }
}

/** The key of [TextEditDialog]'s field ([FormCheck]). */
private const val TextField = "text"

/**
 * How serious a confirmation is. **Decided by what undoing it takes.** The confirmation title is only this name, and
 * what happens is shown in one sentence in the body. From Caution up, the confirm button is red (this device alone may
 * not be able to undo it).
 */
enum class Severity(@param:StringRes val title: Int) {
    /** This device alone can undo it. */
    CONFIRM(R.string.severity_confirm),

    /** Undoing it may need the console. */
    CAUTION(R.string.severity_caution),

    /** Undoing it always needs the console. */
    WARNING(R.string.severity_warning),

    /** Even the console cannot undo it. */
    DANGER(R.string.severity_danger),
    ;

    /** Whether the confirm button is red. */
    val destructive: Boolean get() = this != CONFIRM
}

/**
 * How serious an action confirmed before running is ([severity], which becomes the confirmation title) and what
 * happens ([message], one sentence). Each action's values are decided in one place ([com.olibrauma.dipteracore.ui.settings.SimRisks]).
 */
data class ActionRisk(val severity: Severity, @param:StringRes val message: Int) {
    /** Whether the page's action button and the confirm button are red ([Severity.destructive]). */
    val destructive: Boolean get() = severity.destructive
}

/** A dialog that shows how serious it is and what happens ([risk]) before confirming. [messageArgs] are values inserted into the text. */
@Composable
internal fun ConfirmDialog(
    risk: ActionRisk,
    messageArgs: List<Any> = emptyList(),
    confirmLabel: String,
    /** If confirming writes, pass the write's progress. The frame handles the write. */
    edit: EditStateHolder?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    /** On success. By default it just closes. */
    onSuccess: () -> Unit = onDismiss,
) {
    SettingsDialog(
        title = stringResource(risk.severity.title),
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        edit = edit,
        onSuccess = onSuccess,
        destructive = risk.destructive,
    ) {
        Text(stringResource(risk.message, *messageArgs.toTypedArray()))
    }
}

/**
 * A dialog that tells the situation and offers one action in response. Used from edition screens.
 * Its frame is [SettingsDialog], so snackbars appear above the dialog. [onConfirm] does not close it either; the caller
 * closes it.
 */
@Composable
fun NoticeDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsDialog(
        title = title,
        confirmLabel = confirmLabel,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        dismissLabel = dismissLabel,
    ) { content() }
}

/**
 * Confirmation of an action without writing ([ConfirmDialog]). Used from the unlock prompt (`settings.UnlockSheet`) and
 * edition screens. [onConfirm] does not close it either; the caller closes it.
 */
@Composable
fun ConfirmActionDialog(risk: ActionRisk, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(risk = risk, confirmLabel = confirmLabel, edit = null, onConfirm = onConfirm, onDismiss = onDismiss)
}

/**
 * On success, closes the dialog and resets the state. Looks only at successes that arrived after opening, so that a
 * success left by a write not made through a dialog does not close it the moment it opens.
 */
@Composable
internal fun CloseOnSuccess(
    editState: EditState,
    edit: EditStateHolder,
    onDismiss: () -> Unit,
) {
    // A Success present when opened is left over from before. Not counted as success until some other state comes in between.
    var armed by remember { mutableStateOf(editState !is EditState.Success) }

    LaunchedEffect(editState) {
        if (editState !is EditState.Success) {
            armed = true
        } else if (armed) {
            edit.resetEditState()
            onDismiss()
        }
    }
}

@Composable
internal fun DialogButtonContent(label: String, running: Boolean) {
    // A spinner the size of the button's icon (18dp). Not shown for writes that finish quickly.
    if (running) {
        // The gap between icon and text (8dp) is also only added when the spinner appears.
        Spinner(Modifier.padding(end = 8.dp), size = SmallIconSize)
    }
    Text(label)
}


/**
 * How a dialog behaves during a write. Dialogs that cannot use [SettingsDialog], like Material's pickers, use this too.
 * It does not close while running. Closing clears the previous result. It closes on success.
 */
internal class EditSession(val state: EditState?, val dismiss: () -> Unit) {
    val running: Boolean get() = state is EditState.Running

    /**
     * Placed inside the dialog. Shows snackbars above the dialog ([ModalMessages]), and if the write fails, shows it in a
     * snackbar (a failure is a one-time event; pressing confirm again retries).
     */
    @Composable
    fun Messages() {
        ModalMessages()
        NoticeOnce(happened = state is EditState.Failure, text = state?.failureText())
    }
}

/** A dialog that does not write when [edit] is null. It just closes. */
@Composable
internal fun editSession(
    edit: EditStateHolder?,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit = onDismiss,
): EditSession {
    val state = edit?.editState?.collectAsStateWithLifecycle()?.value
    if (edit != null && state != null) CloseOnSuccess(state, edit, onSuccess)
    return EditSession(state) {
        edit?.resetEditState()
        onDismiss()
    }
}
