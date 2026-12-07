package com.olibrauma.dipteracore.engine.sim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading the session history.
 *
 * One session appears as two elements: `Created` when connected and `Deleted` when it ended. Both have the same
 * `sessionId`, but **they are not merged into one card.** Merging would drop "when it ended".
 */
class SessionEventTest {

    @Test
    fun `keeps the order received`() {
        // The response is in session order (descending by start; within a session, Deleted → Created). Only at session
        // boundaries do times go back and forth: the previous session ended 91 ms after the next one was set up, so the
        // Deleted with the later time is lower in the array.
        // **Not reordered,** to show the same order as the console.
        val events = SessionEvent.parseList(
            """
            [
              { "time": 1700000000397, "sessionId": "s2", "event": "Created" },
              { "time": 1700000000488, "sessionId": "s1", "event": "Deleted" },
              { "time": 1699000000000, "sessionId": "s1", "event": "Created" }
            ]
            """.trimIndent(),
        )

        assertEquals(
            listOf(1700000000397L, 1700000000488L, 1699000000000L),
            events.map { it.timeMillis },
        )
    }

    @Test
    fun `reads the array`() {
        val events = SessionEvent.parseList(
            """
            [
              { "time": 1700000002000, "sessionId": "s2", "event": "Created",
                "ueIpAddress": "10.0.0.2", "gatewayPublicIpAddress": "192.0.2.2" },
              { "time": 1700000001000, "sessionId": "s1", "event": "Deleted",
                "ueIpAddress": "10.0.0.2", "gatewayPublicIpAddress": "192.0.2.1" }
            ]
            """.trimIndent(),
        )

        assertEquals(2, events.size)
        assertEquals(SessionEvent.CREATED, events[0].event)
        assertEquals("s2", events[0].sessionId)
        assertEquals("192.0.2.2", events[0].gatewayPublicIpAddress)
        assertEquals(SessionEvent.DELETED, events[1].event)
    }

    @Test
    fun `null items stay null`() {
        // imei arriving as null matches the real thing. An empty string is not a value either.
        val events = SessionEvent.parseList(
            """[{ "time": 1700000000000, "sessionId": "s1", "event": "Created",
                  "ueIpAddress": null, "gatewayPublicIpAddress": "" }]""",
        )

        assertNull(events.single().ueIpAddress)
        assertNull(events.single().gatewayPublicIpAddress)
    }

    @Test
    fun `empty if not an array`() {
        // A refused response comes back as a JSON object. This does not quite avoid confusing it with zero history,
        // but at least it does not crash. The screen shows a note separately.
        assertTrue(SessionEvent.parseList("""{"code":"SEM0001"}""").isEmpty())
        assertTrue(SessionEvent.parseList("").isEmpty())
    }
}
