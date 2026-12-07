package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether the body comes out as the definition file says.
 *
 * The models are fictional ones for tests only ([TestDevices.FIXED], [TestDevices.STAMPED]) and this device. Whether a
 * copy of a real model matches its spec is checked by the app that owns that definition.
 */
class HarvestPayloadTest {

    /** A snapshot neither fully charged nor charging, with values for every model. */
    private val reading = SensorSnapshot(
        lat = 35.681236,
        lon = 139.767125,
        bat = 80,
        charging = false,
        rs = 3,
        temp = 24.5,
        // A phone lying flat. Android returns m/s².
        x = 0.0,
        y = 0.0,
        z = 9.80665,
        accuracy = 12.4,
        type = 0,
    )

    private fun json(model: DeviceModel, snapshot: SensorSnapshot = reading): JSONObject =
        HarvestPayload.toJson(snapshot, SensorSelection.All, model)

    @Test
    fun `the definition names the keys and the scales`() {
        val j = json(TestDevices.FIXED)
        assertEquals(35.681236, j.getDouble("la"), 1e-9)
        assertEquals(139.767125, j.getDouble("lo"), 1e-9)
        // battery_step is a step from 1 to 3, not a percentage
        assertEquals(3, j.getInt("b"))
        assertEquals(24.5, j.getDouble("t"), 1e-9)
        // milli_g is mG, not m/s²
        assertEquals(1000, j.getInt("az"))
        assertEquals(0, j.getInt("k"))
        // Fields not in the definition are not sent, even if measured
        assertFalse(j.has("rs"))
        assertFalse(j.has("lat"))
    }

    /**
     * The timestamp is built from the given time. 1970-01-01T00:02:03.456Z is 09:02:03 in Japan time.
     * The last two digits are hundredths of a second. Without a fix time, it is filled with the send time (fallback).
     */
    @Test
    fun `time patterns stamp the given time`() {
        val at = 123_456L
        val j = HarvestPayload.toJson(reading, SensorSelection.All, TestDevices.STAMPED, sentAt = at)
        assertEquals("010109020345", j.getString("at"))
        assertEquals("00020345", j.getString("fix"))
    }

    @Test
    fun `custom carries the given time`() {
        val at = 1_780_000_000_123L
        assertEquals(at, HarvestPayload.toJson(reading, model = TestDevices.THIS_DEVICE, sentAt = at).getLong("time"))
    }

    @Test
    fun `sign splits off the coordinates`() {
        val j = json(TestDevices.STAMPED)
        assertEquals(1, j.getInt("k"))
        assertEquals(3, j.getInt("b"))
        // A value that shows it passed the parser, so this side, sending JSON directly, cannot have it
        assertFalse(j.has("binaryParserEnabled"))
        assertEquals(35.681236, j.getDouble("la"), 1e-9)
        assertEquals("N", j.getString("ns"))
        assertEquals("E", j.getString("ew"))
        // Rounded with round
        assertEquals(12, j.getInt("r"))
    }

    @Test
    fun `southern and western coordinates flip the indicators`() {
        val j = json(TestDevices.STAMPED, reading.copy(lat = -33.865143, lon = -151.209900))
        assertEquals(33.865143, j.getDouble("la"), 1e-9)
        assertEquals("S", j.getString("ns"))
        assertEquals(151.209900, j.getDouble("lo"), 1e-9)
        assertEquals("W", j.getString("ew"))
    }

    @Test
    fun `charging takes the value the definition names`() {
        val charging = reading.copy(charging = true)
        assertEquals(-1, json(TestDevices.FIXED, charging).getInt("b"))
        assertEquals(128, json(TestDevices.STAMPED, charging).getInt("b"))
        assertEquals(-1, json(TestDevices.THIS_DEVICE, charging).getInt("bat"))
    }

    /** Out-of-range values are clamped to the definition's min and max. */
    @Test
    fun `values are clamped to the defined range`() {
        val j = json(TestDevices.FIXED, reading.copy(z = 9.80665 * 100))
        assertEquals(8128, j.getInt("az"))
    }

    /** This device adds the time. A fictional model does not, unless it defines a time field. */
    @Test
    fun `only models that define a time stamp the payload`() {
        assertTrue(json(TestDevices.THIS_DEVICE).has("time"))
        assertFalse(json(TestDevices.FIXED).has("time"))
        assertTrue(json(TestDevices.STAMPED).has("at"))
    }

    /** This device reports the battery as a percentage. */
    @Test
    fun `custom keeps the percentage`() {
        assertEquals(80, json(TestDevices.THIS_DEVICE).getInt("bat"))
    }

    @Test
    fun `a model that is not choosable ignores the selection`() {
        val without = SensorSelection(setOf(SensorKind.LOCATION))
        val j = HarvestPayload.toJson(reading, without, TestDevices.FIXED)
        // Even if deselected, a model without selection sends everything it has
        assertTrue(j.has("la"))
        assertTrue(j.has("b"))
        assertTrue(j.has("t"))
    }
}
