package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How the body and the decision to send change when kinds are deselected.
 *
 * A deselected kind **disappears with its keys.** Filling it with empty values would make it impossible to tell later
 * whether it could not be measured or was chosen not to be sent.
 *
 * **Kinds can be deselected only for [TestDevices.THIS_DEVICE].** While emulating a model, everything that model has
 * is sent, so the selection is ignored ([DeviceModel.effective]). This checks the deselectable case.
 */
class HarvestPayloadSelectionTest {

    private val snapshot = SensorSnapshot(
        lat = 35.0,
        lon = 139.0,
        bat = 80,
        rs = 3,
        temp = 21.5,
        x = 0.1,
        y = 0.2,
        z = 9.8,
    )

    private fun json(selection: SensorSelection) =
        HarvestPayload.toJson(snapshot, selection, TestDevices.THIS_DEVICE)

    @Test
    fun `by default every key is included`() {
        val json = json(SensorSelection.All)

        assertEquals(
            setOf("time", "lat", "lon", "bat", "rs", "temp", "x", "y", "z"),
            json.keys().asSequence().toSet(),
        )
    }

    @Test
    fun `a deselected kind disappears with its keys`() {
        val selection = SensorSelection.All
            .with(SensorKind.LOCATION, false)
            .with(SensorKind.ACCELERATION, false)

        val json = json(selection)

        assertEquals(setOf("time", "bat", "rs", "temp"), json.keys().asSequence().toSet())
    }

    /**
     * The send time belongs to no kind, so it stays even if everything is deselected.
     *
     * **`type` is not added.** 0 (periodic) and 1 (manual) are vocabulary a specific model defines; this device, not
     * emulating it, would be lying if it used them.
     */
    @Test
    fun `time stays even with everything deselected, and type is not added`() {
        val json = json(SensorSelection(emptySet()))

        assertEquals(setOf("time"), json.keys().asSequence().toSet())
    }

    /** If only deselected kinds have values, there is nothing to send. */
    @Test
    fun `does not send if the kept kinds have no values`() {
        val onlyBattery = SensorSnapshot(bat = 80)
        val model = TestDevices.THIS_DEVICE

        assertTrue(model.hasReading(onlyBattery, SensorSelection(setOf(SensorKind.BATTERY))))
        assertFalse(model.hasReading(onlyBattery, SensorSelection(setOf(SensorKind.LOCATION))))
    }

    /** Accuracy and fix time are measured values too. If chosen, their fields appear even without a location. */
    @Test
    fun `sends if only accuracy and fix time have values`() {
        val on = SensorSelection(setOf(SensorKind.LOCATION, SensorKind.ACCURACY, SensorKind.FIX_TIME))
        val model = TestDevices.THIS_DEVICE

        assertTrue(model.hasReading(SensorSnapshot(accuracy = 5.0), on))
        assertTrue(model.hasReading(SensorSnapshot(fixTimeMillis = 1L), on))
    }

    /** With location deselected, the accuracy field does not appear. Sending just because there is a value would leave only the time in the body. */
    @Test
    fun `does not send for values whose fields do not appear`() {
        val noLocation = SensorSelection(setOf(SensorKind.ACCURACY))
        val model = TestDevices.THIS_DEVICE

        assertFalse(model.hasReading(SensorSnapshot(accuracy = 5.0), noLocation))
        assertEquals(setOf("time"), HarvestPayload.toJson(SensorSnapshot(accuracy = 5.0), noLocation, model).keys().asSequence().toSet())
    }

    /** A field with latitude and longitude in whenPresent appears only when both are present. */
    @Test
    fun `follows the model's field conditions`() {
        val model = TestDevices.STAMPED

        assertFalse(model.hasReading(SensorSnapshot(lat = 35.0), SensorSelection.All))
        assertTrue(model.hasReading(SensorSnapshot(lat = 35.0, lon = 139.0), SensorSelection.All))
    }

    /** Items derived from positioning all disappear when location is deselected. */
    @Test
    fun `deselecting location also stops fields derived from positioning`() {
        val full = SensorSnapshot(alt = 1.0, speed = 2.0, bearing = 3.0, accuracy = 4.0, fixTimeMillis = 5L, lux = 6.0)
        val noLocation = SensorSelection(SensorKind.entries.toSet() - SensorKind.LOCATION)

        assertEquals(setOf("time", "lux"), HarvestPayload.toJson(full, noLocation, TestDevices.THIS_DEVICE).keys().asSequence().toSet())
    }

    @Test
    fun `kinds derived from positioning can be chosen only when sending location`() {
        val model = TestDevices.THIS_DEVICE
        val noLocation = SensorSelection(setOf(SensorKind.ALTITUDE))
        val withLocation = noLocation.with(SensorKind.LOCATION, true)

        assertFalse(model.canChoose(SensorKind.ALTITUDE, noLocation))
        assertTrue(model.canChoose(SensorKind.ALTITUDE, withLocation))
        assertTrue(model.canChoose(SensorKind.LOCATION, noLocation))
        assertTrue(model.canChoose(SensorKind.LIGHT, noLocation))
        assertFalse(TestDevices.FIXED.canChoose(SensorKind.LOCATION, withLocation))
    }

    /** The selection is not erased. Selecting location again brings back the previous selection as is. */
    @Test
    fun `selecting location again restores the previous selection`() {
        val model = TestDevices.THIS_DEVICE
        val chosen = SensorSelection(setOf(SensorKind.LOCATION, SensorKind.ALTITUDE))

        assertEquals(emptySet<SensorKind>(), model.effective(chosen.with(SensorKind.LOCATION, false)).enabled)
        assertEquals(chosen.enabled, model.effective(chosen.with(SensorKind.LOCATION, false).with(SensorKind.LOCATION, true)).enabled)
    }

    @Test
    fun `a selection that leaves no kind to send has nothing to send`() {
        val model = TestDevices.THIS_DEVICE

        assertFalse(model.sendsAnything(SensorSelection(emptySet())))
        // Items derived from positioning alone leave nothing, since there is no location.
        assertFalse(model.sendsAnything(SensorSelection(setOf(SensorKind.ACCURACY, SensorKind.FIX_TIME))))
        assertTrue(model.sendsAnything(SensorSelection(setOf(SensorKind.BATTERY))))
        // A model without selection sends its own fields regardless of the selection.
        assertTrue(TestDevices.FIXED.sendsAnything(SensorSelection(emptySet())))
    }
}
