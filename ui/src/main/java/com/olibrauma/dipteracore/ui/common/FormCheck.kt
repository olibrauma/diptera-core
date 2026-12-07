package com.olibrauma.dipteracore.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.R

/**
 * Input validation when confirm is pressed. **The confirm button is never grayed out into silence; it can always be
 * pressed.** If pressed with something missing, the missing fields are marked and input moves to the first one.
 *
 * Nothing is red before pressing (red from the moment it opens looks accusing). After pressing, missing fields stay
 * red until filled (each clears as it is filled). Fields are named by string keys (`"key"`, `"row:0:name"` and so on).
 */
@Stable
internal class FormCheck {
    private var shown by mutableStateOf(false)

    /** The first field missing when pressed. Each time [tick] advances, input moves there. */
    internal var focus by mutableStateOf<String?>(null)
        private set
    internal var tick by mutableIntStateOf(0)
        private set

    /** Whether [key]'s input field shows an error (`isError`). [problems] are the items missing now. */
    fun error(key: String, problems: Collection<String>): Boolean = shown && key in problems

    /** When confirm is pressed. If something is missing, shows errors, moves focus to the first field, and returns false (does not confirm). */
    fun pass(problems: List<String>): Boolean {
        if (problems.isEmpty()) return true
        shown = true
        focus = problems.first()
        tick++
        return false
    }
}

/** A [FormCheck] for a screen. Recreated when [keys] change (another action was opened, for example). */
@Composable
internal fun rememberFormCheck(vararg keys: Any?): FormCheck = remember(*keys) { FormCheck() }

/** If [key]'s field was the first missing when pressed, input moves there on each press (the sheet scrolls too). */
@Composable
internal fun Modifier.focusOn(check: FormCheck, key: String): Modifier {
    if (check.focus != key) return this
    val requester = remember { FocusRequester() }
    LaunchedEffect(check.tick) { if (check.tick > 0) requester.requestFocus() }
    return focusRequester(requester)
}

/** The line below a missing field (in the form passed to the input field's `supportingText`). Null when no error is shown. */
@Composable
internal fun missingText(error: Boolean): (@Composable () -> Unit)? =
    if (error) ({ Text(stringResource(R.string.field_missing)) }) else null

/**
 * The line shown below things that are not input fields (choices, checkboxes, lists that add rows) when something is
 * missing. The same type and color as an input field's `supportingText`.
 */
@Composable
internal fun FieldError(text: String = stringResource(R.string.field_missing)) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}
