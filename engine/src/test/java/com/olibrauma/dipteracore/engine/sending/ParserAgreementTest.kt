package com.olibrauma.dipteracore.engine.sending

import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.TestDevices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * How what is about to be sent fits the group's binary parser.
 *
 * Getting this wrong means **the transfer succeeds but only the content is wrong.** The records give no clue, so
 * checking before sending is the only way to notice.
 */
class ParserAgreementTest {

    private fun need(format: PayloadFormat, protocol: Protocol, model: DeviceModel) =
        parserNeed(model, format, protocol)

    private fun recommended(format: PayloadFormat, protocol: Protocol, model: DeviceModel) =
        need(format, protocol, model)?.recommended

    /** Only JSON over HTTP needs no parser. Content-Type conveys the format. */
    @Test
    fun `json over http needs no parser`() {
        assertNull(need(PayloadFormat.JSON, Protocol.HTTP, TestDevices.THIS_DEVICE))
    }

    /** UDP and TCP have no Content-Type, so even JSON is treated as binary. */
    @Test
    fun `json over udp or tcp needs the json format`() {
        assertEquals("@json", recommended(PayloadFormat.JSON, Protocol.UDP, TestDevices.THIS_DEVICE))
        assertEquals("@json", recommended(PayloadFormat.JSON, Protocol.TCP, TestDevices.THIS_DEVICE))
    }

    /** Packed formats assume the parser regardless of protocol. */
    @Test
    fun `the packed formats name themselves`() {
        assertEquals("@cbor", recommended(PayloadFormat.CBOR, Protocol.UDP, TestDevices.THIS_DEVICE))
        assertEquals("@cbor", recommended(PayloadFormat.CBOR, Protocol.HTTP, TestDevices.THIS_DEVICE))
        assertEquals(
            "@msgpack",
            recommended(PayloadFormat.MSGPACK, Protocol.UDP, TestDevices.THIS_DEVICE),
        )
    }

    /** Binary is exactly the model's layout. */
    @Test
    fun `binary needs its own layout`() {
        val expected = recommended(PayloadFormat.BINARY, Protocol.UDP, TestDevices.STAMPED)
        assertEquals(true, expected?.startsWith("k::int:8 "))
    }

    @Test
    fun `matching says nothing`() {
        val cbor = ParserNeed("@cbor")
        assertEquals(ParserMatch.OK, parserMatch(cbor, enabled = true, actual = "@cbor"))
        // Leading and trailing whitespace is a paste accident. It is not judged a mismatch.
        assertEquals(ParserMatch.OK, parserMatch(cbor, enabled = true, actual = " @cbor "))
        assertEquals(ParserMatch.OK, parserMatch(null, enabled = false, actual = null))
    }

    /**
     * **JSON over HTTP passes through even with a parser set.** Measured.
     *
     * With either `@json` or `@msgpack` in the group, JSON sent over HTTP arrived as is, without the
     * `binaryParserEnabled` that marks passing through the parser. A body with `Content-Type` does not go to the parser.
     * So **it does not ask to turn it off.**
     */
    @Test
    fun `an unneeded parser does not spoil json over http`() {
        assertEquals(ParserMatch.OK, parserMatch(null, enabled = true, actual = "@msgpack"))
        assertEquals(ParserMatch.OK, parserMatch(null, enabled = true, actual = "@json"))
    }

    @Test
    fun `the two ways it can disagree`() {
        assertEquals(
            ParserMatch.DISABLED,
            parserMatch(ParserNeed("@cbor"), enabled = false, actual = null),
        )
        assertEquals(
            ParserMatch.MISMATCHED,
            parserMatch(ParserNeed("@cbor"), enabled = true, actual = "@msgpack"),
        )
    }

    /**
     * **If the definition names a JSON parser, it is shown by that name.**
     *
     * `@gpsmultiunit` reads JSON inside, so `@json` gives the same result (measured). **If it is set, it does not ask
     * to replace it.**
     */
    @Test
    fun `a model can name its json parser, and json also works`() {
        val need = need(PayloadFormat.JSON, Protocol.UDP, TestDevices.FIXED)

        assertEquals("@gpsmultiunit", need?.recommended)
        assertEquals(ParserMatch.OK, parserMatch(need, enabled = true, actual = "@gpsmultiunit"))
        assertEquals(ParserMatch.OK, parserMatch(need, enabled = true, actual = "@json"))
        assertEquals(ParserMatch.MISMATCHED, parserMatch(need, enabled = true, actual = "@cbor"))
    }

    /** The reverse too: `@gpsmultiunit` being set does not break other modes that send JSON. */
    @Test
    fun `the multiunit format also reads plain json`() {
        val need = need(PayloadFormat.JSON, Protocol.UDP, TestDevices.THIS_DEVICE)

        assertEquals("@json", need?.recommended)
        assertEquals(ParserMatch.OK, parserMatch(need, enabled = true, actual = "@gpsmultiunit"))
    }
}
