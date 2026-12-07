package com.olibrauma.dipteracore.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.decision.Reachability
import com.olibrauma.dipteracore.ui.R

/**
 * What is shown instead of the content on screens that show loaded values. **Home and settings screens decide it with
 * this one function.** Null shows the content.
 *
 * | Reachability ([Reachability]) | What is shown                                              |
 * |-------------------------------|------------------------------------------------------------|
 * | No vSIM                       | [NoVsimState] ([mark] is the icon of the row that opened the screen) |
 * | Connecting                    | The content (values loading)                               |
 * | Unreachable                   | [ConnectionFailedState] "Check the connection config."     |
 * | Disconnected outside the app  | [ConnectionFailedState] "Swipe down to reconnect."         |
 * | No VPN permission             | [ConnectionFailedState] "Allow VPN use to connect." and [Allow VPN] ([LocalVpnConsentRequest]) |
 * | Blocked by settings           | [LoadFailedState] "Check the incomplete settings."         |
 * | Readable                      | [LoadFailedState] if any of [reads] failed, otherwise the content |
 *
 * While pulling to refresh (any of [reads] loading), the previous failure stays shown (to avoid it vanishing for a
 * moment and coming back).
 *
 * @param keepsRecords Records that never change later are already listed (sent data, session history). If readable
 *   and it failed only once, the list stays. The failure is shown below the list ([recordsFailure]).
 */
@Composable
internal fun pageEmpty(
    reach: Reachability,
    @DrawableRes mark: Int,
    vararg reads: EditState,
    keepsRecords: Boolean = false,
): (@Composable () -> Unit)? {
    val failure = rememberReadFailure(reads)
    val fill = Modifier.fillMaxSize()
    return when (reach) {
        Reachability.NO_VSIM -> ({ NoVsimState(mark, fill) })
        Reachability.CONNECTING -> null
        Reachability.UNREACHABLE -> ({ ConnectionFailedState(fill) })
        // The settings are correct. It reconnects only on pull, so say that.
        Reachability.REVOKED -> ({ ConnectionFailedState(fill, hint = stringResource(R.string.connection_swipe_to_reconnect)) })
        // The root asks for permission ([LocalVpnConsentRequest]). The same flow from any screen.
        Reachability.NOT_PERMITTED -> ({
            ConnectionFailedState(
                fill,
                hint = stringResource(R.string.connection_allow_vpn_hint),
                actionLabel = stringResource(R.string.action_allow_vpn),
                onAction = LocalVpnConsentRequest.current,
            )
        })
        Reachability.NOT_SERVED -> ({ LoadFailedState(stringResource(R.string.settings_check_incomplete), fill) })
        Reachability.OPEN -> failure?.takeIf { !keepsRecords }?.let { problem -> { LoadFailedState(problem.loadFailedHint(), fill) } }
    }
}

/**
 * A read failure shown below a list of records that stays ([pageEmpty]'s `keepsRecords`). Only when readable but
 * failed. Otherwise [pageEmpty] shows it for the whole screen.
 */
@Composable
internal fun recordsFailure(reach: Reachability, vararg reads: EditState): Problem? {
    val failure = rememberReadFailure(reads)
    return failure.takeIf { reach == Reachability.OPEN }
}

@Composable
private fun rememberReadFailure(reads: Array<out EditState>): Problem? = rememberSettledValue(
    reads.firstNotNullOfOrNull { (it as? EditState.Failure)?.problem },
    settling = reads.any { it is EditState.Running },
)
