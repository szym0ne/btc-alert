package pl.btcalert

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Usługa pierwszoplanowa trybu „Na żywo”: utrzymuje WebSocket z Binance ([BinanceLiveFeed]),
 * reaguje na zmiany sieci, a gdy WebSocket jest rozłączony – sprawdza cenę zapasowo przez REST.
 * Tryby okresowe NIE używają tej usługi: sprawdzenia budzi [AlarmScheduler], a stałe powiadomienie
 * trzyma [StatusService].
 *
 * Po każdym odblokowaniu usługa wysyła stałe powiadomienie ponownie, tak jak [StatusService] –
 * inaczej HyperOS 3 zwija je do „nieistotnych” do najbliższej zmiany ceny
 * ([Notifications.REPOST_AFTER_UNLOCK_MS]).
 */
class PriceMonitorService : Service(), BinanceLiveFeed.Listener {

    /** Cała logika działa na jednym wątku – bez wyścigów między zdarzeniami sieci, OkHttp i timerów. */
    private val executor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())

    private var feed: BinanceLiveFeed? = null
    private var fallbackJob: Job? = null
    private var fxJob: Job? = null
    private var quietPairJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastNotificationAt = 0L
    private var lastPersistAt = 0L

    /** Stan ceny w tytule stałego powiadomienia przy ostatnim odświeżeniu. */
    private var lastZone: PriceZone? = null

    @Volatile
    private var running = false

    /** Ponowne wysłanie stałego powiadomienia po odblokowaniu (tylko na wątku usługi). */
    private var repostJob: Job? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            scope.launch { repostAfterUnlock() }
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this, unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun repostAfterUnlock() {
        repostJob?.cancel()
        repostJob = scope.launch {
            delay(Notifications.REPOST_AFTER_UNLOCK_MS)
            updateNotification(force = true)
            if (running) Notifications.repostAlertsSilently(this@PriceMonitorService) // alerty z listy też bywają zwijane
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            // Przycisk "Zatrzymaj" w powiadomieniu (zwykłe startService – bez startForeground).
            MonitorController.stop(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }
        Notifications.ensureChannels(this)
        if (!enterForeground()) {
            // System nie pozwolił wejść na pierwszy plan – zadziała alarm-strażnik.
            stopSelf()
            return START_NOT_STICKY
        }
        val prefs = Prefs(this)
        if (!prefs.monitoring || !prefs.checkInterval.isLive) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        scope.launch {
            val f = feed
            when {
                f == null -> startLive()
                action == ACTION_HEALTH_CHECK -> healthCheck(f)
                action == ACTION_SETTINGS_CHANGED -> {
                    f.setSymbols(liveSymbols()) // inna waluta = inna para do śledzenia
                    restartFxJob()
                    updateNotification(force = true)
                }
            }
        }
        return START_STICKY
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, Notifications.ID_LIVE, Notifications.status(this), type)
        true
    } catch (e: Exception) {
        false
    }

    private fun startLive() {
        val cm = getSystemService(ConnectivityManager::class.java)
        val f = BinanceLiveFeed(scope, Http.wsClient, this, liveSymbols())
        feed = f
        f.start(cm.activeNetwork)

        // Zmiana sieci (Wi-Fi ↔ LTE), utrata i powrót zasięgu.
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch { feed?.onNetworkAvailable(network) }
            }

            override fun onLost(network: Network) {
                scope.launch { feed?.onNetworkLost(network) }
            }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (e: Exception) {
            // Bez callbacku nadal działają: strażnik danych, ponawianie z opóźnieniem i alarm-strażnik.
        }
        restartFxJob()
        startQuietPairCheck()
    }

    /**
     * Mało płynne pary (np. BTC/MXN, BTC/ARS) potrafią nie mieć transakcji przez godzinę i dłużej,
     * a WebSocket wysyła wtedy niewiele albo nic. Gdy z pary waluty nie było wiadomości przez
     * [QUIET_PAIR_MS], pobieramy jej ostatnią cenę przez REST – tak jak w trybie okresowym.
     * Bez tego cena przechodziłaby po 15 minutach na kurs NBP, a w ARS (bez zapasu NBP) znikała.
     */
    private fun startQuietPairCheck() {
        quietPairJob?.cancel()
        quietPairJob = scope.launch {
            delay(QUIET_PAIR_FIRST_CHECK_MS) // po starcie WebSocket zwykle zdąży już dostarczyć cenę pary
            while (isActive) {
                val currency = Prefs(this@PriceMonitorService).currency
                val hasPair = currency != "usd" && Currencies.of(currency)?.binanceSymbol != null
                val lastAt = PriceState.state.value.direct[currency]?.at ?: 0L
                val quiet = System.currentTimeMillis() - lastAt >= QUIET_PAIR_MS
                if (hasPair && quiet && feed?.networkAvailable == true) restCheck()
                delay(QUIET_PAIR_CHECK_MS)
            }
        }
    }

    /** BTC/USDT zawsze, a do tego para zapisanej waluty, jeśli ją ma (np. BTC/JPY). */
    private fun liveSymbols(): List<String> {
        val pair = Currencies.of(Prefs(this).currency)?.binanceSymbol
        return listOfNotNull("BTCUSDT", pair?.takeIf { it != "BTCUSDT" })
    }

    /** Odświeżanie kursu NBP (gdy waluta go potrzebuje): co 15 min sprawdza, czy kurs ma ponad godzinę. */
    private fun restartFxJob() {
        fxJob?.cancel()
        fxJob = scope.launch {
            while (isActive) {
                val ctx = this@PriceMonitorService
                val rates = if (Currencies.needsNbp(Prefs(ctx).currency)) NbpRates.refreshIfStale(ctx) else NbpRates.current(ctx)
                PriceState.setFx(rates)
                delay(if (rates == null) FX_RETRY_MS else FX_CHECK_MS)
            }
        }
    }

    // --- BinanceLiveFeed.Listener (wywoływane na wątku usługi) ---

    override fun onPrice(symbol: String, price: Double) {
        fallbackJob?.cancel()
        fallbackJob = null
        val quote = if (symbol == "BTCUSDT") {
            PriceSources.Quote(usd = price, direct = emptyMap(), source = PriceSource.BINANCE_WS)
        } else {
            val currency = Currencies.bySymbol(symbol) ?: return
            PriceSources.Quote(usd = null, direct = mapOf(currency.code to price), source = PriceSource.BINANCE_WS)
        }
        handleQuote(quote)
    }

    override fun onStatus(status: LiveStatus) {
        val prefs = Prefs(this)
        if (!prefs.monitoring || !prefs.checkInterval.isLive) return // usługa właśnie się zamyka
        PriceState.setStatus(status)
        if (status.state == ConnState.CONNECTING || status.state == ConnState.RECONNECTING) ensureFallback()
        updateNotification(force = true)
    }

    // ---

    private fun handleQuote(quote: PriceSources.Quote) {
        val now = SystemClock.elapsedRealtime()
        val persist = now - lastPersistAt > PERSIST_EVERY_MS
        if (persist) lastPersistAt = now
        PriceProcessor.process(this, quote, persist = persist, checkAlerts = true, reminders = true)
        // Zmiana stanu w tytule („📉 BTC poniżej minimum”…) od razu, a nie dopiero po 15 s.
        val zone = Notifications.currentZone(this)
        updateNotification(force = zone != lastZone)
        lastZone = zone
    }

    /** Zapasowe sprawdzanie przez REST, dopóki WebSocket nie dostarcza danych. */
    private fun ensureFallback() {
        if (fallbackJob?.isActive == true) return
        fallbackJob = scope.launch {
            delay(FALLBACK_START_DELAY_MS) // zwykle ponowne połączenie trwa 1–2 s – wtedy REST jest zbędny
            while (isActive) {
                if (feed?.networkAvailable == true) restCheck()
                delay(FALLBACK_INTERVAL_MS)
            }
        }
    }

    private suspend fun restCheck() {
        try {
            handleQuote(PriceSources.fetchRest(listOf(Prefs(this).currency)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PriceState.setError(getString(R.string.error_fetch, e.message ?: e.javaClass.simpleName))
        }
    }

    private fun healthCheck(f: BinanceLiveFeed) {
        f.checkHealth()
        if (!f.isLive) scope.launch { restCheck() }
    }

    private fun updateNotification(force: Boolean) {
        if (!running) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastNotificationAt < NOTIFICATION_EVERY_MS) return
        lastNotificationAt = now
        Notifications.showStatus(this)
    }

    override fun onDestroy() {
        running = false
        runCatching { unregisterReceiver(unlockReceiver) }
        networkCallback?.let { cb ->
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(cb) }
        }
        networkCallback = null
        val f = feed
        feed = null
        executor.execute { f?.stop() } // stan feedu żyje na wątku usługi
        scope.cancel()
        executor.shutdown()
        // Tylko powiadomienie tej usługi – po przełączeniu na tryb okresowy jego powiadomienie zostaje.
        Notifications.cancelLive(this)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "pl.btcalert.STOP"
        const val ACTION_HEALTH_CHECK = "pl.btcalert.HEALTH_CHECK"
        const val ACTION_SETTINGS_CHANGED = "pl.btcalert.SETTINGS_CHANGED"

        private const val FALLBACK_START_DELAY_MS = 10_000L
        private const val FALLBACK_INTERVAL_MS = 30_000L
        private const val NOTIFICATION_EVERY_MS = 15_000L
        private const val PERSIST_EVERY_MS = 60_000L
        private const val FX_CHECK_MS = 15 * 60_000L
        private const val FX_RETRY_MS = 60_000L
        private const val QUIET_PAIR_MS = 5 * 60_000L
        private const val QUIET_PAIR_CHECK_MS = 60_000L
        private const val QUIET_PAIR_FIRST_CHECK_MS = 15_000L

        /** @throws IllegalStateException gdy Android nie pozwala uruchomić usługi z tła. */
        fun start(context: Context, action: String? = null) {
            ContextCompat.startForegroundService(
                context, Intent(context, PriceMonitorService::class.java).setAction(action)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PriceMonitorService::class.java))
        }
    }
}
