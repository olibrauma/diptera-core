package com.olibrauma.dipteracore.ui.status

import com.olibrauma.dipteracore.engine.decision.Link
import com.olibrauma.dipteracore.engine.sim.MetadataAccess
import com.olibrauma.dipteracore.engine.decision.linkOf
import com.olibrauma.dipteracore.engine.decision.reachabilityOf
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.ui.R
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * How the five are decided. **Cause flows one way.**
 *
 * If the one above fails, the ones below fail too, without guessing. What stays unknown is when the one above works but
 * only the response cannot be read — currently only Harvest.
 */
class StatusBoardTest {

    private fun statuses(
        connection: ArcConnectionState = ArcConnectionState.CONNECTED,
        hasGroup: Boolean? = true,
        metadata: MetadataAccess = MetadataAccess.OK,
        harvestEnabled: Boolean? = true,
        hasVsim: Boolean = true,
    // The connection row is decided by :engine's [linkOf]. As on screen, it is passed through that first.
    ) = settingsStatuses(link(hasVsim, connection, metadata), hasGroup, metadata, harvestEnabled, hasVsim)

    /** Decided in the same order as production ([reachabilityOf] to [linkOf]). */
    private fun link(hasVsim: Boolean, connection: ArcConnectionState, access: MetadataAccess) =
        linkOf(reachabilityOf(hasVsim, connection, access), connection)

    private fun List<StatusEntry>.state(item: StatusItem) = first { it.item == item }.state

    private fun List<StatusEntry>.message(item: StatusItem) = first { it.item == item }.message.body

    @Test
    fun `with no vSIM, the connection row says so`() {
        val entries = statuses(
            connection = ArcConnectionState.DISCONNECTED,
            hasGroup = null,
            metadata = MetadataAccess.UNKNOWN,
            harvestEnabled = null,
            hasVsim = false,
        )

        assertEquals(StatusState.Off, entries.state(StatusItem.Connection))
        assertEquals(
            R.string.status_msg_connection_no_vsim_body,
            entries.message(StatusItem.Connection),
        )
    }

    @Test
    fun `with a vSIM and disconnected, it sends the user to the connection config`() {
        val entries = statuses(
            connection = ArcConnectionState.DISCONNECTED,
            hasGroup = null,
            metadata = MetadataAccess.UNKNOWN,
            harvestEnabled = null,
        )

        assertEquals(StatusState.Off, entries.state(StatusItem.Connection))
        assertEquals(
            R.string.status_msg_connection_off_body,
            entries.message(StatusItem.Connection),
        )
    }

    /**
     * **Whether it arrived matters more than the tunnel's state display.** The network below may be disconnected while
     * it still says "connected", so if the response is not even HTTP, connection is ✕.
     */
    @Test
    fun `even if the tunnel reports connected, connection fails if nothing arrives`() {
        val entries = statuses(
            connection = ArcConnectionState.CONNECTED,
            hasGroup = null,
            metadata = MetadataAccess.UNREACHABLE,
            harvestEnabled = null,
        )

        assertEquals(StatusState.Off, entries.state(StatusItem.Connection))
        assertEquals(StatusState.Off, entries.state(StatusItem.Group))
        assertEquals(R.string.status_msg_unusable_body, entries.message(StatusItem.Group))
    }

    /** If unreachable, everything beyond is unavailable. **Not "unknown" but "unavailable".** */
    @Test
    fun `without a connection, the four below are unavailable`() {
        val entries = statuses(
            connection = ArcConnectionState.DISCONNECTED,
            hasGroup = null,
            metadata = MetadataAccess.UNREACHABLE,
            harvestEnabled = null,
        )

        listOf(StatusItem.Group, StatusItem.Metadata, StatusItem.Write, StatusItem.Harvest)
            .forEach {
                assertEquals(it.toString(), StatusState.Off, entries.state(it))
                assertEquals(it.toString(), R.string.status_msg_unusable_body, entries.message(it))
            }
    }

    /** Without a group, there are no settings at all. */
    @Test
    fun `with no group, what follows is unavailable too`() {
        val entries = statuses(hasGroup = false, metadata = MetadataAccess.NO_GROUP)

        assertEquals(StatusState.Ok, entries.state(StatusItem.Connection))
        assertEquals(StatusState.Off, entries.state(StatusItem.Group))
        listOf(StatusItem.Metadata, StatusItem.Write, StatusItem.Harvest)
            .forEach { assertEquals(it.toString(), StatusState.Off, entries.state(it)) }
    }

