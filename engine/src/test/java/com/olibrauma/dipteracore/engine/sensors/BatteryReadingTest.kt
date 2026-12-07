package com.olibrauma.dipteracore.engine.sensors

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryReadingTest {

    @Test
    fun `the level is converted to a percentage`() {
        assertEquals(40, BatteryReading.of(level = 2, scale = 5, tempTenths = 0, status = -1).percent)
    }

    @Test
    fun `missing values are null`() {
        val r = BatteryReading.of(level = -1, scale = -1, tempTenths = Int.MIN_VALUE, status = -1)
        assertNull(r.percent)
        assertNull(r.temp)
        assertFalse(r.charging)
    }

    @Test
    fun `temperature is in tenths of a degree`() {
        assertEquals(24.5, BatteryReading.of(level = 50, scale = 100, tempTenths = 245, status = -1).temp!!, 0.0)
    }

    @Test
    fun `plugged in at full charge is still charging`() {
        assertTrue(BatteryReading.of(50, 100, 0, BatteryManager.BATTERY_STATUS_CHARGING).charging)
        assertTrue(BatteryReading.of(100, 100, 0, BatteryManager.BATTERY_STATUS_FULL).charging)
        assertFalse(BatteryReading.of(50, 100, 0, BatteryManager.BATTERY_STATUS_DISCHARGING).charging)
    }
}
