package com.olibrauma.dipteracore.engine.sending

import android.content.Context
import com.olibrauma.dipteracore.engine.prefs.Preference
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.StateFlow

/**
 * Storage for the send interval.
 *
 * Like [com.olibrauma.dipteracore.engine.payload.SensorSelectionStore], a device-local setting that has nothing
 * to do with the vSIM or Soracom.
 *
 * **Seconds only.** Minimum 10 seconds, maximum 86400 seconds (24 hours). 10 seconds is also the default; this
 * app has no reason to go shorter (phone sensors do not change that fast, and it would only add packets on a
 * usage-billed vSIM).
 *
 * Soracom says of Harvest Data that for short intervals such as once per second, you should contact sales with
 * your use case. This does not refuse it, but **the shorter it is, the more packets a usage-billed vSIM uses.**
 * https://users.soracom.io/ja-jp/docs/harvest/feature-of-data/
 */
class ReportIntervalStore(context: Context) {
    private val pref = Preference(
        context,
        file = PREFS,
        load = { getLong(KEY, DEFAULT_INTERVAL_MILLIS) },
        store = { putLong(KEY, it) },
        normalize = { it.coerceIn(MIN_MILLIS, MAX_MILLIS) },
    )

    val millis: StateFlow<Long> = pref.value

    fun set(value: Long) = pref.set(value)

    companion object {
        /** Default: 10 seconds. */
        const val DEFAULT_INTERVAL_MILLIS = 10_000L

        const val MIN_SECONDS = 10L
        const val MAX_SECONDS = 86_400L

        val MIN_MILLIS: Long = TimeUnit.SECONDS.toMillis(MIN_SECONDS)
        val MAX_MILLIS: Long = TimeUnit.SECONDS.toMillis(MAX_SECONDS)

        private const val PREFS = "report_interval"
        private const val KEY = "millis"
    }
}

/** Splits into hours, minutes and seconds. Used by both the three fields on screen and the spoken wording. */
data class HourMinuteSecond(val hours: Int, val minutes: Int, val seconds: Int) {
    val millis: Long
        get() = TimeUnit.HOURS.toMillis(hours.toLong()) +
            TimeUnit.MINUTES.toMillis(minutes.toLong()) +
            TimeUnit.SECONDS.toMillis(seconds.toLong())

    companion object {
        fun of(millis: Long): HourMinuteSecond {
            val total = millis / 1000
            return HourMinuteSecond(
                hours = (total / 3600).toInt(),
                minutes = ((total % 3600) / 60).toInt(),
                seconds = (total % 60).toInt(),
            )
        }
    }
}
