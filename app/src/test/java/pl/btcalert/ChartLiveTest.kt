package pl.btcalert

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * The chart's real download code against the real servers – the one thing the fake ones in [HistorySourcesTest]
 * cannot check. Runs only on request, before every test build (see EcbLiveTest):
 * `BTC_ALERT_LIVE=1 ./gradlew testDebugUnitTest --tests pl.btcalert.ChartLiveTest --rerun`
 */
class ChartLiveTest {

    private val zone = ZoneId.of("Europe/Warsaw")
    private val day = 86_400_000L

    @Before
    fun onlyOnRequest() = assumeTrue("Set BTC_ALERT_LIVE=1 to ask the real servers", System.getenv("BTC_ALERT_LIVE") == "1")

    private fun load(currency: String, range: ChartRange, sources: HistorySources = HistorySources.shared) =
        runBlocking { sources.load(currency, range, zone, 0) }

    @Test
    fun everyPeriodAndCurrency() {
        val rates = runBlocking { FxRates.fetchLatest() }
        for (period in ChartPeriod.entries) {
            val usd = load("usd", ChartRange.Last(period))
            val now = System.currentTimeMillis()
            assertEquals(ChartSource.BINANCE, usd.source)
            assertEquals(if (period == ChartPeriod.ALL) usd.points.size else period.limit, usd.points.size)
            assertTrue("$period ends now", abs(now - usd.points.last().time) < 60_000)
            assertNull("$period is complete", usd.dataSince)
            period.days?.let { assertEquals("$period", it.toDouble(), (now - usd.points.first().since).toDouble() / day, 3.0) }
            assertTrue(usd.points.all { it.low <= it.price && it.price <= it.high })
            // Other currencies use the same candles. Now the chart has the same price as the price card: at the last ECB rate.
            for (currency in listOf("pln", "eur", "jpy")) {
                val started = System.currentTimeMillis()
                val other = load(currency, ChartRange.Last(period))
                val took = System.currentTimeMillis() - started
                assertTrue("$currency $period: $took ms", took < 5_000)
                val expected = FxRates.convert(usd.points.last().price, currency, rates)!!
                assertEquals("$currency $period", expected, other.points.last().price, expected * 0.002)
                assertEquals(usd.points.size, other.points.size)
            }
        }
    }

    @Test
    fun everyCurrencyOfTheApp() {
        for (c in Currencies.all) {
            assertEquals(c.code, 365, load(c.code, ChartRange.Last(ChartPeriod.YEAR)).points.size)
        }
        assertNotNull(load("ars", ChartRange.Last(ChartPeriod.ALL)).dataSince)
    }

    @Test
    fun pastDays() {
        val range = ChartRange.Days(LocalDate.of(2025, 3, 3), LocalDate.of(2025, 5, 17))
        val history = load("pln", range)
        assertEquals(ChartInterval.H2, history.interval)
        assertTrue("${history.points.size}", history.points.size in 900..1_000)
        assertEquals(range.last.plusDays(1), Instant.ofEpochMilli(history.points.last().time).atZone(zone).toLocalDate())
    }

    @Test
    fun coinGeckoStandsIn() {
        var offset = 0L
        val sources = HistorySources(
            get = { url -> if ("binance" in url) HttpAnswer(451, "", null) else HistorySources.httpGet(url) },
            ecbHistory = { error("USD needs no rates") },
            clock = { System.currentTimeMillis() + offset },
        )
        // The whole allowed year – a second more and CoinGecko would refuse.
        val year = load("usd", ChartRange.Last(ChartPeriod.YEAR), sources)
        assertEquals(ChartSource.COINGECKO, year.source)
        assertEquals(ChartInterval.D1, year.interval)
        assertTrue("${year.points.size}", year.points.size in 360..367)
        assertEquals(1, ChartMath.segments(year.points, year.interval.millis).size)
        Thread.sleep(6_000)
        offset = 31_000
        val quarter = load("usd", ChartRange.Last(ChartPeriod.QUARTER), sources)
        assertEquals(1, ChartMath.segments(quarter.points, quarter.interval.millis).size)
    }
}
