package pl.btcalert

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
 * Po każdym odblokowaniu usługa wysyła powiadomienie ponownie – inaczej HyperOS 3 zwija je do
 * „nieistotnych” ([Notifications.REPOST_AFTER_UNLOCK_MS]).
 */
class StatusService : Service() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val handler = Handler(Looper.getMainLooper())
    private val repost = Runnable {
        if (active) {
            Notifications.showStatus(this)
            Notifications.repostAlertsSilently(this) // alerty z listy też bywają zwijane
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!isUnlock(context, intent)) return
            handler.removeCallbacks(repost)
            handler.postDelayed(repost, Notifications.REPOST_AFTER_UNLOCK_MS)
            // „Sprawdzaj też po odblokowaniu” – działa tylko tu, bo tylko ta usługa słyszy odblokowanie.
            if (Prefs(context).checkOnUnlock) MonitorController.checkOnUnlock(context)
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerUnlockReceiver(this, unlockReceiver)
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
        true
    } catch (e: Exception) {
        Log.w(TAG, "Cannot enter the foreground", e)
        false
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacks(repost)
        unregisterReceiver(unlockReceiver)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "StatusService"

        /**
         * Odbiornik odblokowania ([Intent.ACTION_USER_PRESENT]) – wspólny dla tej usługi i
         * [PriceMonitorService]. Musi być EXPORTED: na czystym Androidzie (Pixel, GrapheneOS) ten
         * sygnał wysyła SystemUI, aplikacja z własnym uid, a nie system. Odbiornik NOT_EXPORTED
         * dostaje tylko sygnały od systemu i własnej aplikacji, więc Android go pomijał (test na
         * Pixelu 6a 30.11.2026 – w HyperOS działało). Bezpieczne: USER_PRESENT to sygnał chroniony,
         * zwykła aplikacja nie może go wysłać.
         */
        fun registerUnlockReceiver(context: Context, receiver: BroadcastReceiver) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON) // tylko dla telefonów bez blokady ekranu – [isUnlock]
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }

        /**
         * Czy sygnał oznacza odblokowanie: [Intent.ACTION_USER_PRESENT] albo włączenie ekranu
         * w telefonie bez blokady ekranu (ustawienie „Brak”). Tam Android może nie wysyłać
         * USER_PRESENT przy każdym włączeniu ekranu, bo nie ma czego odblokowywać. Przy blokadzie
         * ekranu (także samym przesunięciu) w chwili włączenia ekranu blokada jest widoczna, więc
         * czekamy na USER_PRESENT. Gdyby przyszły oba sygnały, nic się nie dubluje: ponowne wysłanie
         * jest jedno, a sprawdzenie ceny najwyżej raz na minutę.
         */
        fun isUnlock(context: Context, intent: Intent): Boolean = when (intent.action) {
            Intent.ACTION_USER_PRESENT -> true
            Intent.ACTION_SCREEN_ON -> !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
            else -> false
        }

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
