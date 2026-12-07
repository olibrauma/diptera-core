package com.olibrauma.dipteracore.ui.common

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.olibrauma.dipteracore.ui.navigation.Route
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Shows messages that need to be shown only once, in a snackbar. **One per app.** The host (`SnackbarHost`) is outside
 * the screens, at the app's root, so it appears in the same place from any screen. While a dialog or sheet is open, it
 * is shown above it ([ModalMessages]). **It appears the same wherever something was pressed.**
 *
 * What feedback to give is decided by meaning, not by where it was pressed (the table in `Metrics.kt`). This shows only
 * one-time events: why something did not run because a precondition was missing, that it ran but failed, and that it
 * finished (copied). Ongoing states (cannot read, not connected) stay on screen.
 *
 * So that it is not lost on navigation **or when the Activity is recreated by a configuration change (rotation, for
 * example)**, it is shown in a [scope] that outlives the Activity (the ViewModel's `viewModelScope`, [MessagesModel]).
 * When a new message comes, the current one closes immediately (showing an old result later is meaningless).
 *
 * With [actionLabel], a close button is added and the display duration becomes Material's long duration (time to read
 * and press). Both disappear over time.
 *
 * **The action runs with the [MessageTarget] current when pressed as its receiver.** Even if the Activity is recreated
 * after showing, it uses the recreated Activity and NavController. So action lambdas must not capture the Activity,
 * NavController or Context from when it was shown.
 *
 * **The display time is counted here.** If the host (`SnackbarHost`) counted it, the count would restart every time
 * the host changed as sheets open and close, extending the display time. It is passed to the host as "indefinite", and
 * dismissed here once Material's short duration (extended by accessibility settings) has passed since it began showing.
 */
class Messages(val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(text: String, actionLabel: String? = null, onAction: MessageTarget.() -> Unit = {}) {
        val visuals = Notice(text, actionLabel)
        scope.launch {
            host.currentSnackbarData?.dismiss()
            coroutineScope {
                val timer = launch { dismissAfterTimeout(visuals) }
                val result = host.showSnackbar(visuals)
                timer.cancel()
                if (result == SnackbarResult.ActionPerformed) target?.onAction()
            }
        }
    }

    /** Dismisses [visuals] once the set duration has passed since it began showing. Does nothing if already dismissed. */
    private suspend fun dismissAfterTimeout(visuals: SnackbarVisuals) {
        val data = snapshotFlow { host.currentSnackbarData }.first { it?.visuals === visuals }
        val withAction = visuals.actionLabel != null
        val base = if (withAction) LongMillis else ShortMillis
        val millis = accessibility?.calculateRecommendedTimeoutMillis(
            base,
            containsIcons = true,
            containsText = true,
            containsControls = withAction,
        ) ?: base
        delay(millis)
        data?.dismiss()
    }

    /** Where press actions run. The current Activity's root sets it. */
    internal var target: MessageTarget? = null

    /** To read accessibility settings (show messages longer). The root sets it. */
    internal var accessibility: AccessibilityManager? = null

    /** The message on screen now. To carry it over without showing it again when the host changes. */
    internal var displayed: SnackbarData? = null

    /** The number of open dialogs and sheets. While nonzero, the root host is lowered (not shown twice). */
    internal var modals by mutableIntStateOf(0)

    /** The space below the root host (the gesture bar). It cannot be measured from inside a dialog, so the root sets it. */
    internal var bottomInset by mutableStateOf(0.dp)
}

/**
 * The receiver of snackbar actions. Holds the Activity and navigation **current when the action is pressed.**
 * [activity] is the current Activity; [open] navigates to a [Route] with the current NavController.
 */
class MessageTarget internal constructor(
    val activity: Activity,
    internal val open: (Route) -> Unit,
) {
    /** Opens this app's settings (Android's "App info"). Where permissions are fixed. */
    fun openAppSettings() {
        activity.startActivity(appSettingsIntent(activity))
    }
}

/** The ViewModel holding [Messages]. A recreated Activity uses the same instance. */
internal class MessagesModel : ViewModel() {
    val messages = Messages(SnackbarHostState(), viewModelScope)
}

/** A message's content. Created new each time to tell shown ones apart. */
private class Notice(override val message: String, override val actionLabel: String?) : SnackbarVisuals {
    override val withDismissAction: Boolean get() = actionLabel != null
    override val duration: SnackbarDuration get() = SnackbarDuration.Indefinite
}

