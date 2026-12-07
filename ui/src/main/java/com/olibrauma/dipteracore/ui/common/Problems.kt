package com.olibrauma.dipteracore.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.problem.ScannerFailure
import com.olibrauma.dipteracore.engine.problem.VsimProblem
import com.olibrauma.dipteracore.engine.tunnel.TunnelProblem
import com.olibrauma.dipteracore.ui.R

/* Turns failures :engine returned as kinds only into on-screen words. English reasons (detail) are not translated. */

@Composable
fun Problem.text(): String = when (this) {
    is Problem.Soracom -> SoracomErrors.humanize(raw)
    Problem.NotServed -> stringResource(R.string.settings_check_incomplete)
    Problem.Unreachable -> stringResource(R.string.problem_unreachable)
    Problem.Unreadable -> stringResource(R.string.problem_unreadable)
    Problem.ConfigNotEditable -> stringResource(R.string.problem_config_not_editable)
    Problem.ReconnectedNotSaved -> stringResource(R.string.problem_reconnected_not_saved)
    Problem.KeysNotSaved -> stringResource(R.string.problem_keys_not_saved)
    Problem.KeyPairFailed -> stringResource(R.string.problem_key_pair_failed)
    Problem.VsimRejected -> stringResource(R.string.problem_vsim_rejected)
    Problem.Unexpected -> stringResource(R.string.problem_unexpected)
}

/**
 * The line added below the title ([R.string.about_load_failed]) when SIM information could not be read. Home and
 * settings both use it. If blocked by settings or refused, the fix is in the settings (the status list shows ✕). If
 * there was no response or Soracom had a problem (5xx), it is the network. An unreadable response is nothing the user
 * can fix, so nothing is added (null).
 */
@Composable
internal fun Problem.loadFailedHint(): String? = when (this) {
    // A temporary problem on Soracom's side. It recovers with time, so point to the network rather than the settings.
    is Problem.Soracom -> stringResource(
        if ((status ?: 0) >= HTTP_SERVER_ERROR) R.string.settings_check_network else R.string.settings_check_incomplete,
    )
    Problem.NotServed -> stringResource(R.string.settings_check_incomplete)
    Problem.Unreachable -> stringResource(R.string.settings_check_network)
    else -> null
}

/** Statuses at or above this are problems on Soracom's side (5xx). */
private const val HTTP_SERVER_ERROR = 500

@Composable
fun VsimProblem.text(): String = stringResource(textRes())

/** The text of a [VsimProblem]. So it can be looked up outside Compose too (when passing it to a snackbar). */
@StringRes
fun VsimProblem.textRes(): Int = when (this) {
    VsimProblem.NotAConfig -> R.string.problem_not_a_vsim_qr
    is VsimProblem.ScannerFailed -> when (reason) {
        ScannerFailure.PREPARING -> R.string.problem_scanner_preparing
        ScannerFailure.PLAY_SERVICES_OUTDATED -> R.string.problem_scanner_play_services_outdated
        ScannerFailure.OTHER -> R.string.problem_scanner_failed
    }
    VsimProblem.NotSaved -> R.string.problem_vsim_not_saved
    VsimProblem.Rejected -> R.string.problem_vsim_rejected
    VsimProblem.Full -> R.string.vsim_full
    VsimProblem.StoredConfigUnreadable -> R.string.problem_stored_config_unreadable
}

@Composable
fun TunnelProblem.text(): String = when (this) {
    is TunnelProblem.ConnectFailed -> detail ?: stringResource(R.string.problem_tunnel_connect_failed)
    TunnelProblem.Unstable -> stringResource(R.string.problem_tunnel_unstable)
    is TunnelProblem.DisconnectFailed -> detail ?: stringResource(R.string.problem_tunnel_disconnect_failed)
}


/** The words for a failure, or null if not a failure. */
@Composable
fun EditState.failureText(): String? = (this as? EditState.Failure)?.problem?.text()
