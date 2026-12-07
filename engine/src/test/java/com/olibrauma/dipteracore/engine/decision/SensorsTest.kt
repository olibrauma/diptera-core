package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.payload.SensorKind
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.payload.TestDevices
import com.olibrauma.dipteracore.engine.sensors.SensorFeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What to subscribe while sending ([sensorNeeds]). */
class SensorsTest {

    private val model = TestDevices.THIS_DEVICE

    @Test
    fun `subscribes only to sensors of the items sent`() {
        val selection = SensorSelection(setOf(SensorKind.TEMPERATURE, SensorKind.LIGHT))
        assertEquals(setOf(SensorFeed.BATTERY, SensorFeed.LIGHT), sensorNeeds(model, selection, 10_000L).feeds)
    }

    @Test
    fun `without location, location is not subscribed even if items derived from positioning are chosen`() {
        val selection = SensorSelection(setOf(SensorKind.ALTITUDE, SensorKind.ACCELERATION))
        assertEquals(setOf(SensorFeed.ACCELERATION), sensorNeeds(model, selection, 10_000L).feeds)
    }

    @Test
    fun `location stays subscribed at intervals of 1 minute or less, and is measured right before sending if longer`() {
        val selection = SensorSelection(setOf(SensorKind.LOCATION))
        assertTrue(SensorFeed.LOCATION in sensorNeeds(model, selection, 60_000L).feeds)
        assertTrue(sensorNeeds(model, selection, 60_000L).continuousLocation)
        assertFalse(sensorNeeds(model, selection, 60_001L).continuousLocation)
    }
}
