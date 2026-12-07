package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Whether the bytes and the format string pasted into the group **describe the same layout.**
 *
 * If they drift, the pasted string is accepted but the resulting JSON is wrong; Soracom does not doubt the bytes, so
 * there is no clue to notice it.
 *
 * The model is a fictional one for tests only ([TestDevices.STAMPED]). Whether a real model's layout matches the
 * product's description is checked by the app that owns that definition.
 */
class BinaryPayloadTest {

    private val reading = SensorSnapshot(
        lat = 35.681236,
        lon = 139.767125,
        bat = 80,
        charging = false,
        rs = 3,
        temp = 24.5,
        x = 0.0,
        y = 0.0,
        z = 9.80665,
        type = 0,
    )

    /** The format string is the definition's binary, in order, as `key::type`. */
    @Test
    fun `the format follows the definition`() {
        assertEquals(
            "k::int:8 fix::char:8 la::float:64:little-endian ns::char:1 " +
                "lo::float:64:little-endian ew::char:1 r::uint:16:little-endian " +
                "b::uint:8 at::char:12",
            BinaryPayload.format(TestDevices.STAMPED),
        )
        assertEquals(42, BinaryPayload.size(TestDevices.STAMPED))
    }

    /**
     * **`hundredths` puts hundredths of a second in the last two digits.**
     */
    @Test
    fun `the stamps carry hundredths`() {
        // A fix at 12:34:56.78 (UTC)
        val fixedAt = 1_600_000_496_780L
        val bytes = BinaryPayload.encode(
            reading.copy(accuracy = 12.4, fixTimeMillis = fixedAt),
            SensorSelection.All,
            TestDevices.STAMPED,
        )
        val locData = String(bytes, 1, 8, Charsets.US_ASCII)
        assertEquals("78", locData.takeLast(2))
        assertEquals(java.text.SimpleDateFormat("HHmmss", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(fixedAt), locData.take(6))
    }

    /** **Sent as ASCII digits regardless of the device language.** In Arabic and others, the default locale's format uses other digits. */
    @Test
    fun `the hundredths are ASCII digits in any locale`() {
        val saved = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            assertEquals("78", hundredths(1_600_000_496_780L))
        } finally {
            java.util.Locale.setDefault(saved)
        }
    }

    @Test
    fun `the bytes sit where the format says`() {
        val bytes = BinaryPayload.encode(
            reading.copy(accuracy = 12.4),
            SensorSelection.All,
            TestDevices.STAMPED,
        )
        val b = ByteBuffer.wrap(bytes)

        assertEquals(1, b.get().toInt())
        // The time is ASCII characters, not a number
        val locData = ByteArray(8).also { b.get(it) }.toString(Charsets.US_ASCII)
        assertEquals(8, locData.length)
        assertTrue(locData.all { it.isDigit() })

        // Latitude and longitude are little-endian float64; the values are absolute
        b.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(35.681236, b.double, 1e-9)
        b.order(ByteOrder.BIG_ENDIAN)
        assertEquals('N'.code, b.get().toInt())
        b.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(139.767125, b.double, 1e-9)
        b.order(ByteOrder.BIG_ENDIAN)
        assertEquals('E'.code, b.get().toInt())

        b.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(12, b.short.toInt())
        b.order(ByteOrder.BIG_ENDIAN)
        assertEquals(3, b.get().toInt())

        val timestamp = ByteArray(12).also { b.get(it) }.toString(Charsets.US_ASCII)
        assertEquals(12, timestamp.length)
        assertTrue(timestamp.all { it.isDigit() })
    }

    /** In the southern and western hemispheres, the sign is split from the value into one character. */
    @Test
    fun `the sign becomes a letter`() {
        val bytes = BinaryPayload.encode(
            reading.copy(lat = -33.865143, lon = -151.209900),
            SensorSelection.All,
            TestDevices.STAMPED,
        )
        val b = ByteBuffer.wrap(bytes)
        b.position(9)
        b.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(33.865143, b.double, 1e-9)
        b.order(ByteOrder.BIG_ENDIAN)
        assertEquals('S'.code, b.get().toInt())
        b.order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(151.209900, b.double, 1e-9)
        b.order(ByteOrder.BIG_ENDIAN)
        assertEquals('W'.code, b.get().toInt())
    }
}
