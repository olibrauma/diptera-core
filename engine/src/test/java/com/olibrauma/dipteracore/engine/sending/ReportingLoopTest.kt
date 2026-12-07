package com.olibrauma.dipteracore.engine.sending

import com.olibrauma.dipteracore.engine.payload.TestDevices
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import com.olibrauma.dipteracore.engine.sensors.SensorSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The send loop's promises: only one runs, it keeps the interval, and it does not send empty data.
 *
 * - Starting twice still runs one
 * - Empty snapshots are skipped without breaking the interval
 * - It does not send while paused, and continues on return without pressing again
 * - The wait is counted in elapsed time; even if sleep stalls the wait, it sends when woken
 * - What is measured before sending starts before the deadline and does not delay the send
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReportingLoopTest {

    private class FakeSensors(
        initial: SensorSnapshot,
        override val preparationMillis: Long = 0L,
        private val prepare: suspend () -> Unit = {},
    ) : SensorSource {
        override val snapshot = MutableStateFlow(initial)
        override suspend fun awaitWarmUp() = Unit
        override suspend fun beforeReport() = prepare()
    }

    private class CountingUploader : Uploader {
        val sentAt = mutableListOf<Long>()
        override fun upload(
            sentAt: Long,
            snapshot: SensorSnapshot,
            selection: com.olibrauma.dipteracore.engine.payload.SensorSelection,
            model: com.olibrauma.dipteracore.engine.payload.DeviceModel,
            format: PayloadFormat,
            protocol: Protocol,
        ): UploadResult {
            this.sentAt += sentAt
            return UploadResult.Success(200)
        }
    }

    private fun TestScope.loop(
        sensors: SensorSource,
        uploader: Uploader,
        connected: () -> Boolean = { true },
        elapsed: () -> Long = { testScheduler.currentTime },
    ): ReportingLoop {
        val dispatcher = StandardTestDispatcher(testScheduler)
        return ReportingLoop(
            sensors = sensors,
            uploader = uploader,
            config = { SendingConfig(TestDevices.FIXED, intervalMillis = INTERVAL) },
            connected = connected,
            now = { testScheduler.currentTime },
            elapsed = elapsed,
            io = dispatcher,
        )
    }

    @Test
    fun `while the tunnel is not connected, it does not send, records a failure, and keeps the interval`() = runTest {
        val uploader = CountingUploader()
        var connected = false
        val loop = loop(FakeSensors(SensorSnapshot(bat = 80)), uploader, connected = { connected })

        loop.start(backgroundScope)
        runCurrent()
        assertEquals(0, uploader.sentAt.size)
        assertEquals(UploadResult.Offline, loop.lastLog.value?.result)

        connected = true
        advanceTimeBy(INTERVAL)
        runCurrent()
        assertEquals(1, uploader.sentAt.size)
        loop.stop()
    }

    @Test
    fun `starting twice runs only one`() = runTest {
        val uploader = CountingUploader()
        val loop = loop(FakeSensors(SensorSnapshot(bat = 80)), uploader)

        loop.start(backgroundScope)
        loop.start(backgroundScope)
        runCurrent()
        advanceTimeBy(INTERVAL * 3 - 1)
        runCurrent()

        // Three sends at 0, 10 and 20 seconds. Two loops would make six.
        assertEquals(listOf(0L, INTERVAL, INTERVAL * 2), uploader.sentAt)
        loop.stop()
    }

    @Test
    fun `if the sender throws an unexpected exception, it records a failure and keeps sending`() = runTest {
        val sentAt = mutableListOf<Long>()
        val uploader = Uploader { at, _, _, _, _, _ ->
            sentAt += at
            if (sentAt.size == 1) throw IllegalStateException("boom")
            UploadResult.Success(200)
        }
        val loop = loop(FakeSensors(SensorSnapshot(bat = 80)), uploader)

        loop.start(backgroundScope)
        runCurrent()
        assertEquals(UploadResult.Failure("boom"), loop.lastLog.value?.result)
        assertTrue(loop.isRunning.value)

        advanceTimeBy(INTERVAL)
        runCurrent()
        assertEquals(listOf(0L, INTERVAL), sentAt)
        assertEquals(UploadResult.Success(200), loop.lastLog.value?.result)
        loop.stop()
    }

    @Test
    fun `empty snapshots are not sent, and the interval is kept`() = runTest {
        val sensors = FakeSensors(SensorSnapshot())
        val uploader = CountingUploader()
        val loop = loop(sensors, uploader)

        loop.start(backgroundScope)
        runCurrent()
        assertTrue(uploader.sentAt.isEmpty())
        // Even without sending, advance the next time (so the loop does not stop)
        assertEquals(INTERVAL, loop.nextDueAtMillis.value)

        // A value arrived. Send on the next tick. Ticks stay every 10 seconds from the start.
        sensors.snapshot.value = SensorSnapshot(bat = 80)
        advanceTimeBy(INTERVAL)
        runCurrent()
        assertEquals(listOf(INTERVAL), uploader.sentAt)
        loop.stop()
    }

    @Test
    fun `does not send while paused, and continues on return`() = runTest {
        val uploader = CountingUploader()
        val loop = loop(FakeSensors(SensorSnapshot(bat = 80)), uploader)

        loop.start(backgroundScope)
        runCurrent()
        assertEquals(1, uploader.sentAt.size)

        loop.pause()
        assertTrue(loop.isRunning.value)
        assertNull(loop.nextDueAtMillis.value)
        advanceTimeBy(INTERVAL * 5)
        runCurrent()
        assertEquals(1, uploader.sentAt.size)

        loop.resume()
        runCurrent()
        assertEquals(2, uploader.sentAt.size)
        loop.stop()
        assertFalse(loop.isRunning.value)
    }

    @Test
    fun `after stopping, pausing and returning, it does not start sending on its own`() = runTest {
        val uploader = CountingUploader()
        val loop = loop(FakeSensors(SensorSnapshot(bat = 80)), uploader)

        loop.start(backgroundScope)
        runCurrent()
        loop.stop()
        loop.pause()
        loop.resume()
        advanceTimeBy(INTERVAL * 3)
        runCurrent()

        assertEquals(1, uploader.sentAt.size)
    }

    @Test
    fun `even if sleep stalls the wait, when woken it checks the deadline by elapsed time and sends`() = runTest {
        val uploader = CountingUploader()
        // Elapsed time since device boot. During sleep, only the coroutine clock (testScheduler) stops.
        var elapsed = 0L
        val loop = loop(FakeSensors(SensorSnapshot(bat = 80)), uploader, elapsed = { elapsed })

        loop.start(backgroundScope)
        runCurrent()
        assertEquals(1, uploader.sentAt.size)
        assertEquals(INTERVAL, loop.wakeAtElapsedMillis.value)

        // Woken before the deadline, it does not send.
        elapsed = INTERVAL - 1
        loop.wake()
        runCurrent()
        assertEquals(1, uploader.sentAt.size)

        // The deadline passed during sleep. When woken, it sends right away even with wait remaining.
        elapsed = INTERVAL
        loop.wake()
        runCurrent()
        assertEquals(2, uploader.sentAt.size)
        assertEquals(INTERVAL * 2, loop.wakeAtElapsedMillis.value)

        loop.stop()
        assertNull(loop.wakeAtElapsedMillis.value)
    }

    @Test
    fun `what is measured before sending starts before the deadline and does not delay the send`() = runTest {
        val uploader = CountingUploader()
        val preparedAt = mutableListOf<Long>()
        val sensors = FakeSensors(SensorSnapshot(bat = 80), preparationMillis = PREPARATION) {
            preparedAt += testScheduler.currentTime
            delay(PREPARATION)
        }
        val loop = loop(sensors, uploader)

        loop.start(backgroundScope)
        runCurrent()
        advanceTimeBy(PREPARATION + INTERVAL * 2)
        runCurrent()

        // The first send measures right after the start, then sends (3 seconds). From the second on, it starts measuring
        // 3 seconds before the send time (10 seconds after the last send), so the interval stays 10 seconds.
        assertEquals(listOf(3_000L, 13_000L, 23_000L), uploader.sentAt)
        assertEquals(listOf(0L, 10_000L, 20_000L), preparedAt)
        loop.stop()
    }

    private companion object {
        const val INTERVAL = 10_000L
        const val PREPARATION = 3_000L
    }
}
