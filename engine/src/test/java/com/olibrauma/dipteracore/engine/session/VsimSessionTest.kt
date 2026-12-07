package com.olibrauma.dipteracore.engine.session

import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.decision.Availability
import com.olibrauma.dipteracore.engine.decision.VsimRules
import com.olibrauma.dipteracore.engine.decision.capacityAvailability
import com.olibrauma.dipteracore.engine.payload.TestDevices
import com.olibrauma.dipteracore.engine.state.AppState
import com.olibrauma.dipteracore.engine.harvest.HarvestRepository
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.problem.ScannerFailure
import com.olibrauma.dipteracore.engine.problem.VsimProblem
import com.olibrauma.dipteracore.engine.settle
import com.olibrauma.dipteracore.engine.sim.SimKnowledge
import com.olibrauma.dipteracore.engine.sim.SimRepository
import com.olibrauma.dipteracore.engine.metadata.FakeMetadataTransport
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import com.olibrauma.dipteracore.engine.tunnel.ArcTunnelManager
import com.olibrauma.dipteracore.engine.tunnel.FakeTunnelBackend
import com.olibrauma.dipteracore.engine.tunnel.ShownConnection
import com.olibrauma.dipteracore.engine.tunnel.TunnelPlan
import com.olibrauma.dipteracore.engine.vsim.ArcProfile
import com.olibrauma.dipteracore.engine.vsim.MapProfileStore
import com.olibrauma.dipteracore.engine.vsim.ProfileStore
import com.olibrauma.dipteracore.engine.vsim.VsimRepository
import com.olibrauma.dipteracore.engine.vsim.VsimSource
import com.olibrauma.dipteracore.engine.vsim.testProfile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertFalse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The connection procedure. **The order when the endpoint changes (stop sending → disconnect → connect) and the state
 * shown on screen.**
 *
 * Only the tunnel and the metadata service are fakes; the rest is real.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VsimSessionTest {

    private class Fixture(test: TestScope, val store: MapProfileStore, fallback: TunnelPlan) {
        private val now = { test.testScheduler.currentTime }
        private val dispatcher = StandardTestDispatcher(test.testScheduler)
        private val scope = test.backgroundScope
        val backend = FakeTunnelBackend(now, fallback = fallback)
        val tunnel = ArcTunnelManager(backend, clock = now, io = dispatcher)
        /** The storage the edition provides. Null means not decided yet. */
        val storeFlow = MutableStateFlow<ProfileStore?>(store)
        private val source = storeFlow.map { VsimSource(it) }.stateIn(scope, SharingStarted.Eagerly, VsimSource(store))
        val vsim = VsimRepository(source, scope, io = dispatcher)
        private val shown = ShownConnection(tunnel.connectionState, tunnel.lastError, scope)
        val transport = FakeMetadataTransport()
        private val known = SimKnowledge()
        /** The rules the edition provides. Defaults to Core's own rules. */
        var rules: VsimRules = VsimRules.Capacity
        /** As in production, builds decision results from facts. */
        val state = AppState(
            holdings = vsim.holdings,
            vsimRules = { h, id -> rules.availability(h, id) },
            models = listOf(TestDevices.THIS_DEVICE),
            chosenModel = MutableStateFlow(TestDevices.THIS_DEVICE),
            lockedModels = MutableStateFlow(emptySet()),
            selection = MutableStateFlow(SensorSelection.All),
            intervalMillis = MutableStateFlow(10_000L),
            shownConnection = shown.state,
            connection = tunnel.connectionState,
            interfaceKey = tunnel.interfaceKey,
            access = known.access,
            scope = scope,
        )
        val sim = SimRepository(
            client = MetadataClient(transport),
            known = known,
            scope = scope,
            gate = state.simGate,
            activeProfileId = vsim::activeId,
            default = dispatcher,
        )
        private val harvest = HarvestRepository(MetadataClient(transport), known, scope, state::canLoad, dispatcher)
        val session = VsimSession(
            vsim = vsim,
            active = state.active,
            tunnel = tunnel,
            shown = shown,
            sim = sim,
            harvest = harvest,
            stopSending = { backend.events += "stop" },
            canAdd = state::canAdd,
            isEstablished = state::isTunnelEstablished,
            scope = scope,
            default = dispatcher,
        )

        /** The order of connect (`up:<destination>`), disconnect (`down`) and stop sending (`stop`). */
        val events: List<String> get() = backend.events
    }

    private fun TestScope.fixture(vararg profiles: ArcProfile, fallback: TunnelPlan = TunnelPlan.Live) =
        Fixture(this, MapProfileStore(*profiles), fallback)

    private val one = testProfile("192.0.2.1:11010")
    private val two = testProfile("192.0.2.2:11010")

    @Test
    fun `before the list is read, vSIMs are not absent but unknown`() = runTest {
        val f = fixture(one)
        f.storeFlow.value = null
        f.session.start()
        settle()
        assertFalse(f.state.vsimsKnown.value)
        assertFalse(f.state.inventory.value.known)

        f.storeFlow.value = f.store
        settle()
        assertTrue(f.state.vsimsKnown.value)
        assertTrue(f.state.hasVsim.value)
    }

    @Test
    fun `does not read until the storage is decided, then connects to the current vSIM`() = runTest {
        val f = fixture(one)
        f.storeFlow.value = null
        f.session.start()
        settle()
        assertTrue(f.events.isEmpty())
        assertTrue(f.vsim.holdings.value.profiles.isEmpty())

        f.storeFlow.value = f.store
        settle()
        assertEquals(listOf("up:192.0.2.1"), f.events)
        assertEquals(ArcConnectionState.CONNECTED, f.state.activeConnection.value)
    }

    /** Saving and reconnecting update a wide part of the screen, so they do not start while the switch is animating. */
    @Test
    fun `toggling automatic saves after the switch finishes animating`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()

        f.session.setAutoAllowedIps(false)
        runCurrent()
        assertTrue(f.vsim.holdings.value.profiles.single().autoAllowedIps)

        advanceTimeBy(1_000)
        runCurrent()
        settle()
        assertFalse(f.vsim.holdings.value.profiles.single().autoAllowedIps)
    }

    @Test
    fun `toggling automatic repeatedly back to the original does not reconnect`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.backend.events.clear()

        f.session.setAutoAllowedIps(false)
        f.session.setAutoAllowedIps(true)
        advanceTimeBy(1_000)
        runCurrent()
        settle()

        assertTrue(f.backend.events.isEmpty())
        assertTrue(f.vsim.holdings.value.profiles.single().autoAllowedIps)
    }

    @Test
    fun `when connected, it fetches the name and uses it as that vSIM's display name`() = runTest {
        val f = fixture(one)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success("""{"tags":{"name":"Vehicle"}}"""))
        f.session.start()
        settle()
        assertEquals("Vehicle", f.vsim.holdings.value.profiles.single().simName)
    }

    @Test
    fun `reselecting stops sending and disconnects, and connects when the drawer closes`() = runTest {
        val f = fixture(one, two)
        f.session.start()
        settle()
        f.backend.events.clear()

        f.session.select(two.id)
        settle()
        assertEquals(listOf("stop", "down"), f.events)
        assertEquals(two.id, f.vsim.activeId())
        assertEquals(two.id, f.store.activeId)

        f.session.connectIfDown()
        settle()
        assertEquals(listOf("stop", "down", "up:192.0.2.2"), f.events)
    }

    @Test
    fun `at capacity, a new vSIM is not registered and the user is told`() = runTest {
        val f = fixture(one)
        f.store.limit = 1
        f.session.start()
        settle()

        assertFalse(f.session.onQrScanned(two.configText))
        settle()
        assertEquals(VsimProblem.Full, f.session.notices.first())
        assertEquals(listOf(one.id), f.vsim.holdings.value.profiles.map { it.id })

        // Rescanning the same vSIM's QR code is not an addition, so it passes even at capacity.
        assertTrue(f.session.onQrScanned(one.configText))
    }

    @Test
    fun `whether it can be added is decided by the provided rules from the scanned vSIM's id`() = runTest {
        val f = fixture(one)
        f.store.limit = 1
        // An edition rule: two, kept outside the device's storage, does not count as an addition when rescanned.
        f.rules = VsimRules { h, id -> if (id == two.id) Availability.AVAILABLE else capacityAvailability(h, id) }
        f.session.start()
        settle()

        assertTrue(f.session.onQrScanned(two.configText))
        settle()
        assertEquals(two.id, f.vsim.activeId())
        // A new vSIM with an unknown id (created from a key pair) still stops at capacity under Core's own rules.
        assertFalse(f.session.requestAdd())
    }

    @Test
    fun `opening and quickly closing the drawer while connecting does not leave it disconnected`() = runTest {
        val f = fixture(one, fallback = TunnelPlan.Silent)
        f.session.start()
        // Brought up, and waiting for the handshake.
        runCurrent()
        assertEquals(1, f.backend.ups)

        f.session.disconnect()
        runCurrent()
        f.session.connectIfDown()
        settle()
        assertEquals(2, f.backend.ups)
        assertTrue(f.events.last().startsWith("up:"))
    }

    @Test
    fun `while reconnecting an unreachable endpoint, the previous failure stays shown`() = runTest {
        val f = fixture(one, fallback = TunnelPlan.Silent)
        f.session.start()
        settle()
        assertEquals(ArcConnectionState.NO_HANDSHAKE, f.state.activeConnection.value)

        f.session.reconnect()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(ArcConnectionState.CONNECTING, f.tunnel.connectionState.value)
        assertEquals(ArcConnectionState.NO_HANDSHAKE, f.state.activeConnection.value)

        settle()
        assertEquals(ArcConnectionState.NO_HANDSHAKE, f.state.activeConnection.value)
    }

    @Test
    fun `rewriting the connection config returns the result when saved, then reconnects`() = runTest {
        val f = fixture(one, fallback = TunnelPlan.Silent)
        f.session.start()
        settle()
        f.backend.events.clear()

        f.session.editServerPeer(endpoint = "192.0.2.9:11010")
        advanceTimeBy(1)
        runCurrent()
        // Reports the rewrite as complete without waiting for the reply (which would take 8 seconds)
        assertEquals(EditState.Success, f.session.editState.value)
        assertEquals(ArcConnectionState.CONNECTING, f.tunnel.connectionState.value)

        settle()
        assertEquals(listOf("down", "up:192.0.2.9"), f.events)
        assertTrue(f.store.list().single().configText.contains("192.0.2.9:11010"))
    }

    @Test
    fun `choosing another vSIM while waiting for the rewrite's reconnect does not reconnect the previous vSIM`() = runTest {
        val f = fixture(one, two)
        f.session.start()
        settle()
        f.backend.events.clear()

        // Right after a rewrite (automatic AllowedIPs updates use the same entry point), open the drawer and choose another vSIM.
        f.session.editServerPeer(endpoint = "192.0.2.9:11010")
        f.session.disconnect()
        f.session.select(two.id)
        settle()
        assertEquals(two.id, f.vsim.activeId())
        assertEquals(false, f.events.contains("up:192.0.2.9"))
        assertEquals(ArcConnectionState.DISCONNECTED, f.tunnel.connectionState.value)

        // Closing the drawer connects the chosen vSIM (the previous vSIM's tunnel remaining does not count as connected).
        f.session.connectIfDown()
        settle()
        assertEquals("up:192.0.2.2", f.events.last { it.startsWith("up:") })
    }

    @Test
    fun `if the tunnel of a vSIM that is not selected is up, it sends no requests and reconnects the selected vSIM on close`() = runTest {
        val f = fixture(one, two)
        f.session.start()
        settle()
        f.session.disconnect()
        f.session.select(two.id)
        settle()

        // By whatever route, the previous vSIM's tunnel came up after reselecting.
        f.tunnel.connect(one.parseConfig()!!)
        settle()
        assertEquals(ArcConnectionState.CONNECTED, f.tunnel.connectionState.value)
        // From the selected vSIM's view, it is not connected yet.
        assertEquals(ArcConnectionState.DISCONNECTED, f.state.activeConnection.value)
        assertFalse(f.state.isTunnelEstablished())
        assertFalse(f.state.canSend())

        // Does not query the previous vSIM's SIM (does not save a response as the selected vSIM's).
        f.transport.calls.clear()
        f.sim.checkMetadataAccess()
        settle()
        assertTrue(f.transport.calls.isEmpty())

        // Closing the drawer reconnects the selected vSIM.
        f.session.connectIfDown()
        settle()
        assertEquals("up:192.0.2.2", f.events.last { it.startsWith("up:") })
        assertEquals(ArcConnectionState.CONNECTED, f.state.activeConnection.value)
    }

    @Test
    fun `reselecting while the rewrite's reconnect is connecting does not disconnect the chosen vSIM`() = runTest {
        val f = fixture(one, two, fallback = TunnelPlan.Silent)
        f.session.start()
        settle()

        f.session.editServerPeer(endpoint = "192.0.2.9:11010")
        // While the rewrite's reconnect waits for a reply (connecting), open the drawer, reselect, and close it.
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals("up:192.0.2.9", f.events.last { it.startsWith("up:") })
        f.session.disconnect()
        f.session.select(two.id)
        settle()
        f.session.connectIfDown()
        settle()
        assertEquals(two.id, f.vsim.activeId())
        assertEquals("up:192.0.2.2", f.events.last())
    }

    @Test
    fun `reconnects even if saving fails, and shows that it will not persist`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.store.failing = true

        f.session.editServerPeer(endpoint = "192.0.2.9:11010")
        settle()
        assertEquals(EditState.Failure(Problem.ReconnectedNotSaved), f.session.editState.value)
        // For this run, the rewritten one is used
        assertTrue(f.vsim.holdings.value.profiles.single().configText.contains("192.0.2.9:11010"))
        assertEquals("up:192.0.2.9", f.events.last())
    }

    @Test
    fun `a vSIM the storage refused is not registered for this run either, and it returns to the current vSIM`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.store.rejects = { true }
        f.backend.events.clear()

        f.session.onQrScanned(two.configText)
        settle()
        assertEquals(VsimProblem.Rejected, f.session.notices.first())
        assertEquals(listOf(one.id), f.vsim.holdings.value.profiles.map { it.id })
        assertEquals(one.id, f.vsim.activeId())
        assertEquals("up:192.0.2.1", f.events.last())
    }

    @Test
    fun `if the storage refuses, no key-pair-only vSIM is created either`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.store.rejects = { true }

        f.session.createBlank()
        settle()
        assertEquals(EditState.Failure(Problem.VsimRejected), f.session.editState.value)
        assertEquals(listOf(one.id), f.vsim.holdings.value.profiles.map { it.id })
        assertEquals(one.id, f.vsim.activeId())
    }

    @Test
    fun `if the new one after regenerating keys is refused, the old one is put back`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.store.rejects = { it.id != one.id }

        f.session.regenerateKeyPair()
        settle()
        assertEquals(EditState.Failure(Problem.VsimRejected), f.session.editState.value)
        assertEquals(listOf(one.id), f.store.list().map { it.id })
        assertEquals(listOf(one.id), f.vsim.holdings.value.profiles.map { it.id })
    }

    @Test
    fun `even if it cannot be put back, the old one stays for this run`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.store.rejects = { true }

        f.session.regenerateKeyPair()
        settle()
        assertEquals(EditState.Failure(Problem.VsimRejected), f.session.editState.value)
        assertTrue(f.store.list().isEmpty())
        assertEquals(listOf(one.id), f.vsim.holdings.value.profiles.map { it.id })
    }

    @Test
    fun `regenerating keys gives a different id, and the old registration is removed`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()

        f.session.regenerateKeyPair()
        settle()
        val stored = f.store.list().single()
        assertNotEquals(one.id, stored.id)
        assertEquals(stored.id, f.vsim.activeId())
        assertEquals(EditState.Success, f.session.editState.value)
    }

    @Test
    fun `scanning a QR code leaves the current endpoint, registers it, and connects`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.backend.events.clear()

        assertTrue(f.session.onQrScanned(two.configText))
        settle()
        assertEquals(listOf("stop", "down", "up:192.0.2.2"), f.events)
        assertEquals(two.id, f.vsim.activeId())
        assertEquals(2, f.store.list().size)
    }

    @Test
    fun `a QR code that cannot be read as a config is reported once and not kept on screen`() = runTest {
        val f = fixture()
        assertFalse(f.session.onQrScanned(""))
        assertFalse(f.session.onQrScanned("hello"))

        assertEquals(VsimProblem.NotAConfig, f.session.notices.first())
        assertEquals(VsimProblem.NotAConfig, f.session.notices.first())
        assertNull(f.session.problem.value)
        assertTrue(f.events.isEmpty())
    }

    @Test
    fun `a scan failure is also reported once and not kept on screen`() = runTest {
        val f = fixture()
        f.session.onScanFailed(ScannerFailure.OTHER)

        assertEquals(VsimProblem.ScannerFailed(ScannerFailure.OTHER), f.session.notices.first())
        assertNull(f.session.problem.value)
    }

    @Test
    fun `deleting the selected one selects the rest, and connects when the drawer closes`() = runTest {
        val f = fixture(one, two)
        f.session.start()
        settle()
        f.backend.events.clear()

        f.session.remove(one.id)
        settle()
        assertEquals(listOf("stop", "down"), f.events)
        assertEquals(two.id, f.vsim.activeId())

        f.session.connectIfDown()
        settle()
        assertEquals(listOf("stop", "down", "up:192.0.2.2"), f.events)
    }

    @Test
    fun `a key-pair-only vSIM does not start connecting and settles as incomplete`() = runTest {
        val f = fixture(one)
        f.session.start()
        settle()
        f.backend.events.clear()

        f.session.createBlank()
        settle()
        // It leaves the previous endpoint but does not connect to the new one.
        assertEquals("stop", f.events.first())
        assertFalse(f.events.any { it.startsWith("up:") })
        assertFalse(f.backend.isUp())
        assertEquals(ArcConnectionState.INCOMPLETE, f.state.activeConnection.value)
    }
}
