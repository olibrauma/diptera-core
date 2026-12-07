package com.olibrauma.dipteracore.engine.sensors

import android.os.BatteryManager

/**
 * The battery broadcast (`ACTION_BATTERY_CHANGED`) turned into snapshot values.
 *
 * The broadcast can lack values. Missing values become null and are not sent.
 */
internal data class BatteryReading(
    /** Level. **A percentage.** */
    val percent: Int?,
    /** Battery temperature (°C). Used in place of an ambient temperature sensor. */
    val temp: Double?,
    /**
     * Whether it is charging, including when plugged in at full charge.
     *
     * Some models express charging with a value other than the level (-1 for some, 128 for others). How to
     * express it is up to the sender; this holds only the fact.
     */
    val charging: Boolean,
) {
    companion object {
        /**
         * @param level -1 if missing.
         * @param scale -1 if missing.
         * @param tempTenths In 0.1 °C. [Int.MIN_VALUE] if missing.
         * @param status `BatteryManager.BATTERY_STATUS_*`. -1 if missing.
         */
        fun of(level: Int, scale: Int, tempTenths: Int, status: Int) = BatteryReading(
            percent = if (level >= 0 && scale > 0) level * 100 / scale else null,
            temp = if (tempTenths != Int.MIN_VALUE) tempTenths / 10.0 else null,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL,
        )
    }
}
