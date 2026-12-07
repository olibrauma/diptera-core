package com.olibrauma.dipteracore.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.olibrauma.dipteracore.engine.payload.DeviceCatalog
import com.olibrauma.dipteracore.engine.sensors.SensorFeed
import com.olibrauma.dipteracore.engine.sensors.SensorNeeds
import com.olibrauma.dipteracore.engine.sensors.SensorRepository
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks that only work on a device: reading assets and subscribing to Android sensors.
 *
 * Location needs a permission, so it is not covered here (unit tests check that a subscription without it gives no location).
 */
@RunWith(AndroidJUnit4::class)
class OnDeviceTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theDeviceDefinitionsAreReadOncePerProcess() {
        val first = DeviceCatalog.load(context)
        assertTrue(first.models.isNotEmpty())
        assertSame(first, DeviceCatalog.load(context))
    }

    @Test
    fun theBatteryIsReadOnStartAndForgottenOnStop() {
        val sensors = SensorRepository(context)
        // Subscribe on the main thread (as the sending loop does). Battery reads the last broadcast value right at the start.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            sensors.start(SensorNeeds(feeds = setOf(SensorFeed.BATTERY), continuousLocation = false))
        }
        assertNotNull(sensors.snapshot.value.bat)
        // With location turned off, there is nothing to measure before sending.
        assertEquals(0L, sensors.preparationMillis)

        InstrumentationRegistry.getInstrumentation().runOnMainSync { sensors.stop() }
        assertEquals(SensorSnapshot(), sensors.snapshot.value)
    }
}
