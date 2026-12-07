package com.olibrauma.dipteracore.ui.settings

import com.olibrauma.dipteracore.engine.sim.ArcConnectionInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.olibrauma.dipteracore.ui.viewmodel.StoredPeer

/**
 * Deciding whether it is safe to state "the saved routes differ from what Soracom returns".
 *
 * Shown by mistake, it makes the user doubt a tunnel that is working fine. In particular, it must not say "different"
 * when Soracom's side could not be read (tunnel down, metadata service disabled). That is only unknown, not different.
 */
class AllowedIpsMismatchTest {

    private val stored = StoredPeer(
        publicKey = SERVER_KEY,
        endpoint = "king.arc.soracom.io:11010",
        interfacePublicKey = CLIENT_KEY,
        addresses = "10.0.0.2/32",
        allowedIps = listOf("100.127.0.0/21"),
    )

    private fun reported(
        serverPublicKey: String? = SERVER_KEY,
        serverEndpoint: String? = "king.arc.soracom.io:11010",
        allowedIps: List<String> = listOf("100.127.0.0/21"),
    ) = ArcConnectionInfo(
        ueIpAddress = "10.0.0.2",
        dnsServers = listOf("100.127.0.53"),
        sessionId = "01TESTSESSION00000000000000",
        gatewayPublicIpAddress = "203.0.113.1",
        gatewayPrivateIpAddress = null,
        vpgId = null,
        region = "ap-northeast-1",
        online = true,
        lastUpdatedAtMillis = 1_700_000_000_000L,
        serverEndpoint = serverEndpoint,
        serverPublicKey = serverPublicKey,
        clientPublicKey = CLIENT_KEY,
        allowedIps = allowedIps,
    )

    @Test
    fun `not shown when the same`() {
        assertFalse(routesDiffer(stored, reported()))
    }

    @Test
    fun `only a different order is the same`() {
        val two = stored.copy(allowedIps = listOf("100.127.0.0/21", "203.0.113.67/32"))
        val shuffled = listOf("203.0.113.67/32", "100.127.0.0/21")
        assertFalse(routesDiffer(two, reported(allowedIps = shuffled)))
    }

    @Test
    fun `shown when the response has more`() {
        assertTrue(routesDiffer(stored, reported(allowedIps = listOf("100.127.0.0/21", "10.0.0.0/8"))))
    }

    @Test
    fun `shown when the saved side has one added by hand`() {
        val extra = stored.copy(allowedIps = stored.allowedIps + "192.168.0.0/16")
        assertTrue(routesDiffer(extra, reported()))
    }

    @Test
    fun `not shown when the response is empty`() {
        // It may just not have been read. It must not be read as "all gone".
        assertFalse(routesDiffer(stored, reported(allowedIps = emptyList())))
    }

    @Test
    fun `not shown when not read`() {
        assertFalse(routesDiffer(stored, null))
        assertFalse(routesDiffer(null, reported()))
    }

    companion object {
        // Values made for this file. **Never write a real one.** The keys, the assigned address, and the combination
        // with the endpoint can each identify that vSIM. This is a public repository, so do not copy values from a
        // running device.
        private const val SERVER_KEY = "AXPeN/baaXVnnv3VCDZlmZOrxKd4bpbaLyyZ8csSh9w="
        private const val CLIENT_KEY = "ie0himUu7ClT9sP76WBuMWoJggojM695q94PL7xEdeE="
    }
}
