package pl.btcalert

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
 * Foreground service of the real-time mode: keeps the Binance WebSocket ([BinanceLiveFeed]),
 * reacts to network changes, and checks the price through REST while the WebSocket is down.
 * Periodic modes do NOT use this service: checks are triggered by [AlarmScheduler], and the ongoing
 * notification is held by [StatusService].
 *
 * After every unlock the service posts the ongoing notification again, like [StatusService] –
 * otherwise HyperOS 3 folds it into "unimportant" until the next price change
 * ([Notifications.REPOST_AFTER_UNLOCK_MS]).
 */
class PriceMonitorService : Service(), BinanceLiveFeed.Listener {

    /** All logic runs on one thread – no races between network, OkHttp and timer events. */
    private val executor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())

    private var feed: BinanceLiveFeed? = null
    private var fallbackJob: Job? = null
    private var fxJob: Job? = null
    private var quietPairJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastNotificationAt = 0L
    private var lastPersistAt = 0L

    /** Price state in the ongoing notification title at the last refresh. */
    private var lastZone: PriceZone? = null

    @Volatile
    private var running = false

    /** Posting the ongoing notification again after unlocking (only on the service thread). */
    private var repostJob: Job? = null

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (StatusService.isUnlock(context, intent)) scope.launch { repostAfterUnlock() }
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        StatusService.registerUnlockReceiver(this, unlockReceiver) // EXPORTED – the reason is at this function
    }

    private fun repostAfterUnlock() {
        repostJob?.cancel()
        repostJob = scope.launch {
            delay(Notifications.REPOST_AFTER_UNLOCK_MS)
            updateNotification(force = true)
            if (running) Notifications.repostAlertsSilently(this@PriceMonitorService) // listed alerts get folded too
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            // "Stop" button in the notification (plain startService – without startForeground).
            MonitorController.stop(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }
        Notifications.ensureChannels(this)
        if (!enterForeground()) {
            // The system did not allow entering the foreground – the watchdog alarm will handle it.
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
                    f.setSymbols(liveSymbols()) // another currency = another pair to follow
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

        // Network change (Wi-Fi ↔ LTE), signal loss and return.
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
            // Without the callback these still work: data watchdog, delayed retries and the watchdog alarm.
        }
        restartFxJob()
        startQuietPairCheck()
    }

    /**
     * Illiquid pairs (e.g. BTC/MXN, BTC/ARS) may have no trades for an hour or more,
     * and the WebSocket sends little or nothing then. If there was no message from the pair for
     * [QUIET_PAIR_MS], its last price is fetched through REST – as in periodic mode.
     * Otherwise the price would switch to the NBP rate after 15 minutes, and vanish for ARS (no NBP).
     */
    private fun startQuietPairCheck() {
        quietPairJob?.cancel()
        quietPairJob = scope.launch {
            delay(QUIET_PAIR_FIRST_CHECK_MS) // the WebSocket has usually delivered the pair's price by then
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

    /** BTC/USDT always, plus the saved currency's pair, if any (e.g. BTC/JPY). */
    private fun liveSymbols(): List<String> {
        val pair = Currencies.of(Prefs(this).currency)?.binanceSymbol
        return listOfNotNull("BTCUSDT", pair?.takeIf { it != "BTCUSDT" })
    }

    /** Refreshing the NBP rate (if the currency needs it): every 15 min checks if it is over an hour old. */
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

    // --- BinanceLiveFeed.Listener (called on the service thread) ---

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
        if (!prefs.monitoring || !prefs.checkInterval.isLive) return // the service is just closing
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
        // A state change in the title ("📉 BTC below your minimum"…) right away, not after 15 s.
        val zone = Notifications.currentZone(this)
        updateNotification(force = zone != lastZone)
        lastZone = zone
    }

    /** Backup REST checks while the WebSocket delivers no data. */
    private fun ensureFallback() {
        if (fallbackJob?.isActive == true) return
        fallbackJob = scope.launch {
            delay(FALLBACK_START_DELAY_MS) // reconnecting usually takes 1–2 s – REST is not needed then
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
        executor.execute { f?.stop() } // the feed's state lives on the service thread
        scope.cancel()
        executor.shutdown()
        // Only this service's notification – after switching to periodic mode, the periodic one stays.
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

        /** @throws IllegalStateException when Android does not allow starting the service from the background. */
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
