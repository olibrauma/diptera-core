package com.olibrauma.dipteracore.engine.vsim

import com.wireguard.config.Config
import java.io.BufferedReader
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks that replacing only the server (peer) side leaves the device side untouched.
 *
 * Getting this wrong either makes a different vSIM when meaning to update the key (the id changes and registrations
 * multiply), or drops AllowedIPs so packets for Soracom no longer enter the tunnel.
 */
class ArcProfileTest {

    private val original = """
        [Interface]
        PrivateKey = $INTERFACE_PRIVATE_KEY
        Address = 10.0.0.2/32
        DNS = 100.127.0.53

        [Peer]
        PublicKey = $OLD_SERVER_KEY
        AllowedIPs = 100.127.0.0/21, 203.0.113.67/32
        Endpoint = king.arc.soracom.io:11010
        PersistentKeepalive = 25
    """.trimIndent()

    private fun profile() = ArcProfile.from(
        Config.parse(BufferedReader(StringReader(original))),
        nowMillis = 1_700_000_000_000L,
    )

    @Test
    fun `replacing keeps the device side and the id`() {
        val before = profile()
        val after = before.withServerPeer(NEW_SERVER_KEY, "queen.arc.soracom.io:11010")
        assertNotNull(after)

        val config = after!!.parseConfig()!!
        assertEquals(before.id, after.id)
        assertEquals(
            before.parseConfig()!!.getInterface().addresses,
            config.getInterface().addresses,
        )
        assertEquals(
            before.parseConfig()!!.getInterface().keyPair.publicKey,
            config.getInterface().keyPair.publicKey,
        )
    }

    @Test
    fun `the public key and endpoint are swapped`() {
        val config = profile()
            .withServerPeer(NEW_SERVER_KEY, "queen.arc.soracom.io:11010")!!
            .parseConfig()!!
        val peer = config.peers.single()

        assertEquals(NEW_SERVER_KEY, peer.publicKey.toBase64())
        assertEquals("queen.arc.soracom.io:11010", peer.endpoint.get().toString())
    }

    @Test
    fun `AllowedIPs and keepalive are not changed`() {
        val peer = profile()
            .withServerPeer(NEW_SERVER_KEY, null)!!
            .parseConfig()!!
            .peers
            .single()

        assertEquals(2, peer.allowedIps.size)
        assertTrue(peer.allowedIps.any { it.toString() == "203.0.113.67/32" })
        assertEquals(25, peer.persistentKeepalive.get())
        // Items passed as null keep their current values
        assertEquals("king.arc.soracom.io:11010", peer.endpoint.get().toString())
    }

    @Test
    fun `regenerating the key pair does not move the endpoint settings`() {
        val before = profile()
        val after = before.withNewKeyPair()!!
        val peer = after.parseConfig()!!.peers.single()

        assertEquals(OLD_SERVER_KEY, peer.publicKey.toBase64())
        assertEquals("king.arc.soracom.io:11010", peer.endpoint.get().toString())
        assertEquals(2, peer.allowedIps.size)
        assertEquals(25, peer.persistentKeepalive.get())
        // The device side keeps its address and DNS. Only the keys are replaced
        assertEquals(
            before.parseConfig()!!.getInterface().addresses,
            after.parseConfig()!!.getInterface().addresses,
        )
        assertEquals(
            before.parseConfig()!!.getInterface().dnsServers,
            after.parseConfig()!!.getInterface().dnsServers,
        )
    }

    @Test
    fun `regenerating changes the id and carries over the SIM's identity`() {
        val before = profile().copy(simName = "Test SIM", simId = SIM_ID, imsi = IMSI)
        val after = before.withNewKeyPair()!!

        assertNotEquals(before.id, after.id)
        // The id is the interface's public key itself
        assertEquals(
            after.parseConfig()!!.getInterface().keyPair.publicKey.toBase64(),
            after.id,
        )
        // Same SIM, so values attached to the SIM stay
        assertEquals("Test SIM", after.simName)
        assertEquals(SIM_ID, after.simId)
        assertEquals(IMSI, after.imsi)
    }

    @Test
    fun `SIM ID and IMSI can be saved and read back`() {
        val saved = profile().copy(simId = SIM_ID, imsi = IMSI)
        val restored = ArcProfile.fromJson(saved.toJson())!!

        assertEquals(SIM_ID, restored.simId)
        assertEquals(IMSI, restored.imsi)
        // The name is not saved. It is fetched again on the next connection
        assertNull(restored.simName)
    }

    @Test
    fun `not written out before it has been read`() {
        val json = profile().toJson()

        assertTrue(json.isNull("simId"))
        assertTrue(json.isNull("imsi"))
        assertNull(ArcProfile.fromJson(json)!!.simId)
        assertNull(ArcProfile.fromJson(json)!!.imsi)
    }

    @Test
    fun `invalid values do not rewrite`() {
        assertNull(profile().withServerPeer("this is not a key", null))
        assertNull(profile().withServerPeer(null, "no port"))
    }

