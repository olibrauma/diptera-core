package com.olibrauma.dipteracore.engine.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationProviderTest {

    @Test
    fun `GPS if available`() {
        assertEquals("gps", locationProvider(listOf("passive", "network", "fused", "gps"), precise = true))
    }

    @Test
    fun `fused if no GPS`() {
        // The provider list of a Wi-Fi only tablet (measured on a Redmi Pad SE)
        assertEquals("fused", locationProvider(listOf("passive", "network", "fused"), precise = true))
    }

    @Test
    fun `network if no fused either`() {
        assertEquals("network", locationProvider(listOf("passive", "network"), precise = true))
    }

    @Test
    fun `with only approximate location permission, fused or network even with GPS`() {
        assertEquals("fused", locationProvider(listOf("gps", "network", "fused"), precise = false))
        assertEquals("network", locationProvider(listOf("gps", "network"), precise = false))
        assertNull(locationProvider(listOf("gps", "passive"), precise = false))
    }

    @Test
    fun `passive alone does not get a location`() {
        assertNull(locationProvider(listOf("passive"), precise = true))
    }
}
