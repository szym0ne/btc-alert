package pl.btcalert

import androidx.annotation.StringRes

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
    DAY_1(1440, R.string.interval_24h);

    val isLive: Boolean get() = this == LIVE
    val millis: Long get() = minutes * 60_000L

    companion object {
        fun fromMinutes(minutes: Int): CheckInterval = entries.firstOrNull { it.minutes == minutes } ?: LIVE
    }
}