    @Test
    fun `a key-pair-only vSIM is empty except for one destination`() {
        val blank = ArcProfile.blank(nowMillis = 1_700_000_000_000L)
        val config = blank.parseConfig()!!

        assertEquals(blank.id, config.getInterface().keyPair.publicKey.toBase64())
        assertTrue(config.getInterface().addresses.isEmpty())
        // Automatic is on by default, so the one entry for reading the response is there from the start.
        assertEquals(listOf(ArcProfile.BOOTSTRAP_ALLOWED_IPS), blank.allowedIps())
        assertEquals(ArcProfile.UNSET_PUBLIC_KEY, config.peers.first().publicKey.toBase64())
        assertTrue(config.peers.first().endpoint.isEmpty)
    }

    @Test
    fun `an empty endpoint can be filled in one item at a time`() {
        val blank = ArcProfile.blank(nowMillis = 1_700_000_000_000L)

        // Entering only the endpoint before knowing the public key is accepted (the key stays a placeholder).
        val withEndpoint = blank.withServerPeer(endpoint = "example.invalid:51820")!!
        val peer = withEndpoint.parseConfig()!!.peers.single()
        assertEquals("example.invalid:51820", peer.endpoint.get().toString())
        assertEquals(ArcProfile.UNSET_PUBLIC_KEY, peer.publicKey.toBase64())

        // Adding the key later keeps the destination entered first.
        val filled = withEndpoint.withServerPeer(publicKey = NEW_SERVER_KEY)!!
        val done = filled.parseConfig()!!.peers.single()
        assertEquals(NEW_SERVER_KEY, done.publicKey.toBase64())
        assertEquals("example.invalid:51820", done.endpoint.get().toString())

        // The device's key pair does not change when the endpoint is edited.
        assertEquals(blank.id, filled.id)
    }

    @Test
    fun `starts connecting only with the peer key, destination, device address and AllowedIPs all present`() {
        val blank = ArcProfile.blank(nowMillis = 1_700_000_000_000L)
        val complete = blank
            .withServerPeer(publicKey = NEW_SERVER_KEY, endpoint = "example.invalid:51820")!!
            .withAddresses("10.0.0.9/32")!!
        assertTrue(complete.parseConfig()!!.isComplete())

        assertFalse(blank.parseConfig()!!.isComplete())
        // Missing even one is not enough.
        val noKey = blank.withServerPeer(endpoint = "example.invalid:51820")!!.withAddresses("10.0.0.9/32")!!
        val noEndpoint = blank.withServerPeer(publicKey = NEW_SERVER_KEY)!!.withAddresses("10.0.0.9/32")!!
        val noAddress = blank.withServerPeer(publicKey = NEW_SERVER_KEY, endpoint = "example.invalid:51820")!!
        val noAllowedIps = complete.withServerPeer(allowedIps = emptyList())!!
        for (profile in listOf(noKey, noEndpoint, noAddress, noAllowedIps)) {
            assertFalse(profile.parseConfig()!!.isComplete())
        }
    }

    @Test
    fun `entering the device IP address does not change the key pair`() {
        val blank = ArcProfile.blank(nowMillis = 1_700_000_000_000L)
        val addressed = blank.withAddresses("10.0.0.9/32")!!

        assertEquals(blank.id, addressed.id)
        assertEquals(
            "10.0.0.9/32",
            addressed.parseConfig()!!.getInterface().addresses.single().toString(),
        )
    }

    companion object {
        // Values made for this file. **Never write a real one.** The keys, the assigned address, and the combination
        // with the endpoint can each identify that vSIM. This is a public repository, so do not copy values from a
        // running device.
        private const val INTERFACE_PRIVATE_KEY = "SezUA6iM3gnCPDv0gJknGYDHyRGZ0Ds3LPxGx5sdGSI="
        private const val OLD_SERVER_KEY = "WcclGgaQRv+omE01WQLV5zSgoIRAf8fvFZghujKP7fs="
        private const val NEW_SERVER_KEY = "Gi8N+3X/Ai5S6VUCcZDNOES8LMkjwVoFJKoy7B3iCak="

        // Also made up. Never write a real SIM ID or IMSI
        private const val SIM_ID = "8981100000000000000"
        private const val IMSI = "999999000000000"
    }

    @Test
    fun `AllowedIPs can be removed down to the last one`() {
        val emptied = profile().withServerPeer(allowedIps = emptyList())

        assertEquals(emptyList<String>(), emptied!!.allowedIps())
        // Only the destinations go. The endpoint and the key pair stay.
        assertEquals(profile().id, emptied.id)
        assertEquals(
            profile().parseConfig()!!.peers.first().publicKey,
            emptied.parseConfig()!!.peers.first().publicKey,
        )
    }

    @Test
    fun `AllowedIPs can be read from the saved config`() {
        assertEquals(
            listOf("100.127.0.0/21", "203.0.113.67/32"),
            profile().allowedIps(),
        )
    }

    @Test
    fun `automatic updates are on by default and stay off when turned off`() {
        val on = profile()
        assertTrue(on.autoAllowedIps)
        assertTrue(ArcProfile.fromJson(on.toJson())!!.autoAllowedIps)

        // Also record turning it off. Otherwise it returns to the default the next time it is read.
        val off = on.copy(autoAllowedIps = false)
        assertFalse(ArcProfile.fromJson(off.toJson())!!.autoAllowedIps)
    }

    @Test
    fun `the private key does not appear in the string form`() {
        val profile = testProfile()
        val privateKey = profile.parseConfig()!!.getInterface().keyPair.privateKey.toBase64()
        val text = profile.toString()
        assertFalse(text, privateKey in text)
        assertTrue(text, profile.id in text)
    }
}
