package pl.btcalert

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min

/** A server's answer, whatever its HTTP code. [retryAfter] – how many seconds it asked to wait, if it did. */
class HttpAnswer(val code: Int, val body: String, val retryAfter: Long?)

/** Who the prices on the chart come from. */
enum class ChartSource { BINANCE, COINGECKO }

/** Prices for the chart in one currency, oldest first. No [points] – there was no trading in that period. */
data class PriceHistory(
    val points: List<PricePoint>,
    val source: ChartSource,
    val interval: ChartInterval,
    /** When the first candle began, if that is later than the period (BTC/ARS is traded since June 2023). */
    val dataSince: Long?,
    /** Until then the same prices come from memory; those of past days do not change any more. */
    val validUntil: Long,
)

/** Reasons for no chart that the screen explains. Any other [IOException] – a server failed. */
sealed class ChartException(message: String, cause: Throwable? = null) : IOException(message, cause) {

    /** Binance or CoinGecko told us to wait. Asking again before [retryAt] would only make it longer. */
    class TooManyRequests(val retryAt: Long) : ChartException("Too many requests")

    /** There are prices in USD, but no exchange rates for them – better no chart than one in a wrong currency. */
    class NoEcbRates(cause: Throwable) : ChartException("No ECB rates (${cause.message})", cause)

    /** The pair is suspended or withdrawn: Binance has no current prices for it. */
    class Unavailable(symbol: String) : ChartException("No current prices of $symbol")
}

/**
 * Price history for the chart: candles from Binance, outside USD and ARS converted at the ECB rates of their time,
 * with CoinGecko as a stand-in for the last year. Everything downloaded stays in memory only.
 *
 * Separate from the alerts on purpose ([PriceSources], [Http]): its own HTTP client, its own limits and memory,
 * so nothing that happens on the chart can delay or break a price check.
 *
 * @param get HTTP request, replaced in tests like the other two.
 * @param ecbHistory gives the ECB history file to the function; what it does not read is not downloaded.
 */
