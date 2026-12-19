package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.btcalert.ChartFixtures.NOW
import pl.btcalert.ChartFixtures.at
import pl.btcalert.ChartFixtures.text

/** Reading price history: candles from Binance and points from CoinGecko, against real answers. */
class KlinesParseTest {

    private val year = ChartMath.parseKlines(text(ChartFixtures.YEAR_USD), NOW)

    @Test
    fun takesTheRightColumns() {
        assertEquals(365, year.size)
        // [1766188800000,"88136.95","88573.07","87795.76","88360.90","5123.13194",1766275199999,…]
        assertEquals(
            PricePoint(
                time = at("2025-12-21T00:00:00Z"), price = 88_360.90, low = 87_795.76, high = 88_573.07,
                since = at("2025-12-20T00:00:00Z"),
            ),
            year.first(),
        )
    }

    @Test
    fun pointIsTheEndOfTheCandleAndTheLastOneIsNow() {
        // A finished candle: its closing price belongs to the moment it ended, not to its opening.
        assertEquals(at("2026-12-19T00:00:00Z"), year[363].time)
        // The last candle is still open: the current price, now.
        assertEquals(NOW, year.last().time)
        assertEquals(47_256.14, year.last().price, 0.0)
        assertTrue(year.zipWithNext().all { (a, b) -> a.time < b.time })
    }

    @Test
    fun phoneClockOffByAnHourDoesNotBreakTheLine() {
        val candles = text(ChartFixtures.GAP_2018) // 30-minute candles, the last one ends at 11.02.2018 00:00 UTC
        val end = at("2018-02-11T00:00:00Z")
        val late = ChartMath.parseKlines(candles, end + 3_600_000)
        assertEquals(end, late.last().time) // the clock is ahead: a finished candle keeps its end
        val behind = ChartMath.parseKlines(candles, end - 2 * 3_600_000)
        assertTrue(behind.zipWithNext().all { (a, b) -> a.time <= b.time }) // the line never goes back
        assertEquals(end - 1_800_000, behind.last().time)
    }

    @Test
    fun noCandles() {
        assertEquals(emptyList<PricePoint>(), ChartMath.parseKlines("[]", NOW))
        assertEquals(emptyList<PricePoint>(), ChartMath.parseKlines(" [ ] \n", NOW))
    }

    @Test
    fun anythingElseIsAnError() {
        val full = text(ChartFixtures.YEAR_USD)
        for (bad in listOf(
            text(ChartFixtures.ERROR), // {"code":-1121,"msg":"Invalid symbol."}
            "", "<html><body>Blocked</body></html>", "[1,2,3]", "[[1766188800000,\"88136.95\"]]",
            full.dropLast(40), // cut off
            full.replaceFirst("88360.90000000", "abc"),
            full.replaceFirst("88360.90000000", "0.00000000"),
        )) {
            assertThrows(bad.take(40), IllegalArgumentException::class.java) { ChartMath.parseKlines(bad, NOW) }
        }
    }

    @Test
    fun coinGeckoPoints() {
        val points = ChartMath.parseCoinGecko(text(ChartFixtures.COINGECKO_24H))
        assertEquals(24, points.size) // prices only, not market_caps and total_volumes
        val first = 44_472.85826973787
        assertEquals(PricePoint(1_797_595_200_000, first, first, first, 1_797_595_200_000), points.first())
        assertEquals(47_123.2826903968, points.last().price, 0.0)
        assertEquals(1_797_678_000_000, points.last().time)
    }

    @Test
    fun coinGeckoErrors() {
        assertEquals(emptyList<PricePoint>(), ChartMath.parseCoinGecko("""{"prices":[],"market_caps":[],"total_volumes":[]}"""))
        for (bad in listOf("", "[]", """{"error":{"status":{"error_code":10012}}}""", """{"prices":[[1797595200000,44472.8""")) {
            assertThrows(bad, IllegalArgumentException::class.java) { ChartMath.parseCoinGecko(bad) }
        }
    }
}
