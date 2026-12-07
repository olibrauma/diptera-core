package com.olibrauma.dipteracore.engine.payload

import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCatalogTest {

    /** Diptera Core ships only this device. Definitions that emulate real models are added by the app that uses it. */
    @Test
    fun `core ships only this device`() {
        assertEquals(listOf("this_device"), TestDevices.catalog.models.map { it.id })
        assertEquals("this_device", TestDevices.catalog.default.id)
    }

    /**
     * The order of body keys. Android's `JSONObject` outputs in insertion order, so this becomes the order of the sample
     * and CBOR. The org.json used in tests does not keep order, so the definition side is checked.
     */
    @Test
    fun `fields keep the order this device has always sent`() {
        assertEquals(
            listOf(
                "time", "lat", "lon", "fix_time", "accuracy", "bat", "alt", "speed", "bearing", "lux",
                "rs", "temp", "x", "y", "z",
            ),
            TestDevices.THIS_DEVICE.keys,
        )
    }

    @Test
    fun `every kind and extra of every model has a hint`() {
        TestDevices.all.forEach { model ->
            model.kinds.forEach { kind ->
                assertNotNullHint(model, model.hint(kind), kind.id)
            }
            model.extras.forEach { assertNotNullHint(model, model.hint(it), it.id) }
        }
    }

    private fun assertNotNullHint(model: DeviceModel, hint: LocalizedText?, what: String): LocalizedText {
        assertNotNull("$what of $model", hint)
        return hint!!
    }

    @Test
    fun `a language the definition lacks falls back to English`() {
        val catalog = DeviceCatalog.parse(mapOf("a.json" to definition()))
        assertEquals("A", catalog.models.single().name.resolve("fr"))
    }

    @Test
    fun `a new model needs only a definition`() {
        val model = DeviceCatalog.parse(
            mapOf(
                "a.json" to definition(
                    extra = """
                        "formats": ["binary", "json"],
                        "protocols": ["http"],
                        "endpoints": {"http": "example.invalid:1/x"},
                        "jsonParser": "@custom",
                        "binary": [
                          {"key": "b", "type": "uint:16", "kind": "battery", "value": "battery_percent"},
                          {"key": "n", "type": "char:3", "const": "abc"},
                          {"key": "f", "type": "float:32:little-endian", "const": 1.5},
                          {"key": "m", "type": "int:32", "value": "lat", "default": 7}
                        ],
                    """,
                ),
            ),
        ).models.single()

        assertEquals(listOf(PayloadFormat.BINARY, PayloadFormat.JSON), model.formats)
        assertEquals(listOf(Protocol.HTTP), model.protocols)
        assertEquals("example.invalid:1/x", model.endpoints[Protocol.HTTP])
        assertEquals(setOf(SensorKind.BATTERY), model.kinds)
        assertEquals(
            "b::uint:16 n::char:3 f::float:32:little-endian m::int:32",
            BinaryPayload.format(model),
        )
        val bytes = BinaryPayload.encode(
            com.olibrauma.dipteracore.engine.sensors.SensorSnapshot(bat = 258),
            model = model,
        )
        assertEquals(13, bytes.size)
        assertEquals(listOf<Byte>(1, 2, 97, 98, 99), bytes.take(5))
        // Little-endian 1.5f, and the default when there is no value.
        assertEquals(listOf<Byte>(0, 0, -64, 63, 0, 0, 0, 7), bytes.drop(5))
    }

    @Test
    fun `mistakes in a definition are rejected with the file name`() {
        val cases = listOf(
            // Unknown key
            definition(extra = """"format": ["json"],"""),
            // Unknown kind
            definition(fields = """{"key": "a", "kind": "humidity", "value": "lat"}"""),
            // Unknown value
            definition(fields = """{"key": "a", "kind": "battery", "value": "voltage"}"""),
            // Unknown conversion
            definition(fields = """{"key": "a", "kind": "battery", "value": "lat", "convert": "x"}"""),
            // No value
            definition(fields = """{"key": "a", "kind": "battery"}"""),
            // Neither kind nor extra
            definition(fields = """{"key": "a", "value": "lat"}"""),
            // Duplicate key
            definition(
                fields = """{"key": "a", "kind": "battery", "value": "lat"},
                    {"key": "a", "kind": "battery", "value": "lon"}""",
            ),
            // Missing hints
            definition(fields = """{"key": "a", "kind": "signal", "value": "rs"}"""),
            // binary and formats do not pair up
            definition(extra = """"formats": ["binary"], "protocols": ["udp"],"""),
            // Unreadable type
            definition(
                extra = """"formats": ["binary"], "protocols": ["udp"],
                    "binary": [{"key": "a", "type": "int:7", "const": 1}],""",
            ),
            // Non-HTTP destination
            definition(extra = """"formats": ["json"], "protocols": ["udp"], "endpoints": {"udp": "x"},"""),
            // Destination for a protocol not in protocols
            definition(extra = """"formats": ["json"], "protocols": ["udp"], "endpoints": {"http": "x"},"""),
            // No English
            definition(name = """{"ja": "あ"}"""),
            // Unreadable time zone
            definition(
                fields = """{"key": "a", "kind": "battery", "value": "sent_at",
                    "time": {"pattern": "HH", "zone": "Mars/Base"}}""",
            ),
            // Not JSON
            "{",
        )
        cases.forEach { text ->
            val error = assertThrows(text, IllegalArgumentException::class.java) {
                DeviceCatalog.parse(mapOf("a.json" to text))
            }
            assertTrue(error.message.orEmpty(), error.message.orEmpty().startsWith("a.json: "))
        }
    }

    /** **Constants of the wrong type throw on load.** Throwing when sending would lose that record. */
    @Test
    fun `constants that the field cannot carry are rejected when loading`() {
        val cases = listOf(
            // A constant that cannot be written as a number type
            definition(
                extra = """"formats": ["binary"], "protocols": ["udp"],
                    "binary": [{"key": "a", "type": "int:8", "const": "x"}],""",
            ),
            // A default that cannot be written as a number type
            definition(
                extra = """"formats": ["binary"], "protocols": ["udp"],
                    "binary": [{"key": "a", "type": "uint:16", "kind": "battery", "value": "battery_percent", "default": "N"}],""",
            ),
            // A constant that cannot be written as a JSON value (an array)
            definition(fields = """{"key": "b", "kind": "battery", "const": [1]}"""),
        )
        cases.forEach { text ->
            val error = assertThrows(text, IllegalArgumentException::class.java) {
                DeviceCatalog.parse(mapOf("a.json" to text))
            }
            assertTrue(error.message.orEmpty(), Regex("""\.(const|default): """).containsMatchIn(error.message.orEmpty()))
        }
    }

    @Test
    fun `the file name must match the id`() {
        assertThrows(IllegalArgumentException::class.java) {
            DeviceCatalog.parse(mapOf("b.json" to definition()))
        }
    }

    @Test
    fun `the first model in order is the default`() {
        val catalog = DeviceCatalog.parse(
            mapOf("a.json" to definition(order = 40), "b.json" to definition(id = "b", order = 10)),
        )
        assertEquals(listOf("b", "a"), catalog.models.map { it.id })
        assertEquals("b", catalog.default.id)
    }

    @Test
    fun `a catalog needs at least one model`() {
        assertThrows(IllegalArgumentException::class.java) { DeviceCatalog.parse(emptyMap()) }
    }

    @Test
    fun `an unknown id is not found`() {
        assertNull(TestDevices.catalog.byId("gone"))
        assertNull(TestDevices.catalog.byId(null))
    }

    private fun definition(
        id: String = "a",
        order: Int = 1,
        name: String = """{"en": "A"}""",
        fields: String = """{"key": "b", "kind": "battery", "value": "battery_percent"}""",
        extra: String = """"formats": ["json"], "protocols": ["udp"],""",
    ): String = """
        {
          "id": "$id",
          "order": $order,
          "name": $name,
          $extra
          "hints": {"battery": {"en": "b"}},
          "fields": [$fields]
        }
    """
}
