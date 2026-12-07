package com.olibrauma.dipteracore.engine.decision

import com.olibrauma.dipteracore.engine.payload.TestDevices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** If an unusable model is chosen, sending uses the first usable model ([usableModel]). */
class UsableModelTest {

    private val models = listOf(TestDevices.FIXED, TestDevices.STAMPED, TestDevices.THIS_DEVICE)

    @Test
    fun `a usable model stays as is`() {
        assertSame(TestDevices.FIXED, usableModel(TestDevices.FIXED, emptySet(), models))
        assertSame(TestDevices.FIXED, usableModel(TestDevices.FIXED, setOf("stamped"), models))
    }

    @Test
    fun `an unusable model becomes the first usable model`() {
        val locked = setOf("fixed", "stamped")
        assertSame(TestDevices.THIS_DEVICE, usableModel(TestDevices.FIXED, locked, models))
        assertSame(TestDevices.THIS_DEVICE, usableModel(TestDevices.STAMPED, locked, models))
    }

    @Test
    fun `if none is usable, the chosen one stays`() {
        val locked = models.map { it.id }.toSet()
        assertSame(TestDevices.STAMPED, usableModel(TestDevices.STAMPED, locked, models))
    }
}

/** Each model's [Availability] ([modelAvailability]). */
class ModelAvailabilityTest {

    private val models = listOf(TestDevices.FIXED, TestDevices.THIS_DEVICE)

    @Test
    fun `locked models can be unlocked by the edition, and the rest are usable`() {
        val map = modelAvailability(models, setOf(TestDevices.FIXED.id))
        assertEquals(Availability.UNLOCKABLE, map.getValue(TestDevices.FIXED.id))
        assertEquals(Availability.AVAILABLE, map.getValue(TestDevices.THIS_DEVICE.id))
    }
}
