package pl.btcalert

import android.content.Context
import android.content.Intent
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
            AlarmScheduler.schedulePoll(app, interval.millis)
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
                AlarmScheduler.schedulePoll(app, prefs.checkInterval.millis)
            }
            Notifications.showStatus(app) // na wypadek, gdyby stałe powiadomienie zniknęło
        }
    }

    /** Po włączeniu / wyłączeniu stałego powiadomienia w ustawieniach. */
    fun applyStatusNotificationSetting(context: Context) {
        Notifications.liveDismissed = false
        Notifications.showStatus(context.applicationContext)
    }

    /** Jednorazowe sprawdzenie ceny (przycisk „Odśwież teraz”). */
    fun refreshNow(context: Context) {
        val app = context.applicationContext
        app.sendBroadcast(Intent(app, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_REFRESH))
    }

    private const val STALE_SCHEDULE_MS = 2 * 60_000L
}
