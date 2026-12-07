package com.olibrauma.dipteracore.engine.sim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Groups the list of events by session.
 *
 * Unpaired elements are normal: a live session has no `Deleted`, and at the array's edge there can be only `Deleted`
 * with `Created` outside the window. **Even one side alone is one session.**
 */
class SessionRunTest {

    private fun runs(json: String) = SessionRun.of(SessionEvent.parseList(json))

    @Test
    fun `groups connect and disconnect into one`() {
        val run = runs(
            """
            [
              { "time": 1700000600000, "sessionId": "s1", "event": "Deleted",
                "ueIpAddress": "10.0.0.2", "createdTime": "2023-11-14T22:13:20Z" },
              { "time": 1700000000000, "sessionId": "s1", "event": "Created",
                "ueIpAddress": "10.0.0.2", "createdTime": "2023-11-14T22:13:20Z" }
            ]
            """.trimIndent(),
        ).single()

        assertEquals(1700000000000L, run.startedAtMillis)
        assertEquals(1700000600000L, run.endedAtMillis)
        assertFalse(run.running)
    }

    @Test
    fun `one that has not ended is running`() {
        val run = runs(
            """[{ "time": 1700000000000, "sessionId": "s1", "event": "Created" }]""",
        ).single()

        assertTrue(run.running)
        assertEquals(1700000000000L, run.startedAtMillis)
    }

    @Test
    fun `keeps one even if the connect is outside the window`() {
        // Happens at the array's edge. The duration is unknown, but the fact that it ended is kept.
        val run = runs(
            """[{ "time": 1700000600000, "sessionId": "s1", "event": "Deleted" }]""",
        ).single()

        assertNull(run.startedAtMillis)
        assertEquals(1700000600000L, run.endedAtMillis)
        assertFalse(run.running)
    }

    @Test
    fun `grouped sessions are in the order they first appeared`() {
        // The response comes in descending order of session start. Grouping keeps that order.
        val ordered = runs(
            """
            [
              { "time": 1700000900000, "sessionId": "s3", "event": "Created" },
              { "time": 1700000600000, "sessionId": "s2", "event": "Deleted" },
              { "time": 1700000300000, "sessionId": "s2", "event": "Created" },
              { "time": 1700000200000, "sessionId": "s1", "event": "Deleted" },
              { "time": 1700000000000, "sessionId": "s1", "event": "Created" }
            ]
            """.trimIndent(),
        )

        assertEquals(listOf("s3", "s2", "s1"), ordered.map { it.sessionId })
    }

    @Test
    fun `the back side keeps the grouped elements as an array`() {
        val run = runs(
            """
            [
              { "time": 1700000600000, "sessionId": "s1", "event": "Deleted" },
              { "time": 1700000000000, "sessionId": "s1", "event": "Created" }
            ]
            """.trimIndent(),
        ).single()

        // A form that shows what was grouped. The two elements received, as is.
        assertTrue(run.prettyContent.startsWith("["))
        assertEquals(2, Regex("\"sessionId\"").findAll(run.prettyContent).count())
        assertTrue(run.prettyContent.contains("\"Created\""))
        assertTrue(run.prettyContent.contains("\"Deleted\""))
    }

    @Test
    fun `elements without a session ID cannot be grouped, so they are excluded`() {
        assertTrue(runs("""[{ "time": 1700000000000, "event": "Created" }]""").isEmpty())
    }

    private val subscriber = ArcConnectionInfo.parse(
        """
        {
          "sessionStatus": { "sessionId": "now", "ueIpAddress": "10.0.0.9",
            "dnsServers": ["100.127.0.53"], "lastUpdatedAt": 1700000000134 },
          "arcSessionStatus": { "sessionId": "now", "lastUpdatedAt": 1700000000134,
            "gatewayPrivateIpAddress": "100.64.0.1", "vpgId": "vpg1" },
          "previousSession": { "sessionId": "prev", "ueIpAddress": "10.0.0.9",
            "createdTime": 1699999000000, "deletedTime": 1699999900000 }
        }
        """.trimIndent(),
    )

    @Test
    fun `the current session is looked up in the history`() {
        val history = runs("""[{ "time": 1700000000000, "sessionId": "now", "event": "Created" }]""")

        assertEquals(history.single(), SessionRun.current(history, subscriber))
    }

    @Test
    fun `if the current session is not in the history, it is built from the response`() {
        // The history returns only 32 days, and an Arc session continues across reconnects.
        val run = SessionRun.current(emptyList(), subscriber)!!

        assertEquals("now", run.sessionId)
        assertEquals(1700000000134L, run.startedAtMillis)
        assertEquals("10.0.0.9", run.ueIpAddress)
        assertEquals("100.64.0.1", run.gatewayPrivateIpAddress)
        assertEquals("vpg1", run.vpgId)
        assertTrue(run.running)
    }

    @Test
    fun `without a session ID in the response, there is no current session`() {
        assertNull(SessionRun.current(emptyList(), null))
    }

    @Test
    fun `a current session not in the history is added at the top`() {
        val history = runs("""[{ "time": 1600000000000, "sessionId": "old", "event": "Created" }]""")

        val all = SessionRun.withSubscriber(history, subscriber)

        assertEquals(listOf("now", "prev", "old"), all.map { it.sessionId })
        // The back side shows the values of the original session captured.
        assertTrue(all.first().raw.contains("\"sessionId\":\"now\""))
    }

    @Test
    fun `if the current session is in the history, it is not added again`() {
        val history = runs("""[{ "time": 1700000000000, "sessionId": "now", "event": "Created" }]""")

        val all = SessionRun.withSubscriber(history, subscriber)

        assertEquals(history.single(), all.first())
        assertEquals(1, all.count { it.sessionId == "now" })
    }

    @Test
    fun `the previous session is added after the current one with its created and deleted times`() {
        val history = runs("""[{ "time": 1700000000000, "sessionId": "now", "event": "Created" }]""")

        val all = SessionRun.withSubscriber(history, subscriber)

        assertEquals(listOf("now", "prev"), all.map { it.sessionId })
        val previous = all[1]
        assertEquals(1699999000000L, previous.startedAtMillis)
        assertEquals(1699999900000L, previous.endedAtMillis)
        assertFalse(previous.running)
    }

    @Test
    fun `if the previous session is in the history, it is not added`() {
        val history = runs(
            """
            [
              { "time": 1700000000000, "sessionId": "now", "event": "Created" },
              { "time": 1699999900000, "sessionId": "prev", "event": "Deleted" }
            ]
            """.trimIndent(),
        )

        assertEquals(history, SessionRun.withSubscriber(history, subscriber))
    }
}
