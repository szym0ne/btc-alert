package pl.btcalert

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log

/** Jedno miejsce, które włącza / wyłącza monitoring zgodnie z wybraną częstotliwością. */
object MonitorController {
    private const val TAG = "MonitorController"

    /** Uruchamia (albo przełącza) monitoring wg aktualnych ustawień. Wywoływane po „Zapisz”, po restarcie telefonu itp. */
    fun start(context: Context) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        prefs.monitoring = true
        PriceState.setMonitoring(true)
        AlarmScheduler.cancelAll(app)
        Notifications.liveDismissed = false
        CheckFailures.clear(app)

        val interval = prefs.checkInterval
        if (interval.isLive) {
            AlarmScheduler.scheduleWatchdog(app)
            Notifications.showStatus(app) // stałe powiadomienie od razu; usługa przejmie je przy starcie
            try {
                PriceMonitorService.start(app, PriceMonitorService.ACTION_SETTINGS_CHANGED)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start live service now, the watchdog alarm will retry", e)
            }
        } else {
            PriceMonitorService.stop(app)
            PriceState.setStatus(LiveStatus(ConnState.POLLING))
            AlarmScheduler.schedulePoll(app, interval.nextDelayMs())
            Notifications.showStatus(app) // stałe powiadomienie także w trybie okresowym
            // Pierwsze sprawdzenie od razu, kolejne wg harmonogramu.
            app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_POLL))
        }
    }

    fun stop(context: Context) {
        val app = context.applicationContext
        Prefs(app).monitoring = false
        AlarmScheduler.cancelAll(app)
        PriceMonitorService.stop(app)
        Notifications.cancelStatus(app)
        CheckFailures.clear(app)
        PriceState.setMonitoring(false)
        PriceState.setStatus(LiveStatus(ConnState.STOPPED))
    }

    /** Po restarcie telefonu, aktualizacji aplikacji lub nadaniu uprawnienia do alarmów. */
    fun restoreIfEnabled(context: Context) {
        if (Prefs(context).monitoring) start(context)
    }

    /** Pełny restart (np. po zmianie języka – nowa usługa = nowe teksty powiadomień). */
    fun restart(context: Context) {
        val app = context.applicationContext
        if (!Prefs(app).monitoring) return
        PriceMonitorService.stop(app)
        start(app)
    }

    /** Przy otwarciu aplikacji: upewnij się, że monitoring nadal działa (np. system zamknął usługę). */
    fun ensureRunning(context: Context) {
        val app = context.applicationContext
        val prefs = Prefs(app)
        if (!prefs.monitoring) return
        if (prefs.checkInterval.isLive) {
            AlarmScheduler.scheduleWatchdog(app)
            try {
                PriceMonitorService.start(app, PriceMonitorService.ACTION_HEALTH_CHECK)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start live service", e)
            }
        } else {
            if (prefs.nextCheckAt < System.currentTimeMillis() - STALE_SCHEDULE_MS) {
                // Zaplanowany alarm przepadł (np. aplikacja została wymuszenie zatrzymana) – planujemy od nowa.
                AlarmScheduler.schedulePoll(app, prefs.checkInterval.nextDelayMs())
            }
            Notifications.showStatus(app) // na wypadek, gdyby powiadomienie zniknęło albo system zamknął jego usługę
        }
    }

    /** Po włączeniu / wyłączeniu stałego powiadomienia w ustawieniach. */
    fun applyStatusNotificationSetting(context: Context) {
        Notifications.liveDismissed = false
        Notifications.showStatus(context.applicationContext)
    }

    /**
     * Jednorazowe sprawdzenie ceny: przycisk „Odśwież teraz”.
     * W trybie okresowym następne sprawdzenie liczy się od tej chwili (np. 13:45 + 2 h = 15:45),
     * tak jak po każdym sprawdzeniu.
     */
    fun refreshNow(context: Context) {
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_REFRESH))
    }

    /**
     * Sprawdzenie przy każdym otwarciu aplikacji, także po powrocie do niej (tryby okresowe
     * i wyłączony monitoring – w trybie na żywo cenę dostarcza usługa). Może wysłać zaległy alert
     * „nadal…”, ale nie przesuwa następnego sprawdzenia w tle (poza [openReplacesScheduled]).
     * Najwyżej raz na minutę, patrz [openRefreshDue] – np. obrócenie ekranu albo szybkie przełączanie aplikacji nie
     * wysyła kolejnych zapytań.
     */
    fun refreshOnOpen(context: Context) {
        if (!autoRefreshDue()) return
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_OPEN_CHECK))
    }

    /**
     * „Sprawdzaj też po odblokowaniu” (tryby okresowe, wywołuje [StatusService]): zwykłe
     * sprawdzenie, tak jak z harmonogramu – także z przypomnieniem „nadal…” – a następne liczy się
     * od tej chwili. Najwyżej raz na minutę, wspólnie ze sprawdzeniem przy otwarciu aplikacji.
     */
    fun checkOnUnlock(context: Context) {
        if (!autoRefreshDue()) return
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_UNLOCK_CHECK))
    }

    /** Sprawdzenie przy otwarciu aplikacji albo po odblokowaniu – najwyżej raz na minutę. */
    private fun autoRefreshDue(): Boolean {
        val elapsed = SystemClock.elapsedRealtime()
        val due = openRefreshDue(
            now = System.currentTimeMillis(),
            lastCheckAt = PriceState.state.value.updatedAt,
            elapsed = elapsed,
            lastAttemptElapsed = lastAutoRefresh,
        )
        if (due) lastAutoRefresh = elapsed
        return due
    }

    /**
     * Czy przy otwarciu aplikacji sprawdzić cenę: nie, gdy ostatnie udane sprawdzenie ([lastCheckAt],
     * czas zegarowy) albo poprzednia taka próba ([lastAttemptElapsed], czas od uruchomienia telefonu)
     * były mniej niż minutę temu. Zegar cofnięty przez użytkownika (ostatnie sprawdzenie „w
     * przyszłości”) sprawdzenia nie blokuje.
     */
    fun openRefreshDue(now: Long, lastCheckAt: Long?, elapsed: Long, lastAttemptElapsed: Long?): Boolean {
        if (lastCheckAt != null && now - lastCheckAt in 0 until OPEN_REFRESH_EVERY_MS) return false
        if (lastAttemptElapsed != null && elapsed - lastAttemptElapsed in 0 until OPEN_REFRESH_EVERY_MS) return false
        return true
    }

    /**
     * Czy sprawdzenie przy otwarciu aplikacji zastępuje zaplanowane (następne liczy się wtedy od
     * otwarcia): do zaplanowanego zostało mniej niż 5 minut. Bez tego po otwarciu o 13:30 byłoby
     * „następne 13:32”. Nie dotyczy interwałów do 5 minut – tam każde otwarcie przesuwałoby
     * harmonogram. Zaplanowane nieznane albo zaległe ([nextCheckAt] w przeszłości) też zastępuje.
     */
    fun openReplacesScheduled(now: Long, nextCheckAt: Long, interval: CheckInterval): Boolean =
        interval.nextDelayMs() > OPEN_REPLACES_MS && nextCheckAt - now < OPEN_REPLACES_MS

    /**
     * Kiedy (czas od uruchomienia telefonu) ostatnio sprawdzaliśmy cenę przy otwarciu aplikacji
     * albo po odblokowaniu. Wspólny czas: odblokowanie i zaraz potem otwarcie aplikacji to jedno
     * zapytanie, a nie dwa.
     */
    @Volatile
    private var lastAutoRefresh: Long? = null

    private const val OPEN_REFRESH_EVERY_MS = 60_000L
    private const val OPEN_REPLACES_MS = 5 * 60_000L
    private const val STALE_SCHEDULE_MS = 2 * 60_000L
}
