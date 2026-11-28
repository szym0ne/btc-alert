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
 * odświeżenie (przycisk i otwarcie aplikacji), przycisk „Zatrzymaj” i przesunięcie stałego powiadomienia.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val ctx = AppLanguage.wrap(context.applicationContext)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                handle(ctx, action)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(ctx: Context, action: String) {
        val prefs = Prefs(ctx)
        val interval = prefs.checkInterval
        when (action) {
            ACTION_POLL -> {
                if (!prefs.monitoring || interval.isLive) return
                poll(ctx, interval)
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
                if (!started) PriceProcessor.checkOnce(ctx, checkAlerts = true)
            }

            // Przycisk „Odśwież teraz” i otwarcie aplikacji: w trybie okresowym to pełne sprawdzenie,
            // więc następne liczy się od tej chwili (np. 13:45 + 2 h = 15:45), jak po każdym sprawdzeniu.
            ACTION_REFRESH -> {
                if (prefs.monitoring && !interval.isLive) poll(ctx, interval)
                else PriceProcessor.checkOnce(ctx, checkAlerts = prefs.monitoring)
            }

            // Przycisk „Zatrzymaj” w stałym powiadomieniu (działa w każdym trybie).
            ACTION_STOP -> MonitorController.stop(ctx)

            // Użytkownik przesunął stałe powiadomienie – gdy jest włączone, pokazujemy je od razu ponownie.
            ACTION_STATUS_DISMISSED -> Notifications.onStatusDismissed(ctx)
        }
    }

    /** Okresowe sprawdzenie: plan następnego od teraz, pomiar ceny, odświeżenie stałego powiadomienia. */
    private suspend fun poll(ctx: Context, interval: CheckInterval) {
        // Najpierw planujemy kolejne sprawdzenie – łańcuch nie przerwie się nawet przy błędzie.
        AlarmScheduler.schedulePoll(ctx, interval.nextDelayMs())
        // Stałe powiadomienie i jego usługa od razu, jeszcze przed zapytaniem o cenę: alarm daje
        // aplikacji tylko chwilę na uruchomienie usługi z tła (np. gdy system zamknął jej proces).
        Notifications.showStatus(ctx)
        PriceState.setStatus(LiveStatus(ConnState.POLLING))
        val ok = PriceProcessor.checkOnce(ctx, checkAlerts = true)
        if (!ok) {
            // Brak sieci / błąd serwera – spróbuj wcześniej niż za pełny interwał.
            AlarmScheduler.schedulePoll(ctx, minOf(interval.nextDelayMs(), RETRY_MS))
        }
        Notifications.showStatus(ctx) // nowa cena, godzina sprawdzenia i następnego sprawdzenia
    }

    companion object {
        const val ACTION_POLL = "pl.btcalert.POLL"
        const val ACTION_WATCHDOG = "pl.btcalert.WATCHDOG"
        const val ACTION_REFRESH = "pl.btcalert.REFRESH"
        const val ACTION_STOP = "pl.btcalert.STOP_MONITORING"
        const val ACTION_STATUS_DISMISSED = "pl.btcalert.STATUS_DISMISSED"
        private const val RETRY_MS = 5 * 60_000L
    }
}
