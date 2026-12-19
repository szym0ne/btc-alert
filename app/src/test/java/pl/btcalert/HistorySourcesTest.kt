package pl.btcalert

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.btcalert.ChartFixtures.NOW
import pl.btcalert.ChartFixtures.WARSAW
import pl.btcalert.ChartFixtures.at
import pl.btcalert.ChartFixtures.text
import pl.btcalert.ChartFixtures.zip
import java.io.IOException
import java.io.InputStream
import java.net.UnknownHostException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * Which servers the chart asks, what it does when they fail, and what it remembers – with a fake internet
 * answering with the saved answers of the real servers.
 */
class HistorySourcesTest {

    private var now = NOW

    /** How much later every next look at the clock is. On a phone it never stands still like here. */
    private var tick = 0L

    /** Requests for prices, in order. */
    private val asked: MutableList<String> = Collections.synchronizedList(mutableListOf())

    /** How many times the ECB file was asked for. */
    private val ecbAsked = AtomicInteger()

    private fun ok(body: String) = HttpAnswer(200, body, null)

    private var binance: (String) -> HttpAnswer = { url ->
        ok(
            when {
                "symbol=BTCARS" in url -> text(ChartFixtures.ALL_ARS)
                "startTime" in url -> text(ChartFixtures.GAP_2018)
                else -> text(ChartFixtures.YEAR_USD)
            },
        )
    }
    private var secondHost: ((String) -> HttpAnswer)? = null
    private var coinGecko: (String) -> HttpAnswer = { ok(text(ChartFixtures.COINGECKO_24H)) }
    private var ecb: () -> InputStream = { zip().inputStream() }

    private fun sources(get: suspend (url: String) -> HttpAnswer) = HistorySources(
        get = get,
        ecbHistory = { read ->
            ecbAsked.incrementAndGet()
            read(ecb())
        },
        clock = { now.also { now += tick } },
    )

    private val sources = sources { url ->
        asked += url
        when {
            url.startsWith("https://api.binance.com/") -> binance(url)
            url.startsWith("https://data-api.binance.vision/") -> (secondHost ?: binance)(url)
            url.startsWith("https://api.coingecko.com/") -> coinGecko(url)
            else -> error("Unexpected request: $url")
        }
    }

    private fun load(currency: String, period: ChartPeriod = ChartPeriod.YEAR) = load(currency, ChartRange.Last(period))

    private fun load(currency: String, range: ChartRange) = runBlocking { sources.load(currency, range, WARSAW) }

    private val toBinance get() = asked.filter { "binance" in it }
    private val toCoinGecko get() = asked.filter { "coingecko" in it }

    /** How many requests went to Binance and to the ECB. */
    private val requests get() = listOf(toBinance.size, ecbAsked.get())

    private fun forgetRequests() {
        asked.clear()
        ecbAsked.set(0)
    }

