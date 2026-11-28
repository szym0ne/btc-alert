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
 * Stałe połączenie WebSocket z Binance – jedno połączenie, kilka strumieni naraz:
 * zawsze BTCUSDT@miniTicker (cena w USD) i para wybranej waluty, jeśli ją ma (np. BTCEUR, BTCJPY),
 * ok. 1 wiadomość/s każdy, z automatycznym ponownym łączeniem.
 *
 * Kiedy łączymy się ponownie:
 *  - **zmiana sieci** (np. Wi-Fi → LTE): [onNetworkAvailable] z nową siecią → natychmiast,
 *  - **brak zasięgu** (np. winda): [onNetworkLost] → czekamy bez prób; po powrocie sieci → natychmiast,
 *  - **zerwane / "martwe" połączenie** (błąd, brak danych przez [STALE_MS]) → z rosnącym opóźnieniem
 *    1 s, 2 s, 4 s … maks. [MAX_BACKOFF_MS] (+ losowy rozrzut), żeby nie przekroczyć limitu połączeń Binance,
 *  - **limit 24 h Binance**: proaktywnie po [ROTATE_AFTER_MS]; jeśli Binance rozłączy wcześniej –
 *    zwykła ścieżka ponownego łączenia.
 *
 * Wszystkie metody muszą być wywoływane w [scope] opartym o JEDEN wątek –
 * dzięki temu stan nie wymaga synchronizacji.
 */
class BinanceLiveFeed(
    private val scope: CoroutineScope,
    private val client: OkHttpClient,
    private val listener: Listener,
    /** Pary do śledzenia, np. ["BTCUSDT", "BTCJPY"]. */
    private var symbols: List<String>,
) {
    interface Listener {
        /** [symbol] = para, np. "BTCUSDT" albo "BTCEUR". */
        fun onPrice(symbol: String, price: Double)
        fun onStatus(status: LiveStatus)
    }

    /** Zmiana śledzonych par (np. po zapisaniu innej waluty) – łączymy się od razu z nowym zestawem. */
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

    /** Zwiększany przy porzuceniu gniazda – zdarzenia ze starych połączeń są ignorowane. */
    private var generation = 0
    private var attempt = 0
    private var receivedOnCurrent = false
    private var reconnectJob: Job? = null
    private var watchdogJob: Job? = null
    private var rotationJob: Job? = null
    private var currentNetwork: Network? = null

    var networkAvailable = false
        private set

    /** True, gdy bieżące połączenie dostarcza dane. */
    var isLive = false
        private set

    /** Czas ostatniej wiadomości (SystemClock.elapsedRealtime). */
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

    /** Pojawiła się sieć domyślna – nowa (zmiana Wi-Fi/LTE) albo ta sama po utracie zasięgu. */
    fun onNetworkAvailable(network: Network) {
        if (!started) return
        val sameNetwork = network == currentNetwork
        currentNetwork = network
        networkAvailable = true
        // Ta sama sieć i mamy połączenie (np. pierwsze wywołanie zaraz po rejestracji) – nic nie robimy.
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
     * Wywoływane przez alarm-strażnika. Gdy telefon głęboko śpi, zwykłe timery stoją,
     * więc to jest zabezpieczenie na wypadek "martwego" połączenia, którego nikt nie zauważył.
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
        // Przy kolejnych próbach na zmianę serwer główny i zapasowy.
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

        // Strażnik danych: brak wiadomości przez STALE_MS = połączenie uznajemy za martwe.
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
        // Binance zamyka każde połączenie po 24 h – łączymy się ponownie chwilę wcześniej, na własnych warunkach.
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
            // Licznik prób zerujemy dopiero po pierwszych danych, a nie po samym otwarciu połączenia –
            // serwer, który akceptuje i od razu zamyka, nie wywoła pętli szybkich ponownych połączeń.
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
            return // połączymy się, gdy system zgłosi sieć (onNetworkAvailable)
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

    /** Zdarzenia z wątku OkHttp przenosimy do naszego wątku; ignorujemy te ze starych połączeń. */
    private fun post(gen: Int, block: () -> Unit) {
        scope.launch { if (started && gen == generation) block() }
    }

    /**
     * Wiadomość ze strumienia łączonego:
     * {"stream":"btcusdt@miniTicker","data":{"e":"24hrMiniTicker","s":"BTCUSDT","c":"60145.36",...}}
     * – "s" to para, "c" to ostatnia cena.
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
