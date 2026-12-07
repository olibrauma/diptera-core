package com.olibrauma.dipteracore.engine.sending

import android.os.SystemClock
import com.olibrauma.dipteracore.engine.sensors.FixClock
import com.olibrauma.dipteracore.engine.sensors.MAX_FIX_AGE_MILLIS
import com.olibrauma.dipteracore.engine.sensors.withoutStaleFix
import com.olibrauma.dipteracore.engine.concurrent.BackgroundDispatcher
import com.olibrauma.dipteracore.engine.payload.DeviceModel
import com.olibrauma.dipteracore.engine.payload.SensorSelection
import com.olibrauma.dipteracore.engine.sensors.SensorSnapshot
import com.olibrauma.dipteracore.engine.sensors.SensorSource
import com.olibrauma.dipteracore.engine.transport.PayloadFormat
import com.olibrauma.dipteracore.engine.transport.Protocol
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class ReportLogEntry(
    /**
     * The send time. **Needed even if no screen reads it.** [ReportingLoop.lastLog] does not emit equal values,
     * so without the time, repeated "200 OK" results after the first would not come through, and the side that
     * fetches new records after each send (the home list) would stop moving.
     */
    val timestampMillis: Long,
    val result: UploadResult,
)

/**
 * The loop that uploads sensor snapshots to Harvest at a fixed interval.
 *
 * **There must be only one per process.** Two instances would double the sending, and Harvest would get two
 * records for each time (which happens if the screen and the background mechanism each had a loop). So only
 * [com.olibrauma.dipteracore.engine.Diptera] creates it, and the screen and the background mechanism both
 * start/stop that one. [start] does nothing if it is already running, so calls from both do not add more.
 *
 * **Stopping ([stop]) and pausing ([pause]) are different.** Stopping is a user action; pausing happens when the
 * app moves to the background. While paused, [isRunning] stays true, and [resume] starts sending again with the
 * same settings, so the user does not have to tap start again every time the screen turns off and back on.
 *
 * **Wait lengths are counted in time since boot ([elapsed]).** A coroutine wait (`delay`) does not advance while
 * the device sleeps, so waiting with it alone would stretch the interval after the screen turns off. A sleeping
 * device is woken by the background mechanism at the next run time ([wakeAtElapsedMillis]) ([wake]). On waking,
 * it rechecks with the elapsed time and sends right away if the time has passed.
 */
