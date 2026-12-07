package com.olibrauma.dipteracore.engine.tunnel

import com.wireguard.config.Config
import com.wireguard.crypto.KeyPair
import java.io.BufferedReader
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Makes the tunnel this app's alone. */
class AppScopeTest {

    private fun config(extra: String = ""): Config = Config.parse(
        BufferedReader(
            StringReader(
                """
                [Interface]
                PrivateKey = ${KeyPair().privateKey.toBase64()}
                Address = 10.0.0.2/32
                MTU = 1280
                $extra

                [Peer]
                PublicKey = ${KeyPair().publicKey.toBase64()}
                AllowedIPs = 100.127.0.0/16
                Endpoint = 192.0.2.1:11010
                """.trimIndent(),
            ),
        ),
    )

    @Test
    fun `routes only this app and keeps the rest`() {
        val original = config()
        val scoped = original.onlyFor("com.example.app")

        assertEquals(setOf("com.example.app"), scoped.getInterface().includedApplications)
        assertTrue(scoped.getInterface().excludedApplications.isEmpty())
        assertEquals(original.getInterface().keyPair.privateKey, scoped.getInterface().keyPair.privateKey)
        assertEquals(original.getInterface().addresses, scoped.getInterface().addresses)
        assertEquals(original.getInterface().mtu, scoped.getInterface().mtu)
        assertEquals(original.peers, scoped.peers)
    }

    @Test
    fun `the app list in the config is discarded`() {
        val excluding = config("ExcludedApplications = com.example.other").onlyFor("com.example.app")
        assertEquals(setOf("com.example.app"), excluding.getInterface().includedApplications)
        assertTrue(excluding.getInterface().excludedApplications.isEmpty())

        val including = config("IncludedApplications = com.example.other").onlyFor("com.example.app")
        assertEquals(setOf("com.example.app"), including.getInterface().includedApplications)
    }
}
