package com.olibrauma.dipteracore.engine.sending

import android.content.Context

/**
 * The mechanism to keep sending in the background. The sending loop itself is the one in :engine.
 *
 * **Calls in both directions happen on the main thread.**
 */
interface BackgroundSending {
    /**
     * Starts. **False if it cannot start** (a needed permission is missing, and so on). On false, Core treats it as
     * if this mechanism did not exist (pauses when the app moves to the background) and tells the user. If it
     * stops after starting, it reports through [BackgroundSendingHost.stopped].
     */
    fun start(context: Context, host: BackgroundSendingHost): Boolean

    fun stop(context: Context)

    /**
     * When the time since boot ([elapsedRealtimeMillis], on the `SystemClock.elapsedRealtime` clock) reaches this
     * value, wake the device and call [BackgroundSendingHost.wake]. **If null, cancel the planned wake-up.**
     *
     * Called when the sending loop starts waiting (with a time) and when it starts running (null). While the device
     * sleeps, the loop's wait does not advance, so without a wake-up the interval stretches. From waking until
     * the next call, the loop is measuring and sending, so keep the device awake.
     */
    fun wakeAt(context: Context, elapsedRealtimeMillis: Long?)

    /**
     * What this mechanism needs the user to allow in Android settings (exact alarms). **Not requested; the user
     * chooses.** The telemetry screen shows each on or off (for exact alarms, "Exact send interval"), and tapping
     * opens the Android settings screen.
     */
    val access: Set<BackgroundAccess> get() = emptySet()
}

/** Notifications from the background sending mechanism to Core. Called on the main thread. */
interface BackgroundSendingHost {
    /** The time from [BackgroundSending.wakeAt] has come. */
    fun wake()

    /**
     * Stopped after starting ([BackgroundSending.start] returned true), for example because the OS would not let it start.
     * Core treats it the same as failing to start (tells the user, and pauses if the app is in the background).
     */
    fun stopped()
}
