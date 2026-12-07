package com.olibrauma.dipteracore.engine.sim

import com.olibrauma.dipteracore.engine.state.TestAppState
import com.olibrauma.dipteracore.engine.problem.EditState
import com.olibrauma.dipteracore.engine.problem.Problem
import com.olibrauma.dipteracore.engine.settle
import com.olibrauma.dipteracore.engine.metadata.FakeMetadataTransport
import com.olibrauma.dipteracore.engine.metadata.MetadataClient
import com.olibrauma.dipteracore.engine.metadata.MetadataResult
import com.olibrauma.dipteracore.engine.tunnel.ArcConnectionState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What is learned by querying about the SIM. **Sent only when allowed; the previous SIM's responses are discarded.**
 *
 * The metadata service is a fake ([FakeMetadataTransport]) that decides what each endpoint returns.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SimRepositoryTest {

    private class Fixture(test: TestScope) {
        val transport = FakeMetadataTransport()
        val connection = MutableStateFlow(ArcConnectionState.CONNECTED)
        var active: String? = "p1"
        val identities = mutableListOf<List<String?>>()
        val names = mutableListOf<Pair<String, String>>()
        private val client = MetadataClient(transport)
        val known = SimKnowledge()
        val facts = TestAppState(connection, known.access, test.backgroundScope)
        val sim = SimRepository(
            client = client,
            known = known,
            scope = test.backgroundScope,
            gate = facts.state.simGate,
            activeProfileId = { active },
            default = StandardTestDispatcher(test.testScheduler),
        )

        val editor = SimEditor(client, sim, test.backgroundScope)

        init {
            // What was read is notified by a Flow. Start collecting right away so nothing is missed.
            test.backgroundScope.launch(UnconfinedTestDispatcher(test.testScheduler)) {
                sim.observations.collect {
                    when (it) {
                        is SimObservation.Identity -> identities += listOf(it.profileId, it.simId, it.imsi, it.operatorId)
                        is SimObservation.Name -> names += it.profileId to it.name
                    }
                }
            }
        }
    }

    private val subscriber = """
        {"simId":"8900000000000000001","imsi":"001010000000001","operatorId":"OP0000000001",
         "groupId":"g-1","tags":{"name":"Vehicle"}}
    """.trimIndent()

    @Test
    fun `when readable it is OK, and the identity is captured`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.sim.checkMetadataAccess()
        settle()
        assertEquals(MetadataAccess.OK, f.sim.access.value)
        assertEquals("8900000000000000001", f.sim.info.value?.simId)
        assertEquals(listOf("p1", "8900000000000000001", "001010000000001", "OP0000000001"), f.identities.single())
    }

    @Test
    fun `a 405 on write means read only`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.transport.respond("POST /v1/subscriber/downlink/ping", MetadataResult.Failure("HTTP 405", 405))
        f.sim.checkMetadataAccess()
        settle()
        assertEquals(MetadataAccess.READ_ONLY, f.sim.access.value)
    }

    @Test
    fun `with no group, the IMSI is captured from the refusal message`() = runTest {
        val f = Fixture(this)
        f.transport.respond(
            "GET /v1/subscriber",
            MetadataResult.Failure("HTTP 400 Group Configuration for 001010000000002 not found", 400),
        )
        f.sim.checkMetadataAccess()
        settle()
        assertEquals(MetadataAccess.NO_GROUP, f.sim.access.value)
        assertEquals("001010000000002", f.sim.imsi.value)
        assertEquals(listOf("p1", null, "001010000000002", null), f.identities.single())
    }

    @Test
    fun `if the endpoint changes before the reply, the response is discarded`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.transport.hold("GET /v1/subscriber")
        f.sim.loadSimInfo()
        runCurrent()
        assertEquals(EditState.Running, f.sim.simInfoState.value)

        f.sim.forget()
        f.transport.release("GET /v1/subscriber")
        settle()

        assertNull(f.sim.info.value)
        assertEquals(EditState.Idle, f.sim.simInfoState.value)
    }

    @Test
    fun `even if the endpoint changes while waiting for the check's reply, the new SIM's check starts`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.transport.hold("GET /v1/subscriber")
        f.sim.checkMetadataAccess()
        runCurrent()
        assertTrue(f.sim.metadataChecking.value)

        f.sim.forget()
        assertFalse(f.sim.metadataChecking.value)
        f.active = "p2"
        f.transport.release("GET /v1/subscriber")
        f.sim.checkMetadataAccess()
        settle()
        assertEquals(MetadataAccess.OK, f.sim.access.value)
        assertFalse(f.sim.metadataChecking.value)
    }

    @Test
    fun `when unreachable, it does not send and shows not connected`() = runTest {
        val f = Fixture(this)
        f.connection.value = ArcConnectionState.NO_HANDSHAKE
        runCurrent()
        f.sim.loadSessionEvents()
        assertEquals(EditState.Offline, f.sim.sessionEventsState.value)
        assertTrue(f.transport.calls.isEmpty())
    }

    @Test
    fun `with no vSIM, it does not send and does not keep waiting`() = runTest {
        val f = Fixture(this)
        // Whether there is a vSIM is decided by one decision input (AppState) only.
        f.facts.removeVsim()
        f.active = null
        f.sim.loadSimInfo()
        f.sim.checkMetadataAccess()
        assertEquals(EditState.Idle, f.sim.simInfoState.value)
        assertTrue(f.transport.calls.isEmpty())
    }

    @Test
    fun `reading from the identity screen captures as much as the check`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.sim.loadSimInfo()
        settle()
        assertEquals(EditState.Idle, f.sim.simInfoState.value)
        assertEquals(listOf("p1", "8900000000000000001", "001010000000001", "OP0000000001"), f.identities.single())
    }

    @Test
    fun `when a rewrite goes through, the identity is read again`() = runTest {
        val f = Fixture(this)
        f.transport.respond("PUT /v1/subscriber/tags", MetadataResult.Success(""))
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.editor.updateName("Vehicle")
        settle()
        assertEquals(EditState.Success, f.editor.editState.value)
        assertEquals(listOf("PUT /v1/subscriber/tags", "GET /v1/subscriber"), f.transport.calls)
        // The name read again becomes that vSIM's display name
        assertEquals(listOf("p1" to "Vehicle"), f.names)
    }

    @Test
    fun `when a rewrite is refused, it shows refused`() = runTest {
        val f = Fixture(this)
        f.transport.respond("PUT /v1/subscriber/tags", MetadataResult.Failure("HTTP 405", 405))
        f.editor.updateName("Vehicle")
        settle()
        assertEquals(EditState.Failure(Problem.Soracom("HTTP 405", 405)), f.editor.editState.value)
        assertEquals(listOf("PUT /v1/subscriber/tags"), f.transport.calls)
    }

    @Test
    fun `right after connecting it fetches the name and remembers reaching it`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.sim.probeAfterConnect("p1")
        settle()
        assertEquals(listOf("p1" to "Vehicle"), f.names)
        assertTrue(f.sim.reachable.value)
    }

    @Test
    fun `if reselected after the request, the name is not applied`() = runTest {
        val f = Fixture(this)
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))
        f.active = "p2"
        f.sim.probeAfterConnect("p1")
        settle()
        assertTrue(f.names.isEmpty())
    }

    @Test
    fun `when blocked by the group settings, it does not read and only rechecks reachability`() = runTest {
        val f = Fixture(this)
        f.known.setAccess(f.known.currentEpoch(), MetadataAccess.DISABLED)
        // After fixing the settings. Rechecking shows it can read.
        f.transport.respond("GET /v1/subscriber", MetadataResult.Success(subscriber))

        f.sim.loadSessionEvents()
        settle()
        assertEquals(EditState.Failure(Problem.NotServed), f.sim.sessionEventsState.value)
        assertTrue(f.transport.calls.none { it.contains("events") })
        // The recheck shows the block is lifted. The screen sees this and reads again.
        assertEquals(MetadataAccess.OK, f.sim.access.value)
    }
}
