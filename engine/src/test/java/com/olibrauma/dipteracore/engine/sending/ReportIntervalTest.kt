package com.olibrauma.dipteracore.engine.sending

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Converting the send interval to hours, minutes and seconds for display. */
class ReportIntervalTest {

    private fun seconds(n: Long) = TimeUnit.SECONDS.toMillis(n)

    /** The conversion shown below the field. Zero units are dropped. */
    @Test
    fun `the parts split the way they read`() {
        assertEquals(HourMinuteSecond(0, 0, 10), HourMinuteSecond.of(seconds(10)))
        assertEquals(HourMinuteSecond(0, 1, 30), HourMinuteSecond.of(seconds(90)))
        assertEquals(HourMinuteSecond(1, 0, 0), HourMinuteSecond.of(seconds(3600)))
        assertEquals(HourMinuteSecond(24, 0, 0), HourMinuteSecond.of(seconds(86_400)))
    }
}
