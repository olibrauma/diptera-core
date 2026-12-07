package com.olibrauma.dipteracore.engine.problem

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Progress of loading or editing. Used to control dialogs. */
sealed class EditState {
    data object Idle : EditState()

    /** Not reachable, so the read was not sent ([com.olibrauma.dipteracore.engine.decision.Link.DOWN]). Not a failure. */
    data object Offline : EditState()
    data object Running : EditState()
    data object Success : EditState()
    data class Failure(val problem: Problem) : EditState()
}

/**
 * The fixed steps of an edit. **Does not overlap while one is running.**
 *
 * Sets [EditState.Running] immediately, then turns the result of [work] into a state with [stateOf] and writes
 * it. [then] runs after the state is written (cleanup that should not hold up the result, such as reconnecting
 * or reloading).
 *
 * **Never left at [EditState.Running].** If [work] throws, it becomes a [Problem.Unexpected] failure; if
 * cancelled, it returns to [EditState.Idle]. If it stayed, every later edit would be ignored.
 */
fun <R> MutableStateFlow<EditState>.launchEdit(
    scope: CoroutineScope,
    work: suspend () -> R,
    stateOf: (R) -> EditState,
    then: suspend (R) -> Unit = {},
) {
    if (value is EditState.Running) return
    value = EditState.Running
    scope.launch {
        val result = try {
            work()
        } catch (e: CancellationException) {
            value = EditState.Idle
            throw e
        } catch (e: Exception) {
            Log.w("EditState", "Edit failed", e)
            value = EditState.Failure(Problem.Unexpected)
            return@launch
        }
        value = stateOf(result)
        then(result)
    }
}
