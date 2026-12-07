package com.olibrauma.dipteracore.engine.problem

/**
 * Something that went wrong. **The engine returns only the kind; :ui turns it into text.**
 *
 * Screen text goes in :ui's strings.xml, so :engine holds neither Japanese nor English text.
 */
sealed interface Problem {

    /**
     * Refused by Soracom, or did not reach it. [raw] is the response body or the exception's message.
     *
     * The body is either `{"code":"SEM0095","message":"..."}` or a plain string. :ui rewords known ones. [status]
     * is the HTTP status (5xx means a temporary problem on Soracom's side).
     */
    data class Soracom(val raw: String, val status: Int? = null) : Problem

    /**
     * The group settings do not allow the metadata service (off, or not in a group).
     * **Asking again gives the same response, so no read is sent.** The fix is in the settings.
     */
    data object NotServed : Problem

    /**
     * No response came (timed out, could not connect). **The exception's message is not kept.** It is a short
     * English word like "timeout" that does not point to a fix.
     */
    data object Unreachable : Problem

    /** A response came but could not be read. */
    data object Unreadable : Problem

    /** Could not rewrite the saved WireGuard config. */
    data object ConfigNotEditable : Problem

    /** Rewrote it and reconnected, but could not save. It reverts on the next launch. */
    data object ReconnectedNotSaved : Problem

    /** Created the key pair but could not save it. */
    data object KeysNotSaved : Problem

    /** Could not create the key pair. */
    data object KeyPairFailed : Problem

    /** The vSIM storage refused the registration ([com.olibrauma.dipteracore.engine.vsim.ProfileRejected]). Not registered. */
    data object VsimRejected : Problem

    /** An unexpected exception during processing ([launchEdit]). */
    data object Unexpected : Problem
}

/**
 * What happened while registering and connecting a vSIM. Shown near the registration entry point (QR scan).
 */
sealed interface VsimProblem {

    /**
     * What was scanned could not be read as a WireGuard config.
     *
     * The parser's error message is not kept; it would put the library's English directly on screen.
     */
    data object NotAConfig : VsimProblem

    /** The scan failed. **Not used when the user just closed it.** */
    data class ScannerFailed(val reason: ScannerFailure) : VsimProblem

    /** Registered but could not be saved. Usable only until the app is restarted. */
    data object NotSaved : VsimProblem

    /** The storage refused the registration ([com.olibrauma.dipteracore.engine.vsim.ProfileRejected]). Not registered. */
    data object Rejected : VsimProblem

    /** At the registration limit, so not registered ([com.olibrauma.dipteracore.engine.decision.VsimRules]). */
    data object Full : VsimProblem

    /** The saved config could not be read. */
    data object StoredConfigUnreadable : VsimProblem
}

/** Why the QR scan failed. :ui sorts out what the scanner component reported. */
enum class ScannerFailure {
    /** The scanner component is still being downloaded (first use). Usable after a short wait. */
    PREPARING,

    /** The device's Google Play services is too old for the scanner component. */
    PLAY_SERVICES_OUTDATED,

    /** Anything else. */
    OTHER,
}
