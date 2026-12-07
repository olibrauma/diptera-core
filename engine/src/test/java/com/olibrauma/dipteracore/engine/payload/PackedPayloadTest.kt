package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.dataformat.cbor.databind.CBORMapper
import org.msgpack.jackson.dataformat.MessagePackFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Whether what is sent packed can be read as **the same content as what is sent as JSON.**
 *
 * Soracom's `@cbor` and `@msgpack` turn it back, so what can be checked here is up to two points: "readable per the
 * spec" and "matches the JSON when read".
 */
class PackedPayloadTest {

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
        accuracy = 12.4,
        type = 0,
    )

    private val cbor = CBORMapper()
    private val msgpack = ObjectMapper(MessagePackFactory())

    private fun decode(bytes: ByteArray): Map<*, *> = cbor.readValue(bytes, Map::class.java)

    @Test
    fun `the cbor carries the same keys as the json`() {
        TestDevices.all.forEach { model ->
            val json = HarvestPayload.toJson(reading, SensorSelection.All, model)
            val cbor = decode(CborPayload.encode(reading, SensorSelection.All, model))

            assertEquals(
                "keys of $model differ",
                json.keys().asSequence().toSet(),
                cbor.keys.map { it.toString() }.toSet(),
            )
        }
    }

    @Test
    fun `the values survive the trip`() {
        val cbor = decode(CborPayload.encode(reading, SensorSelection.All, TestDevices.FIXED))

        assertEquals(35.681236, cbor["la"] as Double, 1e-9)
        assertEquals(139.767125, cbor["lo"] as Double, 1e-9)
        // A step from 1 to 3, not a percentage. The same steps as JSON
        assertEquals(3, cbor["b"])
        assertEquals(24.5, cbor["t"] as Double, 1e-9)
        // mG, not m/s²
        assertEquals(1000, (cbor["az"] as Number).toInt())
        assertEquals(0, cbor["k"])
    }

    /** The sign `ns` and the timestamp `at` are strings. They pass through without changing type. */
    @Test
    fun `strings stay strings`() {
        val cbor = decode(
            CborPayload.encode(reading, SensorSelection.All, TestDevices.STAMPED),
        )
        assertEquals("N", cbor["ns"])
        assertEquals("E", cbor["ew"])
        assertEquals(12, (cbor["at"] as String).length)
    }

    /** MessagePack is the same tree. Only the encoding differs. */
    @Test
    fun `the msgpack carries the same keys as the json`() {
        TestDevices.all.forEach { model ->
            val json = HarvestPayload.toJson(reading, SensorSelection.All, model)
            val packed = msgpack.readValue(
                MsgpackPayload.encode(reading, SensorSelection.All, model),
                Map::class.java,
            )
            assertEquals(
                "keys of $model differ",
                json.keys().asSequence().toSet(),
                packed.keys.map { it.toString() }.toSet(),
            )
        }
    }
}
