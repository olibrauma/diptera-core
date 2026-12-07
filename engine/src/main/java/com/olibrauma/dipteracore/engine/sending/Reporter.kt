package com.olibrauma.dipteracore.engine.sending

import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.Channel
import com.olibrauma.dipteracore.engine.sensors.SensorNeeds
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.olibrauma.dipteracore.engine.sensors.SensorRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Starts and stops sending. **Pauses when the app moves to the background, and resumes in the foreground.**
 *
 * If the edition has no mechanism to keep sending in the background ([BackgroundSending]), sending pauses when
 * the app moves to the background. The tunnel's `VpnService` keeps the process alive, so without this it would
 * keep sending after the screen closes. Pausing is not stopping: back in the foreground it continues without
 * tapping again. The tunnel stays up (reconnecting takes seconds, and the sent data list could not be read meanwhile).
 */
class Reporter(
    context: Context,
    private val loop: ReportingLoop,
    private val sensors: SensorRepository,
    /** The sensors to subscribe. Changes when the fields or the interval change. */
    private val needs: StateFlow<SensorNeeds>,
    private val background: StateFlow<BackgroundSending?>,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext

    /** Whether sending is on. True while paused too (it continues without tapping again). */
    val isRunning: StateFlow<Boolean> = loop.isRunning

    val isPaused: StateFlow<Boolean> = loop.isPaused
    val lastLog: StateFlow<ReportLogEntry?> = loop.lastLog
    val nextDueAtMillis: StateFlow<Long?> = loop.nextDueAtMillis

    /** What the background mechanism needs the user to allow ([BackgroundSending.access]). Changes with the edition's state. */
    val backgroundAccess: StateFlow<Set<BackgroundAccess>> = background
        .map { it?.access.orEmpty() }
        .stateIn(scope, SharingStarted.Eagerly, background.value?.access.orEmpty())

    /** The background mechanism running now. One that failed to start is not held. Stopping goes to the one that was started. */
    private var activeBackground: BackgroundSending? = null

    private val _backgroundUnavailable = Channel<Unit>(Channel.CONFLATED)

    /**
     * The background mechanism could not start ([BackgroundSending.start] returned false), or stopped after
     * starting ([BackgroundSendingHost.stopped]). **An event reported once.** Sending continues, but pauses when the
     * app moves to the background.
     */
    val backgroundUnavailable: Flow<Unit> = _backgroundUnavailable.receiveAsFlow()

    init {
        // If the fields or the interval change while sending, resubscribe. Nothing is subscribed while paused (it starts with the current values on return).
        scope.launch {
            needs.collect { if (loop.isRunning.value && !loop.isPaused.value) sensors.update(it) }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                resume()
                // A mechanism that failed to start is retried on return (for example after allowing it in settings). The notice is not repeated.
                if (loop.isRunning.value && activeBackground == null) attach(background.value, notify = false)
            }

            override fun onStop(owner: LifecycleOwner) {
                if (activeBackground == null) pause()
            }
        })
        // If the background mechanism (provided by the edition) changes while sending, switch to the new one.
        // **If it goes away while the app is in the background, pause as in onStop.** Only stopping the mechanism
        // would leave the loop sending and the sensors subscribed.
        scope.launch {
            background.collect { next ->
                if (!loop.isRunning.value || next === activeBackground) return@collect
                attach(next, notify = true)
                if (activeBackground == null && !inForeground()) pause()
            }
        }
        // When the loop starts waiting, ask to wake the device at that time. Cancel (null) when it starts running.
        scope.launch {
            loop.wakeAtElapsedMillis.collect { at -> activeBackground?.wakeAt(appContext, at) }
        }
    }

    fun start() {
        if (loop.isRunning.value) return
        sensors.start(needs.value)
        loop.start(scope)
        attach(background.value, notify = true)
    }

    /** Stops the current mechanism and starts [next]. If it cannot start, it is not held, and the user is told if [notify]. */
    private fun attach(next: BackgroundSending?, notify: Boolean) {
        activeBackground?.stop(appContext)
        activeBackground = null
        if (next == null) return
        if (next.start(appContext, HostFor(next))) {
            activeBackground = next
            next.wakeAt(appContext, loop.wakeAtElapsedMillis.value)
        } else if (notify) {
            _backgroundUnavailable.trySend(Unit)
        }
    }

    /**
     * Notifications from [started] to Core. **Accepted only while [started] is still the one running.** Anything
     * from the previous mechanism after switching has nothing to do with the current sending.
     */
    private inner class HostFor(private val started: BackgroundSending) : BackgroundSendingHost {
        override fun wake() {
            if (activeBackground === started) loop.wake()
        }

        override fun stopped() {
            if (activeBackground !== started) return
            activeBackground = null
            _backgroundUnavailable.trySend(Unit)
            if (!inForeground()) pause()
        }
    }

    fun stop() {
        if (!loop.isRunning.value) return
        loop.stop()
        sensors.stop()
        activeBackground?.stop(appContext)
        activeBackground = null
    }

    private fun inForeground(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun pause() {
        if (!loop.isRunning.value || loop.isPaused.value) return
        loop.pause()
        sensors.stop()
    }

    private fun resume() {
        if (!loop.isPaused.value) return
        sensors.start(needs.value)
        loop.resume()
    }
}