    /**
     * **The only truly unknown case.** With the metadata service disabled the settings cannot be read, but Harvest Data
     * is a separate path, so it may be on or off.
     */
    @Test
    fun `when metadata is disabled, only Harvest is unknown`() {
        val entries = statuses(metadata = MetadataAccess.DISABLED, harvestEnabled = null)

        assertEquals(StatusState.Ok, entries.state(StatusItem.Group))
        assertEquals(StatusState.Off, entries.state(StatusItem.Metadata))
        assertEquals(
            R.string.status_msg_metadata_disabled_body,
            entries.message(StatusItem.Metadata),
        )
        assertEquals(StatusState.Off, entries.state(StatusItem.Write))
        assertEquals(StatusState.Unknown, entries.state(StatusItem.Harvest))
        assertEquals(R.string.status_msg_unknown_body, entries.message(StatusItem.Harvest))
    }

    /** If readable, Harvest's setting is readable too. **Independent, but never unknown.** */
    @Test
    fun `even when read only, everything but writing is known`() {
        val entries = statuses(metadata = MetadataAccess.READ_ONLY, harvestEnabled = false)

        assertEquals(StatusState.Ok, entries.state(StatusItem.Metadata))
        assertEquals(StatusState.Off, entries.state(StatusItem.Write))
        assertEquals(R.string.status_msg_write_off_body, entries.message(StatusItem.Write))
        assertEquals(StatusState.Off, entries.state(StatusItem.Harvest))
        assertEquals(R.string.status_msg_harvest_off_body, entries.message(StatusItem.Harvest))
    }

    @Test
    fun `with everything satisfied, all five are circles`() {
        val entries = statuses()

        assertEquals(5, entries.size)
        entries.forEach { assertEquals(it.item.toString(), StatusState.Ok, it.state) }
    }

    @Test
    fun `when the connection is stopped, the gear shows no count`() {
        // Even with all five ✕, the fix is scanning a QR code, not the settings.
        val count = settingsTroubleCount(
            link = link(hasVsim = false, connection = ArcConnectionState.DISCONNECTED, access = MetadataAccess.UNKNOWN),
            hasGroup = null,
            metadata = MetadataAccess.UNKNOWN,
            harvestEnabled = null,
            hasVsim = false,
        )

        assertEquals(0, count)
    }

    @Test
    fun `while connecting, the gear shows no count either`() {
        // Connection is "unknown" and the other four unavailable. Counting would make 4 flash on and off.
        val count = settingsTroubleCount(
            link = link(hasVsim = true, connection = ArcConnectionState.CONNECTING, access = MetadataAccess.UNKNOWN),
            hasGroup = null,
            metadata = MetadataAccess.UNKNOWN,
            harvestEnabled = null,
        )

        assertEquals(0, count)
    }

    @Test
    fun `with a vSIM that could not connect, all five are counted`() {
        // Home names the settings screen as where to fix it, so the gear does not hide it either.
        val count = settingsTroubleCount(
            link = link(hasVsim = true, connection = ArcConnectionState.ERROR, access = MetadataAccess.UNKNOWN),
            hasGroup = null,
            metadata = MetadataAccess.UNKNOWN,
            harvestEnabled = null,
            connectionFailed = true,
        )

        assertEquals(5, count)
    }

    @Test
    fun `with a vSIM that is only stopped before connecting, no count is shown`() {
        val count = settingsTroubleCount(
            link = link(hasVsim = true, connection = ArcConnectionState.DISCONNECTED, access = MetadataAccess.UNKNOWN),
            hasGroup = null,
            metadata = MetadataAccess.UNKNOWN,
            harvestEnabled = null,
        )

        assertEquals(0, count)
    }

    @Test
    fun `when connected, missing items are counted`() {
        val count = settingsTroubleCount(
            link = Link.UP,
            hasGroup = false,
            metadata = MetadataAccess.NO_GROUP,
            harvestEnabled = null,
        )

        assertEquals(4, count)
    }
}