    private fun offline(url: String): HttpAnswer = throw UnknownHostException("Unable to resolve host \"${url.substringAfter("//").substringBefore("/")}\"")

    private fun goOffline() {
        binance = ::offline
        coinGecko = ::offline
        ecb = { throw UnknownHostException("Unable to resolve host \"www.ecb.europa.eu\"") }
    }

    // --- Made-up answers ---

    /** The saved ECB file with only those rows. */
    private fun ecbFile(rows: (day: String) -> Boolean): InputStream {
        val lines = text(ChartFixtures.ECB_HISTORY).trimEnd().lines()
        return zip((lines.take(1) + lines.drop(1).filter { rows(it.substringBefore(',')) }).joinToString("\n")).inputStream()
    }

    /** An ECB file with the same rates on every Monday–Friday. */
    private fun ecbFile(first: String, last: String, code: String, usd: Double, other: Double): InputStream {
        val days = generateSequence(LocalDate.parse(last)) { it.minusDays(1) }
            .takeWhile { it >= LocalDate.parse(first) }.filter { it.dayOfWeek < DayOfWeek.SATURDAY }
        return zip("Date,USD,$code,\n" + days.joinToString("") { "$it,$usd,$other,\n" }).inputStream()
    }

    /** Candles of 50,000 USD up to the moment [at], the last one still open. */
    private fun candles(count: Int, interval: ChartInterval = ChartInterval.H1, at: Long = now): String {
        val step = interval.millis
        val last = at / step * step
        return (count - 1 downTo 0).joinToString(",", "[", "]") { i ->
            val open = last - i * step
            "[$open,\"50000.0\",\"50100.0\",\"49900.0\",\"50000.0\",\"1.0\",${open + step - 1},\"1\",1,\"1\",\"1\",\"0\"]"
        }
    }

    // --- What is asked ---

    @Test
    fun oneRequestForEveryButton() {
        val expected = mapOf(
            ChartPeriod.DAY to "interval=5m&limit=288", ChartPeriod.WEEK to "interval=30m&limit=336",
            ChartPeriod.MONTH to "interval=2h&limit=360", ChartPeriod.QUARTER to "interval=6h&limit=360",
            ChartPeriod.YEAR to "interval=1d&limit=365", ChartPeriod.FIVE_YEARS to "interval=3d&limit=609",
            ChartPeriod.ALL to "interval=1w&limit=1000",
        )
        assertEquals(ChartPeriod.entries.toSet(), expected.keys)
        for ((period, query) in expected) {
            asked.clear()
            val history = load("usd", period)
            assertEquals(listOf("https://api.binance.com/api/v3/klines?symbol=BTCUSDT&$query"), asked.toList())
            assertEquals(period.interval, history.interval)
            assertEquals(ChartSource.BINANCE, history.source)
        }
        assertEquals(0, ecbAsked.get())
    }

    @Test
    fun plnNeedsAlsoTheEcbRates() {
        val history = load("pln")
        assertEquals(listOf(1, 1), requests)
        assertEquals(195_942.569284, history.points.last().price, 1e-5)
        assertEquals(252_546.831375, history.points.single { it.time == at("2026-03-07T00:00:00Z") }.price, 1e-5)
        assertNull(history.dataSince)
    }

    @Test
    fun euroNeedsOnlyTheDollarRate() {
        assertEquals(47_256.14 / 1.0704, load("eur").points.last().price, 1e-6)
    }

    @Test
    fun onDaysOffTheRateOfTheLastWorkingDayIsNeeded() {
        // Easter Monday: the last rate is that of Thursday, from long before the chart begins.
        now = at("2026-04-06T12:00:00Z")
        binance = { ok(candles(24)) }
        ecb = { ecbFile { it <= "2026-04-06" } }
        assertEquals(50_000 * 4.2855 / 1.1525, load("pln", ChartPeriod.DAY).points.last().price, 1e-6)
    }

    @Test
    fun newYearBeforeTheFirstRateWorks() {
        now = at("2027-01-03T10:00:00Z")
        binance = { ok(candles(24)) }
        ecb = { ecbFile("2026-01-01", "2026-12-31", "PLN", usd = 1.25, other = 4.5) }
        assertEquals(180_000.0, load("pln", ChartPeriod.DAY).points.last().price, 1e-6)
    }

    @Test
    fun wholeHistoryUsesRatesSince2017() {
        binance = { ok(candles(488, ChartInterval.W1)) }
        ecb = { ecbFile("2017-08-01", "2026-12-18", "CHF", usd = 1.25, other = 1.0) }
        val points = load("chf", ChartPeriod.ALL).points
        assertEquals(LocalDate.of(2017, 8, 24), Instant.ofEpochMilli(points.first().time).atZone(WARSAW).toLocalDate())
        assertTrue(points.all { it.price == 40_000.0 })
        // Every chart of the whole history begins in the week when Binance began, even if its answer is shorter.
        assertEquals(1, ecbAsked.get())
    }

    @Test
    fun pesoHasItsOwnPairAndNoEcbRate() {
        val history = load("ars", ChartPeriod.ALL)
        assertEquals(listOf("https://api.binance.com/api/v3/klines?symbol=BTCARS&interval=1w&limit=1000"), asked.toList())
        assertEquals(0, ecbAsked.get())
        assertEquals(82_737_521.0, history.points.last().price, 0.0)
        // The pair is younger than the period: "Data since…", the first day of the first candle.
        assertEquals(at("2023-06-19T00:00:00Z"), history.dataSince)
    }

    @Test
    fun dataSinceIsOnlyForAPairYoungerThanThePeriod() {
        for (period in ChartPeriod.entries.filter { it <= ChartPeriod.YEAR }) {
            val candle = period.interval.millis
            fun dataSince(count: Int, server: Long): Long? {
                now += 120_000
                now = now / candle * candle + candle - 1 // the last moment of a candle
                binance = { ok(candles(count, period.interval, at = now + server)) }
                return load("usd", period).dataSince
            }
            assertNull("$period", dataSince(period.limit, server = 0))
            // A new candle began during the download, or the phone's clock is a few minutes slow:
            // all the candles came, only counted from a later one.
            assertNull("$period", dataSince(period.limit, server = 1))
            assertNull("$period", dataSince(period.limit, server = 240_000))
            assertNotNull("$period", dataSince(period.limit - 3, server = 0))
        }
    }

    @Test
    fun ownRangeIsAskedForByDate() {
        // 8–10.02.2018 in Warsaw, 3 whole days; Binance was down for a part of them.
        val history = load("usd", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10)))
        assertEquals(
            "https://api.binance.com/api/v3/klines?symbol=BTCUSDT&interval=5m" +
                "&startTime=${at("2018-02-07T23:00:00Z")}&endTime=${at("2018-02-10T23:00:00Z") - 1}&limit=1000",
            asked.single(),
        )
        // Nothing beyond the last chosen day.
        assertEquals(at("2018-02-10T23:00:00Z"), history.points.last().time)
    }

    // --- When something fails ---

    @Test
    fun secondBinanceServerTakesOver() {
        for (failure in listOf<(String) -> HttpAnswer>({ throw IOException("timeout") }, { HttpAnswer(451, "", null) }, { ok("<html>") })) {
            val fresh = sources { url -> if ("api.binance.com" in url) failure(url) else binance(url) }
            val history = runBlocking { fresh.load("usd", ChartRange.Last(ChartPeriod.YEAR), WARSAW) }
            assertEquals(ChartSource.BINANCE, history.source)
            assertEquals(365, history.points.size)
        }
    }

    @Test
    fun tooManyRequestsStopsAskingUntilTheTimeGiven() {
        for (code in listOf(429, 418)) {
            now += 3_600_000
            asked.clear()
            val working = binance
            binance = { HttpAnswer(code, "{\"code\":-1003}", 120) }
            val e = assertThrows(ChartException.TooManyRequests::class.java) { load("usd") }
            assertEquals(now + 120_000, e.retryAt)
            assertEquals(1, asked.size) // neither the second server nor CoinGecko: it is the same limit, and asking extends the ban
            // Another period before that time: refused without a request.
            now += 119_000
            assertEquals(e.retryAt, assertThrows(ChartException.TooManyRequests::class.java) { load("usd", ChartPeriod.DAY) }.retryAt)
            assertEquals(1, asked.size)
            now += 2_000
            binance = working
            assertEquals(365, load("usd").points.size)
        }
    }

    @Test
    fun tooManyRequestsWithoutATimeMeansAMinute() {
        binance = { HttpAnswer(429, "", null) }
        assertEquals(now + 60_000, assertThrows(ChartException.TooManyRequests::class.java) { load("usd") }.retryAt)
    }

    @Test
    fun coinGeckoStandsInForBinance() {
        binance = { HttpAnswer(451, "", null) }
        val history = load("usd", ChartPeriod.DAY)
        assertEquals(ChartSource.COINGECKO, history.source)
        assertEquals(ChartInterval.H1, history.interval)
        assertEquals(2, toBinance.size)
        val url = toCoinGecko.single()
        assertTrue(url, url.startsWith("https://api.coingecko.com/api/v3/coins/bitcoin/market_chart/range?vs_currency=usd&from="))
        assertEquals(now / 1_000, url.substringAfter("&to=").toLong())
        // Converted with the same ECB rates as the candles.
        now += 31_000
        assertEquals(47_123.2826903968 * 4.4383 / 1.0704, load("pln", ChartPeriod.DAY).points.last().price, 1e-6)
    }

    @Test
    fun coinGeckoAtMostEvery30Seconds() {
        binance = { HttpAnswer(451, "", null) }
        load("usd", ChartPeriod.DAY)
        now += 29_000
        val e = assertThrows(ChartException.TooManyRequests::class.java) { load("usd", ChartPeriod.WEEK) }
        assertEquals(now + 1_000, e.retryAt)
        assertEquals(1, toCoinGecko.size)
        now += 1_000
        load("usd", ChartPeriod.WEEK)
        assertEquals(2, toCoinGecko.size)
    }

    @Test
    fun coinGeckoHasOnlyTheLastYear() {
        binance = { HttpAnswer(451, "", null) }
        // A free CoinGecko request may not reach further than 365 days.
        load("usd", ChartPeriod.YEAR)
        assertTrue(toCoinGecko.single().substringAfter("&from=").substringBefore("&").toLong() * 1_000 > now - 365 * 86_400_000L)
        asked.clear()
        now += 60_000
        for (period in listOf(ChartPeriod.FIVE_YEARS, ChartPeriod.ALL)) {
            assertEquals("HTTP 451", assertThrows(IOException::class.java) { load("usd", period) }.message)
        }
        assertEquals(emptyList<String>(), toCoinGecko)
    }

    @Test
    fun coinGeckoHasTheWholeYearAlsoWhenTheClockGoesOn() {
        // The year is counted back from one look at the clock and compared with another one, a moment later.
        binance = { HttpAnswer(451, "", null) }
        for (step in listOf(1L, 1_000L)) {
            tick = step
            for (period in ChartPeriod.entries) {
                now += 120_000
                val source = runCatching { load("usd", period).source }.getOrNull()
                assertEquals("$period", ChartSource.COINGECKO.takeIf { period <= ChartPeriod.YEAR }, source)
            }
        }
    }

    @Test
    fun coinGeckoLimitDoesNotBlockBinance() {
        val working = binance
        binance = { HttpAnswer(451, "", null) }
        coinGecko = { HttpAnswer(429, "", 45) }
        assertEquals(now + 45_000, assertThrows(ChartException.TooManyRequests::class.java) { load("usd") }.retryAt)
        binance = working
        assertEquals(ChartSource.BINANCE, load("usd").source)
    }

    @Test
    fun pesoHasNoStandIn() {
        // CoinGecko converts ARS at another rate: on 19.12.2026 its price was 7% below BTC/ARS on Binance.
        binance = { HttpAnswer(451, "", null) }
        assertEquals("HTTP 451", assertThrows(IOException::class.java) { load("ars", ChartPeriod.DAY) }.message)
        assertEquals(emptyList<String>(), toCoinGecko)
    }

    @Test
    fun suspendedPairIsNotAChart() {
        // A suspended pair still gives its last candles, years old, without any error (like BTC/GBP since 2023).
        binance = { ok(text(ChartFixtures.SUSPENDED_GBP)) }
        assertThrows(ChartException.Unavailable::class.java) { load("ars", ChartPeriod.DAY) }
        // For other currencies CoinGecko stands in, as after any other failure of Binance.
        assertEquals(ChartSource.COINGECKO, load("usd", ChartPeriod.DAY).source)
    }

    @Test
    fun withdrawnPairIsNotAChart() {
        binance = { HttpAnswer(400, text(ChartFixtures.ERROR), null) } // "Invalid symbol."
        assertThrows(ChartException.Unavailable::class.java) { load("ars", ChartPeriod.DAY) }
        assertEquals(ChartSource.COINGECKO, load("usd", ChartPeriod.DAY).source)
    }

    @Test
    fun noInternet() {
        goOffline()
        for (currency in listOf("usd", "pln", "ars")) {
            assertThrows(currency, NoInternetException::class.java) { load(currency) }
        }
    }

    @Test
    fun noEcbRatesMeansNoChartInAWrongCurrency() {
        val file = zip()
        val rows = text(ChartFixtures.ECB_HISTORY).trimEnd().lines()
        for (failure in listOf<() -> InputStream>(
            { throw IOException("timeout") }, { throw UnknownHostException("www.ecb.europa.eu") },
            { "<html>".byteInputStream() }, { file.copyOf(10_000).inputStream() },
            { ecbFile { !it.startsWith("2026-05") } }, // a month is missing
            { ecbFile { it < "2026-12-01" } }, // …or the last weeks
            { zip((rows.take(1) + rows.drop(1).reversed()).joinToString("\n")).inputStream() }, // the oldest first: nothing is read
        )) {
            ecb = failure
            assertThrows(ChartException.NoEcbRates::class.java) { load("pln") }
        }
    }

    @Test
    fun emptyAnswerIsNoData() {
        binance = { ok("[]") }
        assertEquals(emptyList<PricePoint>(), load("usd", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 8))).points)
        assertEquals(emptyList<PricePoint>(), load("pln", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 8))).points)
    }

    // --- What is remembered ---

    @Test
    fun nothingIsAskedAgainWithinAMinute() {
        val first = load("pln")
        forgetRequests()
        now += 59_000
        assertEquals(first.points, load("pln").points)
        assertEquals(listOf(0, 0), requests)
        // USD uses the same candles.
        load("usd")
        assertEquals(listOf(0, 0), requests)
        now += 2_000
        load("pln")
        assertEquals(listOf(1, 0), requests) // new candles, the rates are still good
    }

    @Test
    fun ratesAreGoodForAnHour() {
        load("pln")
        now += 3_600_000 - 1
        load("pln")
        assertEquals(1, ecbAsked.get())
        now += 1
        load("pln")
        assertEquals(2, ecbAsked.get())
        now -= 5 * 3_600_000 // the phone's clock set back
        load("pln")
        assertEquals(3, ecbAsked.get())
    }

    @Test
    fun ratesOfALongPeriodAreGoodForAShorterOne() {
        binance = { ok(candles(24)) }
        load("pln", ChartPeriod.DAY)
        load("pln", ChartPeriod.YEAR) // needs older ones
        assertEquals(2, ecbAsked.get())
        load("pln", ChartPeriod.DAY)
        load("pln", ChartPeriod.QUARTER)
        assertEquals(2, ecbAsked.get())
        // Every currency has its own.
        assertEquals(50_000 * 0.9293 / 1.0704, load("chf", ChartPeriod.DAY).points.last().price, 1e-6)
        assertEquals(3, ecbAsked.get())
        assertEquals(50_000 * 4.4383 / 1.0704, load("pln", ChartPeriod.YEAR).points.last().price, 1e-6)
        assertEquals(3, ecbAsked.get())
    }

    @Test
    fun aPastRangeIsAskedForOnce() {
        val range = ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10))
        load("usd", range)
        now += 10 * 86_400_000L
        load("usd", range)
        assertEquals(1, asked.size)
    }

    @Test
    fun errorsAreNotRemembered() {
        val working = binance
        goOffline()
        assertThrows(NoInternetException::class.java) { load("usd") }
        binance = working
        assertEquals(365, load("usd").points.size) // "Try again" works right away
    }

    @Test
    fun incompleteRatesAreNotRemembered() {
        // A file without May 2026: no chart now, but "Try again" must ask for it once more – only for it.
        val working = ecb
        ecb = { ecbFile { !it.startsWith("2026-05") } }
        assertThrows(ChartException.NoEcbRates::class.java) { load("pln") }
        ecb = working
        forgetRequests()
        assertEquals(195_942.569284, load("pln").points.last().price, 1e-5)
        assertEquals(listOf(0, 1), requests)
    }

    @Test
    fun screenKnowsHowLongPricesAreGood() {
        assertEquals(now + 60_000, load("pln").validUntil)
        assertEquals(Long.MAX_VALUE, load("usd", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10))).validUntil)
    }

    // --- Cancelling ---

    @Test
    fun anotherPeriodStopsTheDownload() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val urls = Collections.synchronizedList(mutableListOf<String>())
        val slow = sources { url ->
            urls += url
            started.complete(Unit)
            CompletableDeferred<HttpAnswer>().await() // never answers
        }
        val job = async { slow.load("usd", ChartRange.Last(ChartPeriod.DAY), WARSAW) }
        withTimeout(5_000) {
            started.await()
            job.cancelAndJoin()
        }
        assertEquals(1, urls.size) // cancelling is not a failure: no second server, no CoinGecko
        assertTrue(runCatching { job.await() }.exceptionOrNull() is CancellationException)
    }

    // --- Real HTTP code ---

    @Test
    fun answerComesWithTheCodeAndRetryAfter() {
        withServer("HTTP/1.1 429 Too Many Requests\r\nRetry-After: 37\r\nContent-Length: 2\r\n\r\n{}") { url, request ->
            val answer = HistorySources.httpGet(url)
            assertEquals(listOf(429, "{}", 37L), listOf(answer.code, answer.body, answer.retryAfter))
            assertTrue(request(), "Accept: application/json" in request())
        }
        withServer("HTTP/1.1 200 OK\r\nRetry-After: Wed, 21 Oct 2026 07:28:00 GMT\r\nContent-Length: 2\r\n\r\n[]") { url, _ ->
            assertNull(HistorySources.httpGet(url).retryAfter)
        }
    }

    @Test
    fun connectionCutInTheMiddleIsAnError() {
        // Headers and a part of the body, then nothing: the download must fail, not wait forever.
        withServer("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n[[1766188800000,") { url, _ ->
            for (download in listOf<suspend () -> Any>({ HistorySources.httpGet(url) }, { HistorySources.httpRead(url) { it.readBytes() } })) {
                val e = runCatching { download() }.exceptionOrNull()
                assertTrue("$e", e is IOException)
            }
        }
    }

    @Test
    fun aFileIsReadOnlyAsFarAsNeeded() {
        // The server never sends the rest; the reader has what it wanted and does not wait for it.
        withServer("HTTP/1.1 200 OK\r\nContent-Length: 1000000\r\n\r\nfirst\nsecond\n", open = true) { url, _ ->
            assertEquals("first", HistorySources.httpRead(url) { it.bufferedReader().readLine() })
        }
    }

    @Test
    fun anErrorPageIsNotTheFile() {
        withServer("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 5\r\n\r\nsorry") { url, _ ->
            val e = runCatching { HistorySources.httpRead(url) { it.readBytes() } }.exceptionOrNull()
            assertTrue("$e", e is IOException && e.message == "HTTP 503")
        }
    }

    @Test
    fun chartDoesNotShareRequestLimitsWithAlerts() {
        // OkHttp runs at most 5 requests per server at a time – those of the alerts must not wait behind the chart's.
        assertTrue(HistorySources.client.dispatcher !== Http.client.dispatcher)
        assertTrue(HistorySources.client.connectionPool !== Http.client.connectionPool)
        assertSame(Http.client.dispatcher, Http.wsClient.dispatcher) // unchanged
    }
}
