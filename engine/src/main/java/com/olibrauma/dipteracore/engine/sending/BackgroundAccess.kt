package com.olibrauma.dipteracore.engine.sending

import android.app.AlarmManager
import android.content.Context
import android.os.Build

/**
 * One thing the user allows in Android settings for background sending ([BackgroundSending]).
 * **Which ones are used is decided by the mechanism through [BackgroundSending.access].** Without them, sending
 * still continues, but its timing changes.
 */
enum class BackgroundAccess {
    /**
     * Exact alarms (Android's "Alarms & reminders"). Without them, a sleeping device cannot be woken at the send
     * time, and sending waits until Android wakes it in a batch. Not allowed by default on Android 14 and later.
     * Can be allowed only in the Settings app (it cannot be requested as a runtime permission).
     */
    EXACT_ALARMS,
    ;

    /** Whether it needs permission on this OS. Before Android 12, exact alarms need no permission. */
    val applies: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Whether it is allowed now. It can change in the Settings app, so it is re-read whenever the screen returns. */
    fun isGranted(context: Context): Boolean = when (this) {
        EXACT_ALARMS -> Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }
}
