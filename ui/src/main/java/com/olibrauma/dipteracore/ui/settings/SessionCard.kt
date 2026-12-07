package com.olibrauma.dipteracore.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.olibrauma.dipteracore.engine.sim.SessionRun
import com.olibrauma.dipteracore.ui.R
import com.olibrauma.dipteracore.ui.common.IconAvatar
import com.olibrauma.dipteracore.ui.common.IconValueRow
import com.olibrauma.dipteracore.ui.common.RecordCard
import com.olibrauma.dipteracore.ui.common.Headline
import androidx.compose.ui.graphics.Shape
import com.olibrauma.dipteracore.ui.common.emptyValue

/**
 * The card for one session. Used for both a past one and the current one. The avatar and name show whether it is
 * connected; the second line is the session ID.
 *
 * **Expanded by default** (home's data rows are collapsed by default). The expanded state is saved across screen recreation.
 */
@Composable
internal fun SessionCard(
    run: SessionRun,
    startedAt: String?,
    endedAt: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val rawTime = run.startedAtMillis?.toString() ?: emptyValue
    var expanded by rememberSaveable(run.raw) { mutableStateOf(true) }

    RecordCard(
        rawTime = rawTime,
        prettyContent = run.prettyContent,
        contentKey = run.raw,
        modifier = modifier,
        shape = shape,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        avatar = { SessionAvatar(running = run.running) },
        identity = {
            // Two lines like a Material list item. What tells them apart at a glance is whether connected.
            Headline(
                stringResource(
                    if (run.running) R.string.session_online else R.string.session_offline
                ),
            )
            // The ID is monospace, like settings row values.
            RowValue(run.sessionId ?: emptyValue, monospace = true, maxLines = 1)
        },
        summary = { pageModifier ->
            Column(
                modifier = pageModifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The name column is replaced with icons. The name is passed for accessibility.
                SessionLine(R.drawable.ic_event_available, R.string.session_desc_created, startedAt)
                SessionLine(R.drawable.ic_event_busy, R.string.session_desc_deleted, endedAt)
                // Which placement it was set up with. This is also why one of the gateways below is empty.
                SessionLine(
                    R.drawable.ic_swap_horizontal_circle,
                    R.string.session_desc_vpg,
                    run.vpgId,
                )
                // From here, addresses from inside out. Same order as [SessionScreen].
                SessionLine(R.drawable.ic_sim_card, R.string.session_desc_ue_ip, run.ueIpAddress)
                SessionLine(
                    R.drawable.ic_lan,
                    R.string.session_desc_gateway_private,
                    run.gatewayPrivateIpAddress,
                )
                SessionLine(
                    R.drawable.ic_language,
                    R.string.session_desc_gateway_public,
                    run.gatewayPublicIpAddress,
                )
                // Usually the same value on every card, but it is assigned per session.
                SessionLine(
                    R.drawable.ic_dns,
                    R.string.session_desc_dns,
                    run.dnsServers.joinToString(", ").ifBlank { null },
                )
            }
        },
    )
}

/** A row of one icon and one value. Values that did not arrive keep their row with "—". */
@Composable
private fun SessionLine(@DrawableRes icon: Int, @StringRes label: Int, value: String?) =
    IconValueRow(icon, label, listOf(value ?: emptyValue), style = MaterialTheme.typography.bodySmall)

/** The avatar: a linked or broken chain. The background color stays; shape tells them apart. */
@Composable
private fun SessionAvatar(running: Boolean) {
    // Whether connected is announced here.
    val state = stringResource(
        if (running) R.string.session_online else R.string.session_offline,
    )
    IconAvatar(if (running) R.drawable.ic_link else R.drawable.ic_link_off, contentDescription = state)
}
