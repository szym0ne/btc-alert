package pl.btcalert

import android.net.Network
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import kotlin.random.Random

/**
 * Permanent WebSocket connection to Binance – one connection, several streams at once:
 * always BTCUSDT@miniTicker (price in USD) and the selected currency's pair, if any (e.g. BTCEUR, BTCJPY),
 * about 1 message/s each, with automatic reconnecting.
 *
 * When we reconnect:
 *  - **network change** (e.g. Wi-Fi → LTE): [onNetworkAvailable] with a new network → immediately,
 *  - **no signal** (e.g. an elevator): [onNetworkLost] → wait without trying; network back → immediately,
 *  - **broken / "dead" connection** (error, no data for [STALE_MS]) → with growing delay
 *    1 s, 2 s, 4 s … max. [MAX_BACKOFF_MS] (+ random jitter), not to exceed Binance's connection limit,
 *  - **Binance 24 h limit**: proactively after [ROTATE_AFTER_MS]; if Binance disconnects earlier –
 *    the usual reconnecting path.
 *
 * All methods must be called in a [scope] based on a SINGLE thread –
 * so the state needs no synchronization.
 */
class BinanceLiveFeed(
    private val scope: CoroutineScope,
    private val client: OkHttpClient,
    private val listener: Listener,
    /** Pairs to follow, e.g. ["BTCUSDT", "BTCJPY"]. */
    private var symbols: List<String>,
) {
    interface Listener {
        /** [symbol] = pair, e.g. "BTCUSDT" or "BTCEUR". */
        fun onPrice(symbol: String, price: Double)
        fun onStatus(status: LiveStatus)
    }

    /** Followed pairs changed (e.g. another currency saved) – connect with the new set right away. */
    fun setSymbols(newSymbols: List<String>) {
        if (newSymbols == symbols) return
        symbols = newSymbols
        if (started && networkAvailable) {
            attempt = 0
            connect()
        }
    }

    private var started = false
    private var socket: WebSocket? = null

    /** Incremented when a socket is abandoned – events from old connections are ignored. */
    private var generation = 0
    private var attempt = 0
    private var receivedOnCurrent = false
    private var reconnectJob: Job? = null
    private var watchdogJob: Job? = null
    private var rotationJob: Job? = null
    private var currentNetwork: Network? = null

    var networkAvailable = false
        private set

    /** True when the current connection delivers data. */
    var isLive = false
        private set

    /** Time of the last message (SystemClock.elapsedRealtime). */
    private var lastMessageAt = 0L

    fun start(activeNetwork: Network?) {
        if (started) return
        started = true
        currentNetwork = activeNetwork
        networkAvailable = activeNetwork != null
        if (networkAvailable) connect() else listener.onStatus(LiveStatus(ConnState.NO_NETWORK))
    }

    fun stop() {
        started = false
        reconnectJob?.cancel()
        abandonSocket(graceful = true)
    }

    /** A default network appeared – a new one (Wi-Fi/LTE change) or the same one after signal loss. */
    fun onNetworkAvailable(network: Network) {
        if (!started) return
        val sameNetwork = network == currentNetwork
        currentNetwork = network
        networkAvailable = true
        // Same network and we are connected (e.g. the first call right after registering) – do nothing.
        if (sameNetwork && (socket != null || reconnectJob?.isActive == true)) return
        attempt = 0
        connect()
    }

    fun onNetworkLost(network: Network) {
        if (!started || network != currentNetwork) return
        currentNetwork = null
        networkAvailable = false
        reconnectJob?.cancel()
        abandonSocket(graceful = false)
        listener.onStatus(LiveStatus(ConnState.NO_NETWORK))
    }

    /**
     * Called by the watchdog alarm. Ordinary timers stop in deep sleep,
     * so this is a safeguard against a "dead" connection nobody noticed.
     */
    fun checkHealth() {
        if (!started) return
        val stale = SystemClock.elapsedRealtime() - lastMessageAt > STALE_MS
        when {
            socket != null && stale -> handleDisconnect()
            socket == null && reconnectJob?.isActive != true && networkAvailable -> connect()
        }
    }

    private fun connect() {
        if (!started) return
        reconnectJob?.cancel()
        abandonSocket(graceful = true)
        val gen = generation
        // Alternate between the main and the backup server on consecutive attempts.
        val streams = symbols.joinToString("/") { it.lowercase() + "@miniTicker" }
        val url = HOSTS[attempt % HOSTS.size] + "/stream?streams=" + streams
        lastMessageAt = SystemClock.elapsedRealtime()
        receivedOnCurrent = false
        listener.onStatus(
            if (attempt == 0) LiveStatus(ConnState.CONNECTING) else LiveStatus(ConnState.RECONNECTING, attempt)
        )

        socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                post(gen) { onOpened(gen) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                post(gen) { onText(text) }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                post(gen) { handleDisconnect() }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                post(gen) { handleDisconnect() }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                post(gen) { handleDisconnect() }
            }
        })

        // Data watchdog: no message for STALE_MS = the connection is considered dead.
        watchdogJob = scope.launch {
            while (isActive) {
                delay(WATCHDOG_TICK_MS)
                if (SystemClock.elapsedRealtime() - lastMessageAt > STALE_MS) {
                    handleDisconnect()
                    break
                }
            }
        }
    }

    private fun onOpened(gen: Int) {
        // Binance closes every connection after 24 h – reconnect a moment earlier, on our own terms.
        rotationJob = scope.launch {
            delay(ROTATE_AFTER_MS)
            if (gen == generation) {
                attempt = 0
                connect()
            }
        }
    }

    private fun onText(text: String) {
        val (symbol, price) = parseTicker(text) ?: return
        lastMessageAt = SystemClock.elapsedRealtime()
        if (!receivedOnCurrent) {
            // Reset the attempt counter only after the first data, not on merely opening a connection –
            // a server that accepts and closes at once will not cause a fast reconnect loop.
            receivedOnCurrent = true
            attempt = 0
            isLive = true
            listener.onStatus(LiveStatus(ConnState.LIVE))
        }
        listener.onPrice(symbol, price)
    }

    private fun handleDisconnect() {
        if (!started) return
        abandonSocket(graceful = false)
        if (!networkAvailable) {
            listener.onStatus(LiveStatus(ConnState.NO_NETWORK))
            return // connect when the system reports a network (onNetworkAvailable)
        }
        val delayMs = backoffMs(attempt)
        attempt++
        listener.onStatus(LiveStatus(ConnState.RECONNECTING, attempt))
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            connect()
        }
    }

    private fun abandonSocket(graceful: Boolean) {
        generation++
        watchdogJob?.cancel()
        watchdogJob = null
        rotationJob?.cancel()
        rotationJob = null
        isLive = false
        socket?.let { if (graceful) it.close(1000, null) else it.cancel() }
        socket = null
    }

    /** Events from the OkHttp thread are moved to ours; those from old connections are ignored. */
    private fun post(gen: Int, block: () -> Unit) {
        scope.launch { if (started && gen == generation) block() }
    }

    /**
     * Combined stream message:
     * {"stream":"btcusdt@miniTicker","data":{"e":"24hrMiniTicker","s":"BTCUSDT","c":"60145.36",...}}
     * – "s" is the pair, "c" is the last price.
     */
    private fun parseTicker(text: String): Pair<String, Double>? = try {
        val json = JSONObject(text)
        val data = json.optJSONObject("data") ?: json
        val symbol = data.optString("s")
        val price = data.optString("c").toDoubleOrNull()
        if (symbol.isNotEmpty() && price != null) symbol to price else null
    } catch (e: Exception) {
        null
    }

    private fun backoffMs(attempt: Int): Long {
        val base = (1_000L shl attempt.coerceAtMost(6)).coerceAtMost(MAX_BACKOFF_MS)
        val jitter = (base * 0.2 * (Random.nextDouble() * 2 - 1)).toLong()
        return (base + jitter).coerceAtLeast(500L)
    }

    companion object {
        private val HOSTS = listOf(
            "wss://stream.binance.com:443",
            "wss://data-stream.binance.vision",
        )
        private const val STALE_MS = 30_000L
        private const val WATCHDOG_TICK_MS = 5_000L
        private const val MAX_BACKOFF_MS = 60_000L
        private const val ROTATE_AFTER_MS = (23 * 60 + 50) * 60_000L // 23 h 50 min
    }
}
