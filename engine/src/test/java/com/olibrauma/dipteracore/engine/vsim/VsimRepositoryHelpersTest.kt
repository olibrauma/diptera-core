package com.olibrauma.dipteracore.engine.vsim

import org.junit.Assert.assertEquals
import org.junit.Test

class VsimRepositoryHelpersTest {

    private fun profile(id: String, name: String? = null) = ArcProfile(
        id = id,
        configText = "",
        simName = name,
        simId = null,
        imsi = null,
        operatorId = null,
        addedAtMillis = 0L,
    )

    @Test
    fun `the same id is replaced in place`() {
        val list = listOf(profile("a"), profile("b"), profile("c"))
        val updated = list.upsert(profile("b", name = "Renamed"))
        assertEquals(listOf("a", "b", "c"), updated.map { it.id })
        assertEquals("Renamed", updated[1].simName)
    }

    @Test
    fun `a new id is appended`() {
        assertEquals(listOf("a", "z"), listOf(profile("a")).upsert(profile("z")).map { it.id })
    }

    @Test
    fun `empty identifiers do not erase current values`() {
        val known = profile("a").copy(simId = "8981", imsi = "4401", operatorId = "OP1")
        assertEquals(known, known.withIdentity(simId = "", imsi = null, operatorId = " "))
    }

    @Test
    fun `fills in identifiers read`() {
        val filled = profile("a").withIdentity(simId = "8981", imsi = "4401", operatorId = null)
        assertEquals("8981", filled.simId)
        assertEquals("4401", filled.imsi)
        assertEquals(null, filled.operatorId)
    }

    @Test
    fun `if the operator changes by transfer, the read value replaces it`() {
        val known = profile("a").copy(simId = "8981", imsi = "4401", operatorId = "OP1")
        assertEquals("OP2", known.withIdentity(simId = "8981", imsi = "4401", operatorId = "OP2").operatorId)
    }

    @Test
    fun `a rescanned QR code replaces only the connection config and carries over device values`() {
        val previous = profile("a", name = "Vehicle").copy(
            simId = "8981", imsi = "4401", operatorId = "OP1", addedAtMillis = 100, autoAllowedIps = false,
        )
        val rescanned = profile("a").copy(configText = "new", addedAtMillis = 200).keepingDeviceFieldsOf(previous)
        assertEquals(previous.copy(configText = "new"), rescanned)
    }

    @Test
    fun `a first QR code is used as is`() {
        val scanned = profile("a")
        assertEquals(scanned, scanned.keepingDeviceFieldsOf(null))
    }

    @Test
    fun `even when read again, names fetched during this run stay`() {
        val stored = listOf(profile("a"), profile("b"))
        val held = listOf(profile("a", name = "Vehicle"), profile("c", name = "Deleted"))
        val reloaded = stored.keepingSessionNames(held)
        assertEquals(listOf("Vehicle", null), reloaded.map { it.simName })
    }
}
