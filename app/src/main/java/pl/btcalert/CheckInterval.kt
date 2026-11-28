package pl.btcalert

import androidx.annotation.StringRes
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Częstotliwość sprawdzania ceny. [LIVE] = stałe połączenie WebSocket, pozostałe = okresowe zapytania REST. */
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
    WEEK_1(7 * 1440, R.string.interval_1w),
    WEEK_2(14 * 1440, R.string.interval_2w),

    /** Ten sam dzień w następnym miesiącu (31.01 → ostatni dzień lutego). [minutes] służy tylko do zapisu. */
    MONTH_1(30 * 1440, R.string.interval_1mo);

    val isLive: Boolean get() = this == LIVE

    /** Czas do następnego sprawdzenia, licząc od [now]. */
    fun nextDelayMs(now: Long = System.currentTimeMillis()): Long =
        if (this == MONTH_1) {
            val start = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
            Duration.between(start, start.plusMonths(1)).toMillis()
        } else {
            minutes * 60_000L
        }

    companion object {
        fun fromMinutes(minutes: Int): CheckInterval = entries.firstOrNull { it.minutes == minutes } ?: LIVE
    }
}