/** Material's short snackbar duration (SnackbarDuration.Short). */
private const val ShortMillis = 4_000L

/** Material's long snackbar duration (SnackbarDuration.Long). For ones with an action. */
private const val LongMillis = 10_000L

val LocalMessages = staticCompositionLocalOf<Messages> {
    error("Messages is provided by DipteraActivity")
}

/** Whether the root host may show (no dialog or sheet is open). */
internal val Messages.rootShown: Boolean get() = modals == 0

/**
 * The message host. Both the root and [ModalMessages] use it. **A message shown in another host is placed as is
 * without showing it again** (the appear animation is not repeated). New messages are shown by `SnackbarHost` as usual.
 */
@Composable
internal fun MessageSlot(modifier: Modifier = Modifier) {
    val messages = LocalMessages.current
    val current = messages.host.currentSnackbarData
    // The message already showing when the host was created.
    val inherited = remember { messages.displayed?.takeIf { it === current } }
    SideEffect { if (current != null) messages.displayed = current }
    if (inherited != null) {
        AnimatedVisibility(
            visible = current === inherited,
            modifier = modifier,
            enter = EnterTransition.None,
            exit = fadeOut(tween(SnackbarExitMillis.toInt() / 2)),
        ) { Snackbar(inherited) }
    }
    if (inherited == null || current !== inherited) SnackbarHost(messages.host, modifier)
}

/**
 * The snackbar host placed inside dialogs and sheets. **Modal frames (SettingsDialog, SettingsSheet) always place this
 * inside.** The root host is hidden under the modal, so while open, messages show here: in a small window above the
 * modal's window, aligned to the bottom of the screen.
 *
 * While [leaving] (hidden; right after fully closing, for example), the showing message is left to the root. Waiting
 * for the window to disappear would make the message vanish between the window disappearing and the root showing it.
 */
@Composable
internal fun ModalMessages(leaving: Boolean = false) {
    val messages = LocalMessages.current
    DisposableEffect(messages, leaving) {
        if (!leaving) messages.modals++
        onDispose { if (!leaving) messages.modals-- }
    }
    if (leaving) return
    // The small window is recreated per message. Its size does not keep up if the content changes later (the snackbar
    // that appears is cut off, or its entrance is off). When disappearing, it stays until fully faded.
    val current = messages.host.currentSnackbarData
    var shown by remember { mutableStateOf<SnackbarData?>(null) }
    LaunchedEffect(current) {
        if (current != null) {
            shown = current
        } else {
            delay(SnackbarExitMillis)
            shown = null
        }
    }
    shown?.let { data ->
        key(data) {
            Popup(popupPositionProvider = BottomOfWindow, properties = PopupProperties(focusable = false)) {
                // Take the full window width and center the snackbar inside (it does not move sideways).
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    MessageSlot(Modifier.padding(bottom = messages.bottomInset))
                }
            }
        }
    }
}

/** How long the small window stays. Longer than Material's snackbar fade-out. */
private const val SnackbarExitMillis = 300L

/** Places the small window (full window width) at the bottom of the window. It does not move sideways. */
private object BottomOfWindow : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(0, windowSize.height - popupContentSize.height)
}

/**
 * A function that, where something does not run because a precondition is missing (an untouchable row, adding at
 * capacity and so on), shows the reason as [text] when pressed. **A press never does nothing.** Pass it directly to a
 * row's `onLocked` and so on.
 */
@Composable
internal fun rememberNotice(text: String): () -> Unit {
    val messages = LocalMessages.current
    return remember(messages, text) { { messages.show(text) } }
}

/**
 * When [happened] newly becomes true after the screen opened, shows [text] once in a snackbar. To report results that
 * remain as state (a write failure, a send that could not go out) as one-time events. What is already true when opened
 * (left over from the last time it was open) is not shown.
 */
@Composable
internal fun NoticeOnce(happened: Boolean, text: String?) {
    val messages = LocalMessages.current
    var armed by remember { mutableStateOf(!happened) }
    LaunchedEffect(happened, text) {
        if (!happened) {
            armed = true
        } else if (armed && text != null) {
            messages.show(text)
            armed = false
        }
    }
}
