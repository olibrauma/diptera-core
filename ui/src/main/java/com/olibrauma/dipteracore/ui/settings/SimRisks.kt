package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.ActionRisk
import com.olibrauma.dipteracore.ui.common.Severity

/**
 * Operations confirmed before running, with their severity and reason. **Severity is decided only here.** The same
 * operation can be called from both the settings screens and the metadata service list, so both look it up here (so
 * the severity never changes in only one). Both the confirmation dialog
 * ([com.olibrauma.dipteracore.ui.common.ConfirmDialog]) and whether a page's action button is red
 * ([ActionRisk.destructive]) are decided by this.
 *
 * Severity is decided by [Severity] (what undoing takes). Operations easily undone on this device are not listed here
 * (they run right away without confirming). The exception is removing an AllowedIPs destination (decided to confirm).
 */
internal object SimRisks {
    /** Joining or moving to a group. If the metadata service is disabled in the new group, there is no way back. */
    val SetGroup = ActionRisk(Severity.CAUTION, R.string.risk_group_may_lose)

    /** Leaving the group. The metadata service becomes unusable. */
    val LeaveGroup = ActionRisk(Severity.WARNING, R.string.risk_group_lose)

    /** Termination. Not even the console can undo it. */
    val Terminate = ActionRisk(Severity.DANGER, R.string.risk_never_again)

    /** Disconnecting the session. Usually it reconnects automatically, but rarely it cannot. */
    val DeleteSession = ActionRisk(Severity.CAUTION, R.string.risk_session_reset)

    /** Deactivate, suspend. Traffic stops, and the device cannot bring it back to active. */
    val StopCommunication = ActionRisk(Severity.WARNING, R.string.risk_comm_stops)

    /** Standby. Some SIMs return to active when they communicate, but this has not been checked with a vSIM. */
    val Standby = ActionRisk(Severity.CAUTION, R.string.risk_comm_may_stop)

    /** Regenerating the key pair. It does not connect until the new public key is registered in the console. */
    val RegenerateKey = ActionRisk(Severity.WARNING, R.string.risk_key_regenerate)

    /** Unregistering a vSIM. Restoring it needs the QR code (if not in the local state, reissue it from the console). The name is inserted into the text. */
    val RemoveVsim = ActionRisk(Severity.CAUTION, R.string.risk_vsim_remove)

    /** Removing an AllowedIPs destination. This device can undo it, but it is confirmed. The destination is inserted into the text. */
    val DeleteAllowedIp = ActionRisk(Severity.CONFIRM, R.string.risk_allowed_ips_delete)
}
