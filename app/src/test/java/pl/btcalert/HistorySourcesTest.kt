package pl.btcalert

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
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

    private fun load(currency: String, period: ChartPeriod = ChartPeriod.YEAR, cardAt: Long = 0) = load(currency, ChartRange.Last(period), cardAt)

    /** [cardAt] – when the price on the card was downloaded; 0 – there is none, so only the age of the chart counts. */
    private fun load(currency: String, range: ChartRange, cardAt: Long = 0) = runBlocking { sources.load(currency, range, WARSAW, cardAt) }

    /** The chart the screen falls back on, with an error above it. */
    private fun last(currency: String, range: ChartRange = day) = sources.last(currency, range, WARSAW)
    private val day = ChartRange.Last(ChartPeriod.DAY)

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
            val history = runBlocking { fresh.load("usd", ChartRange.Last(ChartPeriod.YEAR), WARSAW, 0) }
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
    }

    @Test
    fun withoutBinanceOlderPricesAreExplained() {
        // "Binance unavailable – CoinGecko has prices only from the last year" instead of "couldn't load the chart".
        val older = listOf(
            ChartRange.Last(ChartPeriod.FIVE_YEARS), ChartRange.Last(ChartPeriod.ALL),
            ChartRange.Days(LocalDate.of(2018, 2, 7), LocalDate.of(2018, 2, 12)), ChartRange.Days(LocalDate.of(2025, 12, 1), LocalDate.of(2026, 12, 1)),
        )
        val refusals = listOf<(String) -> HttpAnswer>(
            { HttpAnswer(451, "", null) }, { HttpAnswer(503, "", null) }, { throw SocketTimeoutException("timeout") },
            { throw IOException("connection reset") }, { ok(text(ChartFixtures.SUSPENDED_GBP)) }, { HttpAnswer(400, text(ChartFixtures.ERROR), null) },
        )
        for (refusal in refusals) {
            binance = refusal
            for (range in older.take(2)) {
                for (currency in listOf("usd", "pln")) {
                    val e = assertThrows("$currency $range", ChartException.OnlyLastYear::class.java) { load(currency, range) }
                    assertNotNull(e.cause) // for the log
                }
            }
        }
        binance = refusals.first()
        for (range in older) assertThrows("$range", ChartException.OnlyLastYear::class.java) { load("usd", range) }
        assertEquals(emptyList<String>(), toCoinGecko)
    }

    @Test
    fun otherReasonsForNoOlderPricesStay() {
        for (period in listOf(ChartPeriod.FIVE_YEARS, ChartPeriod.ALL)) {
            // CoinGecko has no pesos at all.
            binance = { HttpAnswer(451, "", null) }
            assertEquals("HTTP 451", assertThrows(IOException::class.java) { load("ars", period) }.message)
            binance = ::offline
            assertThrows(NoInternetException::class.java) { load("usd", period) }
        }
        // These are from the last year: CoinGecko has them, it just did not answer either.
        binance = { HttpAnswer(451, "", null) }
        coinGecko = { HttpAnswer(500, "", null) }
        for (range in listOf(ChartRange.Last(ChartPeriod.DAY), ChartRange.Last(ChartPeriod.YEAR), ChartRange.Days(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5)))) {
            now += 60_000
            assertEquals("HTTP 500", assertThrows("$range", IOException::class.java) { load("usd", range) }.message)
        }
        binance = { HttpAnswer(429, "", 45) }
        assertThrows(ChartException.TooManyRequests::class.java) { load("usd", ChartPeriod.ALL) }
    }

    @Test
    fun calendarOffersOnlyDaysThereArePricesFor() {
        val today = LocalDate.of(2026, 12, 20)
        assertEquals(LocalDate.of(2017, 8, 17), HistorySources.firstDate("pln", onlyLastYear = false, today))
        assertEquals(LocalDate.of(2025, 12, 21), HistorySources.firstDate("pln", onlyLastYear = true, today))
        // Pesos come only from Binance.
        for (lastYear in listOf(false, true)) assertEquals(LocalDate.of(2023, 6, 21), HistorySources.firstDate("ars", lastYear, today))
    }

    @Test
    fun firstDayOfferedWithCoinGeckoAlwaysWorks() {
        // Also just before midnight and where the clocks changed in the meantime – and at noon one day more does not.
        for (zone in listOf("Europe/Warsaw", "America/New_York", "Australia/Sydney").map(ZoneId::of)) {
            val sources = sources { url -> if ("coingecko" in url) coinGecko(url) else HttpAnswer(451, "", null) }
            for (day in 0L until 2 * 365) {
                val today = LocalDate.of(2027, 1, 1).plusDays(day)
                val first = HistorySources.firstDate("usd", onlyLastYear = true, today)
                now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                assertThrows("$zone $today", ChartException.OnlyLastYear::class.java) {
                    runBlocking { sources.load("usd", ChartRange.Days(first.minusDays(1), today), zone, 0) }
                }
                now = today.atTime(23, 59, 59).atZone(zone).toInstant().toEpochMilli()
                val history = runBlocking { sources.load("usd", ChartRange.Days(first, today), zone, 0) }
                assertEquals("$zone $today", ChartSource.COINGECKO, history.source)
            }
        }
    }

    @Test
    fun screenKnowsWhenThereIsOnlyTheLastYear() {
        val year = ChartRange.Last(ChartPeriod.YEAR)
        val fromBinance = ChartState(year, load("usd"), year)
        assertFalse(fromBinance.onlyLastYear)
        assertFalse(ChartState(year).onlyLastYear)
        assertFalse(fromBinance.copy(error = IOException("HTTP 503")).onlyLastYear)
        // Binance has just refused older prices; the chart from before is still remembered.
        assertTrue(fromBinance.copy(range = ChartRange.Last(ChartPeriod.ALL), error = ChartException.OnlyLastYear(IOException("HTTP 451"))).onlyLastYear)
        now += 300_000
        binance = { HttpAnswer(451, "", null) }
        assertTrue(ChartState(year, load("usd"), year).onlyLastYear)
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
    fun noInternetAlsoWhenOnlyTheRatesAreMissing() {
        load("usd")
        goOffline()
        assertThrows(NoInternetException::class.java) { load("pln") }
        ecb = { throw IOException("HTTP 503") } // the internet is back, but not the ECB
        assertThrows(ChartException.NoEcbRates::class.java) { load("pln") }
        ecb = { zip().inputStream() }
        assertEquals(365, load("pln").points.size)
        assertEquals("the prices were asked for once", 1, asked.size)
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
            now += 300_000 // the prices are downloaded every time, so there is internet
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
    fun nothingIsAskedAgainForFiveMinutes() { // up to 1.2.8 – for a minute
        val first = load("pln")
        forgetRequests()
        now += 299_999
        assertEquals(first.points, load("pln").points)
        assertEquals(listOf(0, 0), requests)
        // USD uses the same candles.
        load("usd")
        assertEquals(listOf(0, 0), requests)
        now += 1
        load("pln")
        assertEquals(listOf(1, 0), requests) // new candles, the rates are still good
    }

    @Test
    fun everyPeriodIsGoodForTheSameFiveMinutes() {
        binance = { ok(candles(24)) }
        val untilToday = ChartRange.Days(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 19))
        for (range in ChartPeriod.entries.map { ChartRange.Last(it) } + untilToday) {
            load("usd", range)
            forgetRequests()
            now += 299_999
            load("usd", range)
            assertEquals("$range", 0, asked.size)
            now += 1
            load("usd", range)
            assertEquals("$range", 1, asked.size)
        }
    }

    /** "24 h", four minutes later "7 days" and "24 h" again: the price above the chart must not move back in time. */
    @Test
    fun aChartOverAMinuteOlderThanAnotherPeriodIsAskedForAgain() {
        binance = { ok(candles(24)) }
        load("usd", ChartPeriod.DAY)
        now += 60_000
        load("usd", ChartPeriod.WEEK)
        forgetRequests()
        load("usd", ChartPeriod.DAY)
        assertEquals("a minute older", 0, asked.size)
        now += 1
        load("usd", ChartPeriod.MONTH)
        forgetRequests()
        load("usd", ChartPeriod.WEEK)
        assertEquals("a millisecond older", 0, asked.size)
        load("usd", ChartPeriod.DAY)
        assertEquals("over a minute older", 1, asked.size)
        // Now it is the newest one, and going through the periods asks for nothing more.
        for (period in listOf(ChartPeriod.WEEK, ChartPeriod.MONTH, ChartPeriod.DAY)) load("usd", period)
        assertEquals(1, asked.size)
    }

    @Test
    fun theNewestPriceSeenCountsNotTheLastOne() {
        binance = { ok(candles(24)) }
        load("usd", ChartPeriod.DAY)
        now += 30_000
        load("usd", ChartPeriod.YEAR)
        now += 50_000
        load("usd", ChartPeriod.WEEK)
        load("usd", ChartPeriod.YEAR) // from memory: 50 s older than "7 days"
        forgetRequests()
        load("usd", ChartPeriod.DAY) // 30 s older than the year, but 80 s older than "7 days"
        assertEquals(1, asked.size)
    }

    @Test
    fun pastDaysAreNotANewerPrice() {
        load("usd", ChartPeriod.DAY)
        now += 120_000
        load("usd", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10)))
        forgetRequests()
        load("usd", ChartPeriod.DAY)
        assertEquals(0, asked.size)
    }

    @Test
    fun aPriceInAnotherCurrencyIsNotANewerOne() {
        binance = { ok(candles(24)) }
        load("usd", ChartPeriod.DAY)
        now += 120_000
        load("ars", ChartPeriod.WEEK)
        forgetRequests()
        load("usd", ChartPeriod.DAY)
        assertEquals(0, asked.size)
    }

    @Test
    fun aChartFromCoinGeckoDoesNotMakeOthersOld() {
        // Binance has just gone down: "24 h" from two minutes ago is better than another question to CoinGecko.
        load("usd", ChartPeriod.DAY)
        binance = { HttpAnswer(503, "", null) }
        now += 120_000
        assertEquals(ChartSource.COINGECKO, load("usd", ChartPeriod.WEEK).source)
        forgetRequests()
        assertEquals(ChartSource.BINANCE, load("usd", ChartPeriod.DAY).source)
        assertEquals(0, asked.size)
    }

    @Test
    fun withThePhonesClockSetBackChartsAreAskedForAgainOnce() {
        // Otherwise a chart would be good for an hour longer, or none would be good until the clock is there again.
        binance = { ok(candles(24)) }
        val periods = listOf(ChartPeriod.DAY, ChartPeriod.WEEK, ChartPeriod.MONTH)
        for (period in periods) load("usd", period)
        now -= 3_600_000
        forgetRequests()
        // Each twice in a row: the others are still from the future then, and must not make the new one old.
        for (period in periods) repeat(2) { load("usd", period) }
        for (period in periods) load("usd", period)
        assertEquals(3, asked.size)
    }

    /** The question of the user on 22.12.2026: "24 h", three minutes later "1 year", then no internet – is "24 h" gone? */
    @Test
    fun withoutInternetEveryPeriodKeepsItsLastChart() {
        val year = ChartRange.Last(ChartPeriod.YEAR)
        val ofDay = load("usd", day)
        now += 180_000
        val ofYear = load("usd", year)
        goOffline()
        now += 60_000
        assertThrows("the year has a newer price", NoInternetException::class.java) { load("usd", day) }
        assertSame(ofDay, last("usd"))
        assertSame("still good", ofYear, load("usd", year))
        now += 240_000 // the year is five minutes old as well
        for ((range, chart) in mapOf(day to ofDay, year to ofYear)) {
            assertThrows("$range", NoInternetException::class.java) { load("usd", range) }
            assertSame("$range", chart, last("usd", range))
        }
        now += 86_400_000L - 480_000 - 1
        assertSame("a day but a millisecond", ofDay, last("usd"))
        now += 1
        assertNull("a day", last("usd"))
        assertSame(ofYear, last("usd", year))
    }

    @Test
    fun aChartOlderThanThePriceOnTheCardIsAskedForAgain() {
        // Up to 1.2.6: "Refresh now", the chart, back, "Refresh now" and the chart again – within a minute it still had
        // the first price, older than the one on the card.
        load("pln", cardAt = now - 2_000)
        val downloaded = now
        forgetRequests()
        now += 20_000
        load("pln", cardAt = downloaded) // the price on the card is not newer
        assertEquals(listOf(0, 0), requests)
        load("pln", cardAt = downloaded + 1)
        assertEquals(listOf(1, 0), requests) // new candles, the rates are still good
        // The new chart is good for its own five minutes, also for the other currencies.
        now += 299_999
        load("pln", cardAt = downloaded + 1)
        load("usd", cardAt = downloaded + 1)
        assertEquals(listOf(1, 0), requests)
        now += 1
        load("pln", cardAt = downloaded + 1)
        assertEquals(listOf(2, 0), requests)
    }

    @Test
    fun aChartOfDaysUpToTodayIsNotOlderThanThePriceOnTheCardEither() {
        val range = ChartRange.Days(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 19))
        binance = { ok(candles(24)) }
        load("usd", range)
        now += 20_000
        load("usd", range, cardAt = now - 1_000)
        assertEquals(2, asked.size)
    }

    @Test
    fun aChartFromCoinGeckoStaysForItsMinute() {
        // A few requests a minute are allowed there, and the alerts may need them.
        binance = { HttpAnswer(503, "", null) }
        val first = load("usd", ChartPeriod.DAY)
        assertEquals(ChartSource.COINGECKO, first.source)
        forgetRequests()
        for (later in listOf(20_000, 39_999)) { // also when the 30 s between its requests are over
            now += later
            assertSame(first, load("usd", ChartPeriod.DAY, cardAt = now))
        }
        assertEquals(emptyList<String>(), asked.toList())
        now += 1
        load("usd", ChartPeriod.DAY, cardAt = now)
        assertEquals(1, toCoinGecko.size)
    }

    @Test
    fun aChartOlderThanThePriceOnTheCardIsNotGivenAsANewOne() {
        // When it cannot be downloaded again, the screen says so above the last one.
        val first = load("usd", ChartPeriod.DAY)
        val downloaded = now
        goOffline()
        now += 20_000
        assertThrows(NoInternetException::class.java) { load("usd", ChartPeriod.DAY, cardAt = now) }
        assertSame(first, last("usd"))
        assertSame("good, when the price on the card is not newer", first, load("usd", ChartPeriod.DAY, cardAt = downloaded))
        binance = { HttpAnswer(429, "", 120) }
        assertThrows(ChartException.TooManyRequests::class.java) { load("usd", ChartPeriod.DAY, cardAt = now) }
        assertSame(first, last("usd"))
    }

    /** Without internet: the last chart for a day since its download, not a millisecond longer. */
    private fun assertLastForADay(source: ChartSource) {
        assertNull("nothing downloaded yet", last("usd"))
        val first = load("usd", ChartPeriod.DAY)
        assertEquals(source, first.source)
        goOffline()
        for (later in listOf(300_000L, 86_400_000L - 300_000 - 1)) {
            now += later
            assertThrows(NoInternetException::class.java) { load("usd", ChartPeriod.DAY) }
            assertSame("after $later ms", first, last("usd"))
        }
        now += 1
        assertNull("after a day", last("usd"))
    }

    @Test
    fun withoutANewChartTheLastOneIsThereForADay() = assertLastForADay(ChartSource.BINANCE)

    @Test
    fun theLastChartFromCoinGeckoIsThereForADayToo() { // its terms do not allow keeping the prices longer
        binance = { HttpAnswer(503, "", null) }
        assertLastForADay(ChartSource.COINGECKO)
    }

    @Test
    fun theLastChartIsTheNewestOne() {
        load("usd", ChartPeriod.DAY)
        now += 300_000
        val second = load("usd", ChartPeriod.DAY)
        goOffline()
        now += 86_400_000L - 1
        assertSame(second, last("usd"))
    }

    @Test
    fun theLastChartIsOfTheSameCurrencyAndPeriod() {
        val year = ChartRange.Last(ChartPeriod.YEAR)
        val all = ChartRange.Last(ChartPeriod.ALL)
        val february = ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10))
        ecb = { ecbFile("2017-08-01", "2026-12-18", "PLN", 1.0, 4.0) }
        val charts = listOf(year, all, february).associateWith { load("pln", it) }
        for ((range, chart) in charts) assertSame("$range", chart, last("pln", range))
        for (other in listOf("usd", "czk", "ars", "xyz")) assertNull(other, last(other, year))
        assertNull(last("pln", day))
        assertNull(last("pln", ChartRange.Days(february.first, february.last.plusDays(1))))
        assertNull("other hours there", sources.last("pln", february, ZoneId.of("Asia/Tokyo")))
        // The past does not get old.
        now += 10 * 86_400_000L
        assertSame(charts[february], last("pln", february))
        assertNull(last("pln", year))
    }

    @Test
    fun theLastChartHasTheRatesOfItsTime() {
        // At 16:10 the rates of 15:50 are due for a question ([FxRates.isDue]), but the last chart needs no new ones.
        ecb = { ecbFile("2026-12-01", "2026-12-18", "PLN", 1.0, 4.0) }
        binance = { ok(candles(288, ChartInterval.M5)) }
        now = frankfurt("2026-12-21T15:50")
        val first = load("pln", ChartPeriod.DAY)
        now = frankfurt("2026-12-21T16:10")
        ecb = { throw IOException("HTTP 503") }
        assertThrows(ChartException.NoEcbRates::class.java) { load("pln", ChartPeriod.DAY) }
        assertSame(first, last("pln"))
        goOffline()
        now += 61_000
        assertThrows(NoInternetException::class.java) { load("pln", ChartPeriod.DAY) }
        assertSame(first, last("pln"))
    }

    /** A moment in Frankfurt time, where the ECB publishes its rates at about 16:00. */
    private fun frankfurt(time: String): Long =
        LocalDateTime.parse(time).atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli()

    /** ECB files up to Friday 18.12 and up to Monday 21.12, with the rates of that day on every day. */
    private val untilFriday = { ecbFile("2026-11-02", "2026-12-18", "PLN", usd = 1.0704, other = 4.4383) }
    private val untilMonday = { ecbFile("2026-11-02", "2026-12-21", "PLN", usd = 1.0707, other = 4.4253) }

    /** The last price of the 24-hour chart in PLN. */
    private fun dayInPln() = load("pln", ChartPeriod.DAY).points.last().price

    @Test
    fun ratesAreGoodUntilTheEcbPublishesNewOnes() {
        // Since 1.2.6 the same rule as for the rates of the alerts (FxRates.isDue). Up to 1.2.5 the file was asked for
        // again after an hour, though the ECB publishes new rates once a working day, at about 16:00 Frankfurt time.
        binance = { ok(candles(24)) }
        ecb = untilFriday
        dayInPln() // Saturday 19.12, 12:54
        now = frankfurt("2026-12-19T14:00")
        dayInPln()
        now = frankfurt("2026-12-21T15:59")
        assertEquals(50_000 * 4.4383 / 1.0704, dayInPln(), 1e-6)
        assertEquals(1, ecbAsked.get())
        ecb = untilMonday
        now = frankfurt("2026-12-21T16:00")
        assertEquals(50_000 * 4.4253 / 1.0707, dayInPln(), 1e-6)
        assertEquals(2, ecbAsked.get())
        // Monday's rates are here: nothing more until Tuesday 16:00.
        now = frankfurt("2026-12-21T23:00")
        dayInPln()
        now = frankfurt("2026-12-22T15:59")
        dayInPln()
        assertEquals(2, ecbAsked.get())
        now = frankfurt("2026-12-22T16:00")
        dayInPln()
        assertEquals(3, ecbAsked.get())
        now -= 3_600_000 // the phone's clock set back: asked again
        dayInPln()
        assertEquals(4, ecbAsked.get())
    }

    @Test
    fun aChartOpenedBeforeFourGetsTheNewRatesAfterFour() {
        binance = { ok(candles(24)) }
        ecb = untilFriday
        now = frankfurt("2026-12-21T15:50")
        assertEquals(50_000 * 4.4383 / 1.0704, dayInPln(), 1e-6)
        ecb = untilMonday
        now = frankfurt("2026-12-21T16:05")
        assertEquals(50_000 * 4.4253 / 1.0707, dayInPln(), 1e-6) // up to 1.2.5 the old rate until 16:50
        assertEquals(2, ecbAsked.get())
    }

    @Test
    fun withoutTheDaysRatesAgainAfterFiveMinutesUntilFiveThenAfterAnHourUntilMidnight() {
        binance = { ok(candles(24)) }
        ecb = untilFriday // on Monday the ECB is late
        now = frankfurt("2026-12-21T16:01")
        dayInPln()
        now = frankfurt("2026-12-21T16:05")
        dayInPln()
        assertEquals(1, ecbAsked.get())
        now = frankfurt("2026-12-21T16:06")
        dayInPln()
        assertEquals(2, ecbAsked.get())
        now = frankfurt("2026-12-21T17:05")
        dayInPln()
        assertEquals(2, ecbAsked.get())
        now = frankfurt("2026-12-21T17:06")
        dayInPln()
        assertEquals(3, ecbAsked.get())
        now = frankfurt("2026-12-22T00:30") // after midnight nothing until Tuesday 16:00
        dayInPln()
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
        load("usd", range, cardAt = now) // a new price on the card changes nothing in the past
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
    fun screenKnowsWhenPricesWereDownloaded() {
        assertEquals(now, load("pln").downloadedAt)
        assertNull("past days do not get old", load("usd", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10))).downloadedAt)
    }

    /** The chart left on the screen, e.g. for another app, has the same rules as those in memory. */
    @Test
    fun aChartOnTheScreenGetsOldTheSameWay() {
        binance = { ok(candles(24)) }
        val chart = load("usd", ChartPeriod.DAY)
        val downloaded = now
        fun good(cardAt: Long = 0, currency: String = "usd") = sources.isUpToDate(chart, currency, cardAt)
        assertTrue(good(cardAt = downloaded))
        assertFalse("a newer price on the card", good(cardAt = downloaded + 1))
        now = downloaded + 299_999
        assertTrue(good())
        now += 1
        assertFalse("after five minutes", good())
        now = downloaded - 1
        assertFalse("the clock set back", good())
        // Another period: over a minute newer.
        now = downloaded + 60_000
        load("usd", ChartPeriod.WEEK)
        assertTrue(good())
        now += 1
        load("usd", ChartPeriod.MONTH)
        assertFalse(good())
        assertTrue("another currency", good(currency = "eur"))
    }

    @Test
    fun aChartFromCoinGeckoOnTheScreenIsGoodForAMinuteAndPastDaysForever() {
        val february = load("usd", ChartRange.Days(LocalDate.of(2018, 2, 8), LocalDate.of(2018, 2, 10)))
        binance = { HttpAnswer(503, "", null) }
        val chart = load("usd", ChartPeriod.DAY)
        assertEquals(ChartSource.COINGECKO, chart.source)
        now += 59_999
        assertTrue(sources.isUpToDate(chart, "usd", cardAt = now))
        now += 1
        assertFalse(sources.isUpToDate(chart, "usd", cardAt = 0))
        now += 10 * 86_400_000L
        assertTrue(sources.isUpToDate(february, "usd", cardAt = now))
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
        val job = async { slow.load("usd", ChartRange.Last(ChartPeriod.DAY), WARSAW, 0) }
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
