package pl.btcalert

import androidx.annotation.StringRes

/**
 * Częstotliwość sprawdzania ceny. [LIVE] = stałe połączenie WebSocket, pozostałe = okresowe zapytania REST.
 *
 * Najdłuższy jest tydzień. „Co 2 tygodnie” i „co miesiąc” (1.1–1.1.6) zostały usunięte: jedno
 * sprawdzenie prawie nie kosztuje baterii, a tak długi interwał tylko opóźniał alerty – i tak
 * skracały go restart telefonu, aktualizacja i otwarcie aplikacji ([fromMinutes] zamienia je na tydzień).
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

    /** Czas do następnego sprawdzenia. */
    fun nextDelayMs(): Long = minutes * 60_000L

    companion object {
        /** Dla nowej instalacji: „Co 5 minut” (tryb na żywo jest niezalecany). */
        val DEFAULT = MIN_5

        /**
         * Interwał z zapisanej liczby minut. Dłuższe niż tydzień (dawne „co 2 tygodnie” i „co
         * miesiąc”) to teraz „co tydzień”, a inna nieznana wartość – domyślne „co 5 minut”. Nigdy
         * nie „Na żywo”, które zużywa najwięcej baterii i danych (0 = świadomie wybrany tryb na żywo).
         */
        fun fromMinutes(minutes: Int): CheckInterval =
            entries.firstOrNull { it.minutes == minutes } ?: if (minutes > WEEK_1.minutes) WEEK_1 else DEFAULT
    }
}
