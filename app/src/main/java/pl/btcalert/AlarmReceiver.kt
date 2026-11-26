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
 * ręczne odświeżenie, przycisk „Zatrzymaj” i przesunięcie stałego powiadomienia.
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
                // Najpierw planujemy kolejne sprawdzenie – łańcuch nie przerwie się nawet przy błędzie.
                AlarmScheduler.schedulePoll(ctx, interval.millis)
                PriceState.setStatus(LiveStatus(ConnState.POLLING))
                val ok = PriceProcessor.checkOnce(ctx, checkAlerts = true)
                if (!ok) {
                    // Brak sieci / błąd serwera – spróbuj wcześniej niż za pełny interwał.
                    AlarmScheduler.schedulePoll(ctx, minOf(interval.millis, RETRY_MS))
                }
                Notifications.showStatus(ctx) // nowa cena, godzina sprawdzenia i następnego sprawdzenia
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

            ACTION_REFRESH -> {
                PriceProcessor.checkOnce(ctx, checkAlerts = prefs.monitoring)
                if (prefs.monitoring && !interval.isLive) Notifications.showStatus(ctx)
            }

            // Przycisk „Zatrzymaj” w stałym powiadomieniu (działa w każdym trybie).
            ACTION_STOP -> MonitorController.stop(ctx)

            // Użytkownik przesunął stałe powiadomienie – gdy jest włączone, pokazujemy je od razu ponownie.
            ACTION_STATUS_DISMISSED -> Notifications.onStatusDismissed(ctx)
        }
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
