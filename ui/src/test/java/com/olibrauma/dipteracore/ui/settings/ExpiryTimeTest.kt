package com.olibrauma.dipteracore.ui.settings

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The expiry date and time. **DatePicker returns 00:00 UTC, while the time is about the device's clock.**
 *
 * Adding the two in UTC would put an expiry 9 hours off into Soracom in Japan.
 */
class ExpiryTimeTest {

    private fun utcMidnight(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun `recombines the chosen day and time in the device's time zone`() {
        val millis = toEpochMillis(
            utcMidnight(2026, 9, 20),
            hour = 9,
            minute = 30,
            zone = ZoneId.of("Asia/Tokyo"),
        )
        // 2026/09/20 09:30 JST
        assertEquals(1_789_864_200_000L, millis)
    }

    @Test
    fun `on a UTC device, it is the plain sum`() {
        val millis = toEpochMillis(
            utcMidnight(2026, 9, 20),
            hour = 9,
            minute = 30,
            zone = ZoneOffset.UTC,
        )
        assertEquals(1_789_864_200_000L + 9 * 3_600_000L, millis)
    }
}
