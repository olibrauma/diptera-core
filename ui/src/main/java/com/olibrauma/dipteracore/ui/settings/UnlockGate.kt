package com.olibrauma.dipteracore.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.olibrauma.dipteracore.engine.decision.Availability
import com.olibrauma.dipteracore.ui.common.rememberNotice
import com.olibrauma.dipteracore.ui.edition.UnlockOffer
import kotlinx.coroutines.flow.first

/**
 * **The flow for trying to use something unavailable.** The same flow wherever it is used from (adding a vSIM,
 * choosing a model). `engine.decision` provides the decision ([Availability]) and the edition the prompt's content
 * ([UnlockOffer]). The flow is written only here.
 *
 * - [Availability.AVAILABLE]: run as is.
 * - [Availability.UNLOCKABLE]: show the unlock prompt ([UnlockSheet]). If unlocked on the spot, wait until it becomes
 *   usable, then continue (the decision takes a moment to change after unlocking). Without a prompt, tell the user it is unavailable.
 * - [Availability.UNAVAILABLE]: tell the user it is unavailable. The same when it turns out unusable even after unlocking.
 *
 * [Host] shows the prompt. Place [Host] in one place.
 */
@Stable
internal class UnlockGate(
    private val offer: State<UnlockOffer?>,
    private val showUnavailable: State<() -> Unit>,
) {
    private class Pending(val availability: () -> Availability, val action: () -> Unit)

    /** The action whose prompt is shown. */
    private var offering by mutableStateOf<Pending?>(null)

    /** The action waiting to become usable after unlocking. */
    private var unlocking by mutableStateOf<Pending?>(null)

    /**
     * Runs [action], shows the prompt, or tells the user, according to [availability]. **Make [availability] a function
     * that reads Compose state** (to wait for it to change after unlocking).
     */
    fun attempt(availability: () -> Availability, action: () -> Unit) {
        when (availability()) {
            Availability.AVAILABLE -> action()
            Availability.UNLOCKABLE ->
                if (offer.value != null) offering = Pending(availability, action) else showUnavailable.value()
            Availability.UNAVAILABLE -> showUnavailable.value()
        }
    }

    /** The prompt sheet, and the work continued after unlocking. When the link is pressed, [onLink] opens the edition's destination. */
    @Composable
    fun Host(onLink: (route: String) -> Unit) {
        val waiting = unlocking
        LaunchedEffect(waiting) {
            if (waiting == null) return@LaunchedEffect
            val now = snapshotFlow { waiting.availability() }.first { it != Availability.UNLOCKABLE }
            unlocking = null
            if (now == Availability.AVAILABLE) waiting.action() else showUnavailable.value()
        }
        val pending = offering
        val shown = offer.value
        if (pending != null && shown != null) {
            UnlockSheet(
                offer = shown,
                onDismiss = { offering = null },
                onUnlocked = { unlocking = pending },
                onLink = onLink,
            )
        }
    }
}

/** Creates an [UnlockGate]. [unavailableText] is the reason shown in a snackbar when unavailable. */
@Composable
internal fun rememberUnlockGate(offer: UnlockOffer?, unavailableText: String): UnlockGate {
    val offerState = rememberUpdatedState(offer)
    val unavailable = rememberUpdatedState(rememberNotice(unavailableText))
    return remember { UnlockGate(offerState, unavailable) }
}
