package pl.btcalert

import androidx.annotation.StringRes

/**
 * How often the price is checked. [LIVE] = permanent WebSocket connection, others = periodic REST requests.
 *
 * The longest is a week. "Every 2 weeks" and "every month" (1.1–1.1.6) were removed: one
 * check costs almost no battery, and such a long interval only delayed alerts – it was anyway
 * shortened by reboots, updates and opening the app ([fromMinutes] turns them into a week).
 */
enum class CheckInterval(val minutes: Int, @StringRes val label: Int) {
    LIVE(0, R.string.interval_live),
    MIN_1(1, R.string.interval_1m),
    MIN_5(5, R.string.interval_5m),
    MIN_10(10, R.string.interval_10m),
    MIN_30(30, R.string.interval_30m),
    HOUR_1(60, R.string.interval_1h),
    HOUR_2(120, R.string.interval_2h),
    HOUR_4(240, R.string.interval_4h),
    HOUR_8(480, R.string.interval_8h),
    DAY_1(1440, R.string.interval_24h),
    DAY_3(3 * 1440, R.string.interval_3d),
    WEEK_1(7 * 1440, R.string.interval_1w);

    val isLive: Boolean get() = this == LIVE

    /** Time until the next check. */
    fun nextDelayMs(): Long = minutes * 60_000L

    companion object {
        /** For a new installation: "Every 5 minutes" (real time is not recommended). */
        val DEFAULT = MIN_5

        /**
         * Interval from the stored number of minutes. Longer than a week (former "every 2 weeks" and "every
         * month") is now "every week", any other unknown value – the default "every 5 minutes". Never
         * real time, which uses the most battery and data (0 = real time chosen deliberately).
         */
        fun fromMinutes(minutes: Int): CheckInterval =
            entries.firstOrNull { it.minutes == minutes } ?: if (minutes > WEEK_1.minutes) WEEK_1 else DEFAULT
    }
}
