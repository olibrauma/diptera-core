package com.olibrauma.dipteracore.ui.status

import androidx.annotation.StringRes
import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.sim.SimInfo
import com.olibrauma.dipteracore.ui.R

/** The five in order. Left to right is also the order to fix them. */
internal enum class StatusItem { Connection, Group, Metadata, Write, Harvest }

internal enum class StatusState { Ok, Off, Unknown }

/** The line placed below a row's heading. [bodyArgs], if any, are inserted into the format. */
internal data class StatusMessage(
    @param:StringRes val body: Int,
    val bodyArgs: List<String> = emptyList(),
)

/** One status. [name] is a short name that does not change with the state; [message] shows how it is now. */
internal data class StatusEntry(
    val item: StatusItem,
    val state: StatusState,
    @param:StringRes val name: Int,
    val message: StatusMessage,
)

/**
 * The number of unsatisfied items. Shown on home's gear.
 *
 * **Not hidden when there is a vSIM and it could not connect.** Home sends the user to settings with "Check the
 * connection config", so the gear shows a count too (if connection is ✕, the four below are ✕ too, making 5). Without a
 * vSIM, the fix is scanning a QR code on home, and while connecting nothing is decided yet, so both are 0.
 */
internal fun settingsTroubleCount(
    link: Link,
    hasGroup: Boolean?,
    metadata: MetadataAccess,
    harvestEnabled: Boolean?,
    hasVsim: Boolean = true,
    /** Started connecting and could not connect. Passed under the same condition as when home shows where to fix it. */
    connectionFailed: Boolean = false,
): Int {
    if (link != Link.UP && !(hasVsim && connectionFailed)) return 0
    return settingsStatuses(link, hasGroup, metadata, harvestEnabled, hasVsim = hasVsim)
        .count { it.state == StatusState.Off }
}

/**
 * Whether it belongs to a group. The metadata service's refusal is checked first. [SimInfo] is a copy from when it was
 * read, and stays stale even if removed on Soracom's side.
 */
internal fun hasGroupOrNull(simInfo: SimInfo?, access: MetadataAccess): Boolean? = when {
    access == MetadataAccess.NO_GROUP -> false
    simInfo?.groupId?.isNotBlank() == true -> true
    access == MetadataAccess.OK ||
        access == MetadataAccess.READ_ONLY ||
        access == MetadataAccess.DISABLED -> true
    simInfo != null -> false
    else -> null
}

/** The five statuses. When satisfied, it only says so and shows no values. */
internal fun settingsStatuses(
    link: Link,
    hasGroup: Boolean?,
    metadata: MetadataAccess,
    harvestEnabled: Boolean?,
    hasVsim: Boolean = true,
): List<StatusEntry> {
    // Cause flows one way from top to bottom. Without a connection the metadata service is unreachable, without a group
    // there are no settings, and if reading fails so does writing. So downstream items are "unavailable", not "unknown",
    // and the one row stopped highest shows where to fix it.
    // The only exception is Harvest when the metadata service is disabled (a separate path, so truly unknown).
    val connectionState = when (link) {
        Link.UP -> StatusState.Ok
        Link.CONNECTING -> StatusState.Unknown
        Link.DOWN -> StatusState.Off
    }
    val reachable = connectionState == StatusState.Ok
    val groupState = if (!reachable) StatusState.Off else hasGroup.toStatusState()
    val inGroup = groupState == StatusState.Ok
    val metadataState = when {
        !inGroup -> StatusState.Off
        metadata == MetadataAccess.OK || metadata == MetadataAccess.READ_ONLY -> StatusState.Ok
        // 403. In a group, with only this feature specified as off.
        metadata == MetadataAccess.DISABLED -> StatusState.Off
        else -> StatusState.Unknown
    }
    val writeState = when {
        metadataState != StatusState.Ok -> StatusState.Off
        metadata == MetadataAccess.OK -> StatusState.Ok
        else -> StatusState.Off
    }
    val harvestState = when {
        !inGroup -> StatusState.Off
        // The only truly unknown case. Settings cannot be read, but the feature may be working.
        metadataState != StatusState.Ok -> StatusState.Unknown
        else -> harvestEnabled.toStatusState()
    }

    return listOf(
        StatusEntry(
            item = StatusItem.Connection,
            name = R.string.status_name_connection,
            state = connectionState,
            message = when (connectionState) {
                StatusState.Ok -> StatusMessage(R.string.status_msg_connection_ok_body)
                StatusState.Off -> StatusMessage(
                    if (hasVsim) {
                        R.string.status_msg_connection_off_body
                    } else {
                        R.string.status_msg_connection_no_vsim_body
                    },
                )
                StatusState.Unknown -> StatusMessage(R.string.status_msg_connection_wait_body)
            },
        ),
        StatusEntry(
            item = StatusItem.Group,
            name = R.string.term_group,
            state = groupState,
            message = when {
                groupState == StatusState.Ok -> StatusMessage(R.string.status_msg_group_ok_body)
                !reachable -> UnusableMessage
                hasGroup == false -> StatusMessage(R.string.status_msg_group_off_body)
                else -> UnknownMessage
            },
        ),
        StatusEntry(
            item = StatusItem.Metadata,
            name = R.string.status_name_metadata,
            state = metadataState,
            message = when {
                metadataState == StatusState.Ok ->
                    StatusMessage(R.string.status_msg_metadata_ok_body)
                !inGroup -> UnusableMessage
                metadata == MetadataAccess.DISABLED ->
                    StatusMessage(R.string.status_msg_metadata_disabled_body)
                else -> UnknownMessage
            },
        ),
        StatusEntry(
            item = StatusItem.Write,
            name = R.string.status_name_write,
            state = writeState,
            message = when {
                writeState == StatusState.Ok -> StatusMessage(R.string.status_msg_write_ok_body)
                metadata == MetadataAccess.READ_ONLY ->
                    StatusMessage(R.string.status_msg_write_off_body)
                else -> UnusableMessage
            },
        ),
        StatusEntry(
            item = StatusItem.Harvest,
            name = R.string.status_name_harvest,
            state = harvestState,
            message = when {
                harvestState == StatusState.Ok ->
                    StatusMessage(R.string.status_msg_harvest_ok_body)
                harvestState == StatusState.Unknown -> UnknownMessage
                !inGroup -> UnusableMessage
                else -> StatusMessage(R.string.status_msg_harvest_off_body)
            },
        ),
    )
}

/** The line for a row unavailable because something above is stopped. The row above shows where to fix it, so no instruction is written. */
private val UnusableMessage = StatusMessage(R.string.status_msg_unusable_body)

/** The line for when it is truly unknown. Currently only Harvest reaches this. */
private val UnknownMessage = StatusMessage(R.string.status_msg_unknown_body)

private fun Boolean?.toStatusState(): StatusState = when (this) {
    true -> StatusState.Ok
    false -> StatusState.Off
    null -> StatusState.Unknown
}
