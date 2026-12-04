package pl.btcalert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Odbiera alarmy i akcje z powiadomień: okresowe sprawdzenie ceny, strażnika trybu na żywo,
 * odświeżenie przyciskiem, sprawdzenie przy otwarciu aplikacji i po odblokowaniu (opcja), przycisk
 * „Zatrzymaj” i przesunięcie stałego powiadomienia, a w alertach przycisk „Zatrzymaj monitoring”
 * i usunięcie alertu z listy.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val side = intent.getStringExtra(EXTRA_SIDE)?.let { name -> AlertSide.entries.firstOrNull { it.name == name } }
        val ctx = AppLanguage.wrap(context.applicationContext)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                handle(ctx, action, side)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(ctx: Context, action: String, side: AlertSide?) {
        val prefs = Prefs(ctx)
        val interval = prefs.checkInterval
        when (action) {
            ACTION_POLL -> {
                if (!prefs.monitoring || interval.isLive) return
                poll(ctx, interval, reminders = true)
            }

            ACTION_WATCHDOG -> {
                if (!prefs.monitoring || !interval.isLive) return
                AlarmScheduler.scheduleWatchdog(ctx)
                val started = try {
                    // Jeśli usługa działa – sprawdzi stan połączenia; jeśli system ją zamknął – uruchomi się od nowa.
                    PriceMonitorService.start(ctx, PriceMonitorService.ACTION_HEALTH_CHECK)
                    true
                } catch (e: Exception) {
                    false
                }
                // Android nie pozwolił uruchomić usługi z tła – przynajmniej sprawdźmy cenę teraz.
                if (!started) PriceProcessor.checkOnce(ctx, checkAlerts = true, reminders = true)
            }

            // Przycisk „Odśwież teraz”: w trybie okresowym to pełne sprawdzenie,
            // więc następne liczy się od tej chwili (np. 13:45 + 2 h = 15:45), jak po każdym sprawdzeniu.
            // Bez kolejnego alertu „nadal…” – cenę widać wtedy na ekranie.
            ACTION_REFRESH -> {
                if (prefs.monitoring && !interval.isLive) poll(ctx, interval, reminders = false)
                else PriceProcessor.checkOnce(ctx, checkAlerts = prefs.monitoring, reminders = false)
            }

            // Otwarcie aplikacji: sprawdzenie z alertami i przypomnieniem „nadal…”, ale bez ruszania
            // harmonogramu – otwieranie aplikacji nie może odsuwać sprawdzeń w tle. Wyjątek: do
            // zaplanowanego zostało mniej niż 5 minut – wtedy to sprawdzenie je zastępuje.
            ACTION_OPEN_CHECK -> {
                if (prefs.monitoring && !interval.isLive) {
                    if (MonitorController.openReplacesScheduled(System.currentTimeMillis(), prefs.nextCheckAt, interval)) {
                        poll(ctx, interval, reminders = true)
                        return
                    }
                    PriceState.setStatus(LiveStatus(ConnState.POLLING))
                    val ok = PriceProcessor.checkOnce(ctx, checkAlerts = true, reminders = true)
                    if (!ok) CheckFailures.onFailure(ctx, background = false)
                    Notifications.showStatus(ctx) // nowa cena i godzina sprawdzenia, „następne” bez zmian
                } else {
                    PriceProcessor.checkOnce(ctx, checkAlerts = prefs.monitoring, reminders = false)
                }
            }

            // „Sprawdzaj też po odblokowaniu”: zwykłe sprawdzenie, tak jak z harmonogramu (także
            // „nadal…”), a następne liczy się od tej chwili.
            ACTION_UNLOCK_CHECK -> {
                if (!prefs.monitoring || interval.isLive || !prefs.checkOnUnlock) return
                poll(ctx, interval, reminders = true)
            }

            // Przycisk „Zatrzymaj” w stałym powiadomieniu (działa w każdym trybie).
            ACTION_STOP -> MonitorController.stop(ctx)

            // Przycisk „Zatrzymaj monitoring” w alercie – alert znika, tak jak po dotknięciu.
            ACTION_ALERT_STOP -> {
                MonitorController.stop(ctx)
                side?.let {
                    Notifications.cancelAlert(ctx, it)
                    AlertChecker.onCancelled(it)
                }
            }

            // Alert przesunięty albo usunięty przez „Wyczyść wszystko”: od teraz liczy się kwadrans
            // do kolejnego alertu, jeśli cena nadal będzie poza zakresem.
            ACTION_ALERT_REMOVED -> side?.let { AlertChecker.onRemoved(ctx, it) }

            // Użytkownik przesunął stałe powiadomienie – gdy jest włączone, pokazujemy je od razu ponownie.
            ACTION_STATUS_DISMISSED -> Notifications.onStatusDismissed(ctx)
        }
    }

    /**
     * Okresowe sprawdzenie: plan następnego od teraz, pomiar ceny, odświeżenie stałego powiadomienia.
     * [reminders] – czy wolno wysłać kolejny alert „nadal…” (nie po „Odśwież teraz”).
     */
    private suspend fun poll(ctx: Context, interval: CheckInterval, reminders: Boolean) {
        // Najpierw planujemy kolejne sprawdzenie – łańcuch nie przerwie się nawet przy błędzie.
        AlarmScheduler.schedulePoll(ctx, interval.nextDelayMs())
        // Stałe powiadomienie i jego usługa od razu, jeszcze przed zapytaniem o cenę: alarm daje
        // aplikacji tylko chwilę na uruchomienie usługi z tła (np. gdy system zamknął jej proces).
        Notifications.showStatus(ctx)
        PriceState.setStatus(LiveStatus(ConnState.POLLING))
        val ok = PriceProcessor.checkOnce(ctx, checkAlerts = true, reminders = reminders)
        if (!ok) {
            // Brak sieci / błąd serwera – spróbuj wcześniej niż za pełny interwał.
            AlarmScheduler.schedulePoll(ctx, minOf(interval.nextDelayMs(), RETRY_MS))
            // „Odśwież teraz” (bez przypomnień) to nie sprawdzenie w tle.
            CheckFailures.onFailure(ctx, background = reminders)
        }
        Notifications.showStatus(ctx) // nowa cena, godzina sprawdzenia i następnego sprawdzenia
    }

    companion object {
        const val ACTION_POLL = "pl.btcalert.POLL"
        const val ACTION_WATCHDOG = "pl.btcalert.WATCHDOG"
        const val ACTION_REFRESH = "pl.btcalert.REFRESH"
        const val ACTION_OPEN_CHECK = "pl.btcalert.OPEN_CHECK"
        const val ACTION_UNLOCK_CHECK = "pl.btcalert.UNLOCK_CHECK"
        const val ACTION_STOP = "pl.btcalert.STOP_MONITORING"
        const val ACTION_STATUS_DISMISSED = "pl.btcalert.STATUS_DISMISSED"
        const val ACTION_ALERT_STOP = "pl.btcalert.ALERT_STOP"
        const val ACTION_ALERT_REMOVED = "pl.btcalert.ALERT_REMOVED"

        /** Którego progu dotyczy akcja z alertu ([AlertSide.name]). */
        const val EXTRA_SIDE = "side"
        private const val RETRY_MS = 5 * 60_000L
    }
}
