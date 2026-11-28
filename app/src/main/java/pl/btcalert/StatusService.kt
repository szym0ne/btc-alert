package pl.btcalert

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Usługa pierwszoplanowa trybów okresowych: trzyma stałe powiadomienie „BTC Alert aktywny”, gdy
 * jest ono włączone. Poza tym nic nie robi – nie ma wątków ani połączeń. Cenę sprawdzają alarmy
 * ([AlarmScheduler], [AlarmReceiver]), a treść powiadomienia odświeża [Notifications.showStatus].
 *
 * Dlaczego usługa, a nie zwykłe powiadomienie: zwykłe powiadomienie nie chroni procesu aplikacji.
 * Między sprawdzeniami działa on wtedy w tle bez żadnej usługi i Xiaomi (HyperOS) po kilku
 * godzinach bezczynności potrafi zamknąć aplikację tak jak „Wymuś zatrzymanie” – Android usuwa
 * przy tym jej powiadomienia i alarmy. Proces z usługą pierwszoplanową system zamyka znacznie
 * rzadziej, a jej powiadomienia nie usuwa nic poza zatrzymaniem usługi (tak działa np. Screen Time).
 *
 * Przy włączeniu ekranu i odblokowaniu usługa wysyła powiadomienie ponownie, jeśli jest starsze
 * niż godzina – inaczej HyperOS 3 zwija je po 6 godzinach do „nieistotnych”
 * ([Notifications.statusRefreshDue]).
 */
class StatusService : Service() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshIfStale()
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT) // odblokowanie
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun refreshIfStale() {
        if (active && Notifications.statusRefreshDue(SystemClock.elapsedRealtime(), Notifications.periodicPostedAt)) {
            Notifications.showStatus(this)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifications.ensureChannels(this)
        // Po startForegroundService() Android wymaga startForeground() – także gdy usługa zaraz się zamknie.
        // stopSelf(startId), a nie stopSelf(): nowsze, jeszcze nieobsłużone uruchomienie zostaje ważne
        // (zatrzymanie usługi przed jego startForeground() Android kończy zamknięciem aplikacji z błędem).
        if (!enterForeground()) {
            stopSelf(startId) // zostaje zwykłe powiadomienie z Notifications.showStatus
            return START_NOT_STICKY
        }
        if (!shouldRun(this)) {
            // Zanim usługa wystartowała: monitoring zatrzymany, tryb na żywo albo powiadomienie wyłączone.
            active = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        active = true
        return START_STICKY // jeśli system zamknie proces, uruchomi usługę ponownie
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, Notifications.ID_PERIODIC, Notifications.status(this), type)
        Notifications.markPeriodicPosted()
        true
    } catch (e: Exception) {
        Log.w(TAG, "Cannot enter the foreground", e)
        false
    }

    override fun onDestroy() {
        active = false
        unregisterReceiver(screenReceiver)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "StatusService"

        /** Usługa jest na pierwszym planie (po startForeground) i nikt jej właśnie nie zatrzymuje. */
        @Volatile
        var active = false
            private set

        /** Tryb okresowy z włączonym stałym powiadomieniem. */
        fun shouldRun(context: Context): Boolean {
            val prefs = Prefs(context)
            return prefs.monitoring && !prefs.checkInterval.isLive && prefs.statusNotificationEnabled
        }

        /**
         * Uruchamia usługę, jeśli nie działa (np. system zamknął proces). Gdy Android nie pozwala
         * uruchomić jej z tła, zostaje samo zwykłe powiadomienie z [Notifications.showStatus].
         */
        fun ensureStarted(context: Context) {
            if (active) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, StatusService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start the status service now, keeping a plain notification", e)
            }
        }

        /**
         * Zatrzymuje usługę, jeśli działa. Usługi uruchomionej, ale jeszcze przed startForeground(),
         * nie zatrzymujemy z zewnątrz (Android zamknąłby wtedy aplikację z błędem) – sama sprawdzi
         * ustawienia ([shouldRun]) i się zamknie. Dlatego ustawienia trzeba zapisać przed [stop].
         */
        fun stop(context: Context) {
            if (!active) return
            active = false
            context.stopService(Intent(context, StatusService::class.java))
        }
    }
}
