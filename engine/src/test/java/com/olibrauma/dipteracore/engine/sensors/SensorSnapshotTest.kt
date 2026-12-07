package com.olibrauma.dipteracore.engine.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorSnapshotTest {

    @Test
    fun `type alone is not a measured value`() {
        // type is a constant always added. Counting it would send empty records.
        assertFalse(SensorSnapshot(type = 1).hasReading)
    }

    @Test
    fun `acceleration counts as arrived if even one axis came`() {
        // On a still device, 0 is the correct value. Telling it apart from null is the point here.
        assertFalse(SensorSnapshot(bat = 100).hasAcceleration)
        assertTrue(SensorSnapshot(x = 0.0).hasAcceleration)
    }

    @Test
    fun `sends if any one value arrived`() {
        assertTrue(SensorSnapshot(bat = 100).hasReading)
        assertTrue(SensorSnapshot(lat = 35.68).hasReading)
        assertTrue(SensorSnapshot(z = 0.0).hasReading)
    }

    @Test
    fun `location is replaced per fix, leaving no values from the previous fix`() {
        val before = SensorSnapshot(lat = 1.0, lon = 2.0, alt = 30.0, bearing = 90.0, bat = 80)
        val after = before.withFix(Fix(lat = 3.0, lon = 4.0, timeMillis = 1_000L))
        assertEquals(SensorSnapshot(lat = 3.0, lon = 4.0, fixTimeMillis = 1_000L, bat = 80), after)
    }

    @Test
    fun `missing acceleration axes are null`() {
        val after = SensorSnapshot().withAcceleration(floatArrayOf(0f, 9.5f))
        assertEquals(0.0, after.x!!, 0.0)
        assertEquals(9.5, after.y!!, 0.0)
        assertNull(after.z)
    }

    @Test
    fun `the latest location is the newest one`() {
        val old = Fix(lat = 1.0, lon = 1.0, timeMillis = 1_000L)
        val new = Fix(lat = 2.0, lon = 2.0, timeMillis = 2_000L)
        assertEquals(new, freshestFix(listOf(old, new), now = FixClock(wallMillis = 2_500L, elapsedMillis = 0L), maxAgeMillis = 1_000L))
    }

    @Test
    fun `locations too old or of unknown time are not used`() {
        val stale = Fix(lat = 1.0, lon = 1.0, timeMillis = 1_000L)
        assertNull(freshestFix(listOf(stale), now = FixClock(wallMillis = 3_000L, elapsedMillis = 0L), maxAgeMillis = 1_000L))
        assertNull(freshestFix(listOf(Fix(lat = 1.0, lon = 1.0)), now = FixClock(wallMillis = 0L, elapsedMillis = 0L), maxAgeMillis = 1_000L))
        assertNull(freshestFix(emptyList(), now = FixClock(wallMillis = 0L, elapsedMillis = 0L), maxAgeMillis = 1_000L))
    }

    @Test
    fun `right before sending, old locations and those of unknown time are excluded and other values kept`() {
        val fresh = SensorSnapshot(bat = 80).withFix(Fix(lat = 1.0, lon = 2.0, alt = 3.0, timeMillis = 2_000L))
        assertEquals(fresh, fresh.withoutStaleFix(now = FixClock(wallMillis = 2_500L, elapsedMillis = 0L), maxAgeMillis = 1_000L))

        val dropped = fresh.withoutStaleFix(now = FixClock(wallMillis = 3_500L, elapsedMillis = 0L), maxAgeMillis = 1_000L)
        assertEquals(SensorSnapshot(bat = 80), dropped)

        val untimed = SensorSnapshot(bat = 80).withFix(Fix(lat = 1.0, lon = 2.0))
        assertEquals(SensorSnapshot(bat = 80), untimed.withoutStaleFix(now = FixClock(wallMillis = 0L, elapsedMillis = 0L), maxAgeMillis = 1_000L))
    }

    @Test
    fun `age is compared by elapsed time since boot when available (unaffected by device clock drift)`() {
        // Even with the device clock an hour ahead, by elapsed time it is a fix from 1 second ago.
        val now = FixClock(wallMillis = 2_000L + 3_600_000L, elapsedMillis = 11_000L)
        val fix = Fix(lat = 1.0, lon = 2.0, timeMillis = 2_000L, elapsedMillis = 10_000L)
        val fresh = SensorSnapshot().withFix(fix)
        assertEquals(fresh, fresh.withoutStaleFix(now, maxAgeMillis = 5_000L))
        assertEquals(fix, freshestFix(listOf(fix), now, maxAgeMillis = 5_000L))

        val later = now.copy(elapsedMillis = 20_000L)
        assertEquals(SensorSnapshot(), fresh.withoutStaleFix(later, maxAgeMillis = 5_000L))
    }
}
