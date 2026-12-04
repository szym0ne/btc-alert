package pl.btcalert

import android.content.Context

/** Nieudane sprawdzenia ceny od ostatniego udanego (zapisywane w [Prefs], żeby przetrwały zamknięcie aplikacji). */
data class FailureState(
    /** Ostatnie nieudane sprawdzenie, dowolne (System.currentTimeMillis); 0 – ostatnie się udało. */
    val failedAt: Long = 0L,
    /** Pierwsze nieudane sprawdzenie w tle z rzędu; 0 – nie było. */
    val firstAt: Long = 0L,
    /** Ile sprawdzeń w tle z rzędu się nie udało. */
    val count: Int = 0,
    /** Powiadomienie „Nie udało się sprawdzić ceny” już było – po usunięciu nie wraca. */
    val notified: Boolean = false,
)

/** Decyzje o nieudanych sprawdzeniach – bez Androida, żeby dało się je sprawdzić testami. */
object FailureLogic {
    const val NOTIFY_COUNT = 3

    /** Przy „co minutę” trzy próby to 2 minuty (np. winda) – dlatego także co najmniej 10 minut. */
    const val NOTIFY_AFTER_MS = 10 * 60_000L

    /** [background] – sprawdzenie w tle; otwarcie aplikacji i „Odśwież teraz” nie liczą się do serii. */
    fun failed(s: FailureState, now: Long, background: Boolean): FailureState =
        if (!background) s.copy(failedAt = now)
        else s.copy(failedAt = now, firstAt = if (s.firstAt > 0) s.firstAt else now, count = s.count + 1)

    /** Osobne powiadomienie: po 3 nieudanych próbach w tle i 10 minutach, raz na serię. */
    fun shouldNotify(s: FailureState): Boolean =
        !s.notified && s.count >= NOTIFY_COUNT && s.failedAt - s.firstAt >= NOTIFY_AFTER_MS
}

/**
 * Zapis wyniku sprawdzenia w trybach okresowych i pokazanie błędu: w oknie aplikacji i w stałym
 * powiadomieniu. Gdy stałe powiadomienie jest wyłączone – dopisek w alercie z listy i osobne ciche
 * powiadomienie po serii nieudanych prób.
 */
object CheckFailures {

    @Synchronized
    fun onSuccess(context: Context) {
        val prefs = Prefs(context)
        if (prefs.failures == FailureState()) return
        clear(context)
        Notifications.markAlerts(context, null)
    }

    /** Zmiana ustawień albo zatrzymanie monitoringu – bez śladu poprzednich błędów. */
    @Synchronized
    fun clear(context: Context) {
        Prefs(context).failures = FailureState()
        PriceState.setFailedAt(0L)
        Notifications.cancelCheckFailed(context)
    }

    /** Wywoływane po zaplanowaniu następnej próby, żeby pokazać jej godzinę. */
    @Synchronized
    fun onFailure(context: Context, background: Boolean) {
        val prefs = Prefs(context)
        if (!prefs.monitoring || prefs.checkInterval.isLive) return
        var s = FailureLogic.failed(prefs.failures, System.currentTimeMillis(), background)
        if (!prefs.statusNotificationEnabled) {
            Notifications.markAlerts(context, s.failedAt)
            if (FailureLogic.shouldNotify(s) && Notifications.checkFailed(context, s)) s = s.copy(notified = true)
        }
        prefs.failures = s
        PriceState.setFailedAt(s.failedAt)
    }
}
