package com.olibrauma.dipteracore.engine.sending

import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.payload.TestDevices
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What one send sends. **Adjusted to the model, and not sent if empty.** */
class ReportPlanTest {

    private val model = TestDevices.FIXED

    @Test
    fun `does not send if only kinds the model lacks arrived`() {
        // FIXED has no brightness field
        val plan = planReport(SensorSnapshot(lux = 300.0), model, SensorSelection.All, PayloadFormat.JSON, Protocol.UDP)
        assertNull(plan)
    }

    @Test
    fun `formats and protocols the model cannot use fall back to the model's defaults`() {
        val plan = planReport(SensorSnapshot(bat = 80), model, SensorSelection.All, PayloadFormat.BINARY, Protocol.TCP)
        assertEquals(PayloadFormat.JSON, plan?.format)
        assertEquals(Protocol.UDP, plan?.protocol)
    }

    @Test
    fun `usable formats and protocols stay as chosen`() {
        val plan = planReport(SensorSnapshot(bat = 80), model, SensorSelection.All, PayloadFormat.CBOR, Protocol.HTTP)
        assertEquals(PayloadFormat.CBOR, plan?.format)
        assertEquals(Protocol.HTTP, plan?.protocol)
    }
}