class ReportingLoop(
    private val sensors: SensorSource,
    private val uploader: Uploader,
    /**
     * Sending settings. **Re-read every time.** A kind turned off on screen takes effect from the next send.
     *
     * The interval also takes effect from the next send. The current wait ends at the length it had when it
     * started (the deadline is set when the wait begins).
     */
    private val config: () -> SendingConfig,
    /**
     * Whether the tunnel is up. **Nothing is sent unless it is.** The interval is kept, and that round is recorded
     * as a failure. The sender is also bound to the tunnel's network, so this is double protection; this one keeps
     * it from sending during a reconnect (while the old tunnel remains).
     */
    private val connected: () -> Boolean,
    /** Wall clock (UNIX time, ms). Used for records and for the next send time shown on screen. */
    private val now: () -> Long = System::currentTimeMillis,
    /** Time since boot (ms). Advances during sleep too. Wait lengths are counted with it. */
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    /** Where send calls run. Tests pass a dispatcher on the same clock. */
    private val io: CoroutineDispatcher = BackgroundDispatcher,
) {
    private val _lastLog = MutableStateFlow<ReportLogEntry?>(null)
    val lastLog: StateFlow<ReportLogEntry?> = _lastLog.asStateFlow()

    /**
     * When the next send happens (UNIX time, ms). Null while stopped or paused.
     *
     * The wait starts at "when the send finished", and does not include the time the send itself took (the wait
     * begins **after** the upload). The side entering the wait sets the real deadline, so the UI countdown does not
     * drift. What is measured just before sending ([SensorSource.preparationMillis]) starts before the deadline, so
     * measuring does not delay the send.
     */
    private val _nextDueAtMillis = MutableStateFlow<Long?>(null)
    val nextDueAtMillis: StateFlow<Long?> = _nextDueAtMillis.asStateFlow()

    /**
     * Whether sending is on. True while paused too.
     *
     * If the screen kept its own copy, it would disagree when the background mechanism stops or comes back. The
     * loop itself is the only source.
     */
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _isPaused = MutableStateFlow(false)

    /** Whether it is paused because the app moved to the background. */
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _wakeAtElapsedMillis = MutableStateFlow<Long?>(null)

    /**
     * When the loop next runs (time since boot, ms). **Has a value only while waiting.** Null while running
     * (measuring, sending), stopped or paused.
     *
     * The background mechanism wakes the device at this time and calls [wake]. When it changes to null, the loop
     * has started running or will not run again, so the device need not be woken.
     */
    val wakeAtElapsedMillis: StateFlow<Long?> = _wakeAtElapsedMillis.asStateFlow()

    /** Requests to wake ([wake]). However many come, one recheck is enough. */
    private val wakes = Channel<Unit>(Channel.CONFLATED)

    private var job: Job? = null
    private var scope: CoroutineScope? = null

    /**
     * The device woke up (the [wakeAtElapsedMillis] time came). If waiting, recheck the deadline with the elapsed
     * time. If it has not passed, keep waiting.
     */
    fun wake() {
        wakes.trySend(Unit)
    }

    fun start(scope: CoroutineScope) {
        this.scope = scope
        if (_isRunning.value) return
        _isRunning.value = true
        if (!_isPaused.value) launch(scope)
    }

    fun stop() {
        halt()
        _isRunning.value = false
    }

    /** Moved to the background. If running, stop sending and wait. */
    fun pause() {
        if (_isPaused.value) return
        _isPaused.value = true
        halt()
    }

    /** Stops the running loop. It is stopped, so there is no next send. */
    private fun halt() {
        job?.cancel()
        job = null
        _nextDueAtMillis.value = null
        _wakeAtElapsedMillis.value = null
    }

    /** Back in the foreground. Starts sending unless it was stopped. */
    fun resume() {
        if (!_isPaused.value) return
        _isPaused.value = false
        val scope = scope ?: return
        if (_isRunning.value) launch(scope)
    }

    private fun launch(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch {
            // Wait for the first values right after starting. Sending without waiting would leave records in
            // Harvest missing the fields that were not ready.
            sensors.awaitWarmUp()
            sensors.beforeReport()

            while (true) {
                report()
                val wait = config().intervalMillis
                val due = elapsed() + wait
                _nextDueAtMillis.value = now() + wait
                // What is measured just before sending (location with a long interval) starts that long before the deadline.
                // Waiting until the deadline and then measuring would delay the send, and the countdown would sit at 0.
                val lead = sensors.preparationMillis.coerceIn(0L, wait)
                if (lead > 0) {
                    sleepUntil(due - lead)
                    sensors.beforeReport()
                }
                sleepUntil(due)
            }
        }
    }

    /** Sends once with the current values. Sends nothing if there is no content. Old fixes are not sent ([withoutStaleFix]). */
    private suspend fun report() {
        val c = config()
        val snapshot = sensors.snapshot.value.withoutStaleFix(FixClock(now(), elapsed()), MAX_FIX_AGE_MILLIS)
        planReport(snapshot, c.model, c.selection, c.format, c.protocol)?.let { plan ->
            val result = if (connected()) withContext(io) { uploadSafely(plan) } else UploadResult.Offline
            _lastLog.value = ReportLogEntry(now(), result)
        }
    }

    /**
     * Waits until the elapsed time reaches [atElapsed]. While waiting, [wakeAtElapsedMillis] publishes the time to be woken.
     *
     * A coroutine wait does not advance while the device sleeps. When woken ([wake]), it rechecks with the elapsed time.
     */
    private suspend fun sleepUntil(atElapsed: Long) {
        _wakeAtElapsedMillis.value = atElapsed
        try {
            while (true) {
                val remaining = atElapsed - elapsed()
                if (remaining <= 0) return
                withTimeoutOrNull(remaining) { wakes.receive() }
            }
        } finally {
            _wakeAtElapsedMillis.value = null
        }
    }

    /**
     * **One failure does not end the loop.** The sender catches only IOException; anything else (such as a failure
     * to build the body) would propagate to the main thread and crash the app. Even without a crash, it would be
     * stuck at "sending".
     */
    private fun uploadSafely(plan: ReportPlan): UploadResult = try {
        with(plan) { uploader.upload(now(), snapshot, selection, model, format, protocol) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        UploadResult.Failure(e.message ?: e.javaClass.simpleName)
    }
}

/** What one send sends. Choices the model cannot use are already corrected. */
internal data class ReportPlan(
    val snapshot: SensorSnapshot,
    val selection: SensorSelection,
    val model: DeviceModel,
    val format: PayloadFormat,
    val protocol: Protocol,
)

/**
 * Decides what to send this round from the current values and settings. **Null if there is nothing to send.**
 *
 * - **Kinds the chosen model does not have are excluded.** If the temperature switch still applied while
 *   emulating a model without a thermometer, it would not be emulation. Format and protocol are also corrected to
 *   what the model supports.
 * - If there is no content, nothing is sent. An empty record makes it impossible to tell later whether it "did
 *   not arrive" or "could not measure".
 */
internal fun planReport(
    snapshot: SensorSnapshot,
    model: DeviceModel,
    selection: SensorSelection,
    format: PayloadFormat,
    protocol: Protocol,
): ReportPlan? {
    val selected = model.effective(selection)
    if (!model.hasReading(snapshot, selected)) return null
    return ReportPlan(snapshot, selected, model, format.effectiveFor(model), protocol.effectiveFor(model))
}