class HistorySources(
    private val get: suspend (url: String) -> HttpAnswer,
    private val ecbHistory: suspend (read: (InputStream) -> List<FxRates.DayRate>) -> List<FxRates.DayRate>,
    private val clock: () -> Long,
) {
    /** What to ask Binance for ([query], also the key in memory) and which time it covers; [end] – null: up to now. */
    private class Wanted(val symbol: String, val interval: ChartInterval, val query: String, val start: Long, val end: Long?)

    /** Rates of one currency and the dollar from the day [since] on. */
    private class EcbRates(val since: LocalDate, val rates: List<FxRates.DayRate>, val fetchedAt: Long)

    private val prices = Recent<PriceHistory>(20)
    private val ecbRates = Recent<EcbRates>(5)

    @Volatile
    private var binanceBlockedUntil = 0L

    @Volatile
    private var coinGeckoBlockedUntil = 0L

    /**
     * BTC price in [currency] over [range]; the days of [ChartRange.Days] are days in [zone]. Cancelling the
     * coroutine stops the requests.
     * @throws IOException [NoInternetException], [ChartException] or the error of the last server asked.
     */
    suspend fun load(currency: String, range: ChartRange, zone: ZoneId): PriceHistory = withContext(Dispatchers.Default) {
        val converted = Currencies.needsFx(currency)
        val symbol = if (converted) "BTCUSDT" else Currencies.of(currency)?.binanceSymbol ?: throw ChartException.Unavailable(currency)
        val wanted = wanted(symbol, range, zone)
        // At the same time as the prices. Its failure waits for the result from Binance, so that without internet
        // the screen says just that.
        val rates = if (converted) async { attempt { ecbRates(currency, wanted) } } else null
        val history = prices(wanted)
        if (rates == null) return@withContext history
        if (history.points.isEmpty()) {
            rates.cancel()
            return@withContext history
        }
        val series = attempt {
            ChartMath.usdRates(rates.await().getOrThrow(), currency, history.points.first().time, history.points.last().time)
        }.getOrElse {
            // An incomplete answer must not stay in memory – "Try again" would never help.
            if (it is IllegalArgumentException) ecbRates.clear()
            throw ChartException.NoEcbRates(it)
        }
        history.copy(points = ChartMath.convert(history.points, series))
    }

    private fun wanted(symbol: String, range: ChartRange, zone: ZoneId): Wanted = when (range) {
        is ChartRange.Last -> {
            val p = range.period
            val start = if (p.days == null) FIRST_DAY else clock() - p.days * DAY_MS
            Wanted(symbol, p.interval, "symbol=$symbol&interval=${p.interval.code}&limit=${p.limit}", start, null)
        }
        is ChartRange.Days -> {
            val start = range.first.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = range.last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val interval = ChartMath.pickInterval(start, end - 1)
            val query = "symbol=$symbol&interval=${interval.code}&startTime=$start&endTime=${end - 1}&limit=${ChartMath.MAX_CANDLES}"
            Wanted(symbol, interval, query, start, end)
        }
    }

    // --- Prices ---

    private suspend fun prices(wanted: Wanted): PriceHistory {
        prices.removeIf { it.validUntil <= clock() }
        prices[wanted.query]?.let { return it }
        if (clock() < binanceBlockedUntil) throw ChartException.TooManyRequests(binanceBlockedUntil)
        val errors = mutableListOf<Exception>()
        val sources = PriceSources.binanceHosts.map { host -> suspend { binance(host, wanted) } } +
            listOfNotNull(suspend { coinGecko(wanted) }.takeIf { coinGeckoHas(wanted) })
        for (source in sources) {
            try {
                return source().also { prices[wanted.query] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ChartException.TooManyRequests) {
                throw e
            } catch (e: Exception) {
                errors += e
            }
        }
        throw PriceSources.failure(errors)
    }

    private suspend fun binance(host: String, wanted: Wanted): PriceHistory {
        val answer = get("$host/api/v3/klines?${wanted.query}")
        val now = clock()
        if (answer.code == 429 || answer.code == 418) {
            binanceBlockedUntil = now + (answer.retryAfter ?: DEFAULT_WAIT_S) * 1_000
            throw ChartException.TooManyRequests(binanceBlockedUntil)
        }
        if (answer.code == 400) throw ChartException.Unavailable(wanted.symbol) // "Invalid symbol."
        if (answer.code != 200) throw IOException("HTTP ${answer.code}")
        val candles = ChartMath.parseKlines(answer.body, now)
        val upToNow = wanted.end == null || wanted.end > now
        // A suspended pair still returns its last candles, without any error.
        if (upToNow && candles.isNotEmpty() && now - candles.last().time > DAY_MS) throw ChartException.Unavailable(wanted.symbol)
        // The last candle may reach beyond the chosen days (up to 2 days with "3d").
        val points = if (wanted.end == null) candles else candles.filter { it.time <= wanted.end }
        return history(points, ChartSource.BINANCE, wanted.interval, wanted, if (upToNow) now + MAX_AGE_MS else Long.MAX_VALUE)
    }

    /**
     * Not for ARS: CoinGecko converts pesos at a different rate (on 19.12.2026 its price was 7% below BTC/ARS on
     * Binance), so a threshold line would lie in a wrong place. Older prices than a year need a paid key. An hour
     * of margin, because the clock has moved on since the year was counted; [coinGecko] never asks for more than a year.
     */
    private fun coinGeckoHas(wanted: Wanted): Boolean = wanted.symbol == "BTCUSDT" && wanted.start >= clock() - YEAR_MS - HOUR_MS

    private suspend fun coinGecko(wanted: Wanted): PriceHistory {
        val asked = clock()
        if (asked < coinGeckoBlockedUntil) throw ChartException.TooManyRequests(coinGeckoBlockedUntil)
        // A few requests a minute are allowed, and the alerts may need them when Binance is down.
        coinGeckoBlockedUntil = asked + COINGECKO_PAUSE_MS
        val from = max(wanted.start, asked - YEAR_MS + HOUR_MS) // not a second over a year
        val to = min(wanted.end ?: asked, asked)
        val answer = try {
            get("https://api.coingecko.com/api/v3/coins/bitcoin/market_chart/range?vs_currency=usd&from=${from / 1_000}&to=${to / 1_000}")
        } catch (e: IOException) {
            coinGeckoBlockedUntil = 0 // no answer, e.g. no internet – "Try again" may ask at once
            throw e
        }
        val now = clock()
        if (answer.code == 429) {
            coinGeckoBlockedUntil = now + (answer.retryAfter ?: DEFAULT_WAIT_S) * 1_000
            throw ChartException.TooManyRequests(coinGeckoBlockedUntil)
        }
        if (answer.code != 200) throw IOException("HTTP ${answer.code}")
        val points = ChartMath.parseCoinGecko(answer.body)
        // Also past days only for a minute: Binance has better data, and CoinGecko does not allow keeping its own.
        return history(points, ChartSource.COINGECKO, ChartMath.stepOf(points), wanted, now + MAX_AGE_MS)
    }

    private fun history(points: List<PricePoint>, source: ChartSource, interval: ChartInterval, wanted: Wanted, validUntil: Long): PriceHistory {
        // Two candles, not one: the newest may have begun during the download, or the phone's clock is a bit slow.
        val late = points.firstOrNull()?.takeIf { it.since > wanted.start + 2 * interval.millis }
        return PriceHistory(points, source, interval, late?.since, validUntil)
    }

    // --- ECB rates ---

    /**
     * Rates for [wanted] from a week earlier: on days off there are none, so the chart may begin with one from
     * before. New ones come once a day, so they are good for an hour – also for any shorter period.
     */
    private suspend fun ecbRates(currency: String, wanted: Wanted): List<FxRates.DayRate> {
        val since = Instant.ofEpochMilli(wanted.start - WEEK_MS).atZone(ChartMath.FRANKFURT).toLocalDate()
        ecbRates[currency]?.let {
            if (it.since <= since && clock() - it.fetchedAt in 0 until HOUR_MS) return it.rates
        }
        val rates = ecbHistory { ChartMath.readEcbHistory(it, currency, since) }
        ecbRates[currency] = EcbRates(since, rates, clock())
        return rates
    }

    /** Like runCatching, but a cancelled coroutine is not a result. */
    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** The last [capacity] answers, safe to use from several threads. */
    private class Recent<T>(private val capacity: Int) {
        private val map = object : LinkedHashMap<String, T>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, T>): Boolean = size > capacity
        }

        @Synchronized
        operator fun get(key: String): T? = map[key]

        @Synchronized
        operator fun set(key: String, value: T) {
            map[key] = value
        }

        @Synchronized
        fun removeIf(old: (T) -> Boolean) {
            map.values.removeAll(old)
        }

        @Synchronized
        fun clear() = map.clear()
    }

    companion object {
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 24 * HOUR_MS
        private const val WEEK_MS = 7 * DAY_MS
        private const val YEAR_MS = 365 * DAY_MS

        /** A chart up to now is downloaded again after a minute – only when it is opened or returned to. */
        private const val MAX_AGE_MS = 60_000L
        private const val COINGECKO_PAUSE_MS = 30_000L

        /** How long to wait when the server does not say. */
        private const val DEFAULT_WAIT_S = 60L

        /** The first day of BTC/USDT on Binance. */
        private val FIRST_DATE: LocalDate = LocalDate.of(2017, 8, 17)
        private val FIRST_DAY: Long = FIRST_DATE.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        private val FIRST_DATE_ARS: LocalDate = LocalDate.of(2023, 6, 21)

        /** The earliest day that can be chosen for a chart in [currency]. */
        fun firstDate(currency: String): LocalDate = if (currency == "ars") FIRST_DATE_ARS else FIRST_DATE

        /**
         * Not made from [Http.client]: that would share its queue of requests with the alerts. Longer limits than
         * there – nobody is waiting here but the person looking at the progress bar.
         */
        internal val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
        }

        /**
         * ECB rates of all days since 1999 in one file, see [ChartMath.readEcbHistory]. Not the ECB data API, which
         * can give a chosen period: on 19.12.2026 it needed 11–31 s for one year, and once gave no answer in 40 s.
         */
        private const val ECB_HISTORY = "https://www.ecb.europa.eu/stats/eurofxref/eurofxref-hist.zip"

        /** The one used by the app; its memory lasts as long as the process. */
        val shared: HistorySources by lazy {
            HistorySources(::httpGet, { read -> httpRead(ECB_HISTORY, read) }, System::currentTimeMillis)
        }

        /** GET returning any answer, also with an error code. Cancelling the coroutine stops the request. */
        internal suspend fun httpGet(url: String): HttpAnswer = request(url, "application/json") {
            HttpAnswer(it.code, it.body?.string().orEmpty(), it.header("Retry-After")?.trim()?.toLongOrNull())
        }

        /** Gives [read] the file at [url] while it is being downloaded; where [read] ends, so does the download. */
        internal suspend fun <T> httpRead(url: String, read: (InputStream) -> T): T = request(url, "*/*") {
            val body = it.body
            if (it.code != 200 || body == null) throw IOException("HTTP ${it.code}")
            read(body.byteStream())
        }

        private suspend fun <T> request(url: String, accept: String, read: (Response) -> T): T = suspendCancellableCoroutine { cont ->
            val call = client.newCall(Request.Builder().url(url).header("Accept", accept).build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    // The connection can also break while the body is being read. OkHttp would only log an
                    // exception thrown from here, and the chart would go on loading forever.
                    cont.resumeWith(runCatching { response.use(read) })
                }
            })
        }
    }
}
