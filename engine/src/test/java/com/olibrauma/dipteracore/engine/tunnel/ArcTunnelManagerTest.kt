package com.olibrauma.dipteracore.engine.tunnel

import org.junit.Assert.assertFalse
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.launch
import com.wireguard.config.Config
import java.io.BufferedReader
import java.io.StringReader
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Transitions of the tunnel state.
 *
 * Replaces the clock and the backend to reproduce a reply, no reply, and a disconnect right after connecting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArcTunnelManagerTest {

    // The key was generated for this test. It does not belong to a real vSIM.
    private val config: Config = Config.parse(
        BufferedReader(
            StringReader(
                """
                [Interface]
                PrivateKey = tqwlXwerYZpXui7y3L3h6bchRPMYDkLDvV9gorkxT6s=
                Address = 10.0.0.2/32

                [Peer]
                PublicKey = vAtEiRNNtvQtVo2YFaU6ehTJdG/EPoJts1q3NxbSZio=
                AllowedIPs = 100.127.0.0/16
                Endpoint = example.invalid:11010
                """.trimIndent(),
            ),
        ),
    )

    private fun TestScope.manager(backend: (() -> Long) -> FakeTunnelBackend): Pair<ArcTunnelManager, FakeTunnelBackend> {
        val now = { testScheduler.currentTime }
        val fake = backend(now)
        return ArcTunnelManager(fake, clock = now, io = StandardTestDispatcher(testScheduler)) to fake
    }

    @Test
    fun `a disconnect while connecting does not become connected later`() = runTest {
        val (manager, backend) = manager { FakeTunnelBackend(it, TunnelPlan.Live) }
        val connecting = launch { manager.connect(config) }
        advanceTimeBy(100)
        manager.disconnect()
        connecting.join()
        advanceUntilIdle()
        assertEquals(ArcConnectionState.DISCONNECTED, manager.connectionState.value)
        assertFalse(backend.isUp())
        assertEquals("down", backend.events.last())
    }

    @Test
    fun `another connect while connecting leaves it to the later one without writing the earlier result`() = runTest {
        val (manager, backend) = manager { FakeTunnelBackend(it, TunnelPlan.Silent, TunnelPlan.Live) }
        val first = launch { manager.connect(config) }
        advanceTimeBy(100)
        manager.connect(config)
        first.join()
        assertEquals(ArcConnectionState.CONNECTED, manager.connectionState.value)
        assertEquals(2, backend.ups)
    }

    @Test
    fun `a reply means connected`() = runTest {
        val (manager, _) = manager { FakeTunnelBackend(it, TunnelPlan.Live) }
        manager.connect(config)
        assertEquals(ArcConnectionState.CONNECTED, manager.connectionState.value)
        // Even with an early reply, it reports after watching for a collateral disconnect
        assertTrue(testScheduler.currentTime >= ArcTunnelManager.DROP_GRACE_MILLIS)
    }

    @Test
    fun `up with no reply becomes no response after the wait`() = runTest {
        val (manager, _) = manager { FakeTunnelBackend(it, TunnelPlan.Silent) }
        manager.connect(config)
        assertEquals(ArcConnectionState.NO_HANDSHAKE, manager.connectionState.value)
        assertTrue(testScheduler.currentTime >= ArcTunnelManager.HANDSHAKE_TIMEOUT_MILLIS)
    }

    @Test
    fun `reconnects when disconnected right after connecting`() = runTest {
        val (manager, backend) = manager { FakeTunnelBackend(it, TunnelPlan.DropAfter(300), TunnelPlan.Live) }
        manager.connect(config)
        assertEquals(ArcConnectionState.CONNECTED, manager.connectionState.value)
        assertEquals(2, backend.ups)
    }

    @Test
    fun `if disconnects continue, it gives up after the set count and shows unstable`() = runTest {
        val drop = TunnelPlan.DropAfter(300)
        val (manager, backend) = manager { FakeTunnelBackend(it, drop, drop, drop, TunnelPlan.Live) }
        manager.connect(config)
        assertEquals(ArcConnectionState.ERROR, manager.connectionState.value)
        assertEquals(TunnelProblem.Unstable, manager.lastError.value)
        assertEquals(3, backend.ups)
    }

    @Test
    fun `an exception from the connect call is an error right away`() = runTest {
        val (manager, _) = manager { FakeTunnelBackend(it, TunnelPlan.Throw) }
        manager.connect(config)
        assertEquals(ArcConnectionState.ERROR, manager.connectionState.value)
        val problem = manager.lastError.value
        assertTrue(problem is TunnelProblem.ConnectFailed)
        assertEquals("IllegalStateException: boom", (problem as TunnelProblem.ConnectFailed).detail)
    }

    @Test
    fun `without permission to use VPN, it reports no permission (not an error)`() = runTest {
        val (manager, _) = manager { FakeTunnelBackend(it, TunnelPlan.NotPermitted) }
        manager.connect(config)
        assertEquals(ArcConnectionState.NOT_PERMITTED, manager.connectionState.value)
        assertNull(manager.lastError.value)
    }

    @Test
    fun `disconnecting clears the previous failure`() = runTest {
        val (manager, _) = manager { FakeTunnelBackend(it, TunnelPlan.Throw) }
        manager.connect(config)
        manager.disconnect()
        assertEquals(ArcConnectionState.DISCONNECTED, manager.connectionState.value)
        assertNull(manager.lastError.value)
    }

    @Test
    fun `disconnected outside the app after connecting shows disconnected`() = runTest {
        val (manager, fake) = manager { FakeTunnelBackend(it, TunnelPlan.Live) }
        manager.connect(config)
        fake.revoke()
        assertEquals(ArcConnectionState.REVOKED, manager.connectionState.value)
    }

    @Test
    fun `its own disconnect does not show disconnected`() = runTest {
        val (manager, _) = manager { FakeTunnelBackend(it, TunnelPlan.Live) }
        manager.connect(config)
        manager.disconnect()
        assertEquals(ArcConnectionState.DISCONNECTED, manager.connectionState.value)
    }
}
