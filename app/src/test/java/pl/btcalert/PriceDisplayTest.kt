package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which price is shown for a currency and where it comes from. */
class PriceDisplayTest {

    /** ECB rates: 1 EUR = 1.1 USD = 4.4 PLN = 0.88 GBP = 176 JPY (so 1 USD = 4 PLN = 0.8 GBP = 160 JPY). */
    private val fx = FxRates.Rates(
        perEur = mapOf("USD" to 1.1, "PLN" to 4.4, "GBP" to 0.88, "JPY" to 176.0),
        date = "2026-11-25",
        fetchedAt = 0L,
    )
    private val now = 1_800_000_000_000L

    private fun snapshot(direct: Map<String, DirectPrice> = mapOf("eur" to DirectPrice(55_000.0, now, PriceSource.BINANCE_WS))) =
        PriceState.Snapshot(priceUsd = 60_000.0, updatedAt = now, source = PriceSource.BINANCE_WS, direct = direct)

    @Test
    fun usdIsDirect() {
        val p = snapshot().priceIn("usd", fx)!!
        assertEquals(60_000.0, p.value, 0.0)
        assertTrue(p.direct)
        assertEquals("BTC/USDT", p.source.usdPair)
    }

    @Test
    fun eurComesFromBtcEurPair() {
        val p = snapshot().priceIn("eur", fx)!!
        assertEquals(55_000.0, p.value, 0.0)
        assertTrue(p.direct)
    }

    @Test
    fun eurFallsBackToEcbRateWhenPairMissing() {
        val p = snapshot(direct = emptyMap()).priceIn("eur", fx)!!
        assertEquals(60_000.0 / 1.1, p.value, 1e-6)
        assertFalse(p.direct)
    }

    @Test
    fun eurFallsBackToEcbRateWhenPairIsStale() {
        val stale = mapOf("eur" to DirectPrice(55_000.0, now - 20 * 60_000L, PriceSource.BINANCE_WS))
        assertFalse(snapshot(direct = stale).priceIn("eur", fx)!!.direct)
    }

    @Test
    fun plnAndGbpAreAlwaysConvertedAtEcbRate() {
        val pln = snapshot().priceIn("pln", fx)!!
        assertEquals(240_000.0, pln.value, 1e-6)
        assertFalse(pln.direct)
        val gbp = snapshot().priceIn("gbp", fx)!!
        assertEquals(48_000.0, gbp.value, 1e-6) // through EUR: USD → EUR → GBP
        assertNull(snapshot().priceIn("pln", null)) // without the ECB rate we do not guess
        assertNull(snapshot().priceIn("czk", fx)) // no CZK rate
    }

    @Test
    fun jpyDirectOrAtEcbRate() {
        val direct = snapshot(direct = mapOf("jpy" to DirectPrice(9_600_000.0, now, PriceSource.BINANCE_REST))).priceIn("jpy", fx)!!
        assertTrue(direct.direct)
        assertEquals(9_600_000.0, direct.value, 0.0)
        val converted = snapshot(direct = emptyMap()).priceIn("jpy", fx)!!
        assertEquals(9_600_000.0, converted.value, 1e-3)
        assertFalse(converted.direct)
    }

    @Test
    fun arsHasNoEcbFallback() {
        assertNull(snapshot(direct = emptyMap()).priceIn("ars", fx))
        val ars = snapshot(direct = mapOf("ars" to DirectPrice(106_000_000.0, now, PriceSource.BINANCE_WS))).priceIn("ars", fx)!!
        assertTrue(ars.direct)
    }

    @Test
    fun ecbUsdRate() {
        assertEquals(4.0, FxRates.usdRate("pln", fx)!!, 1e-9)
        assertEquals(1 / 1.1, FxRates.usdRate("eur", fx)!!, 1e-9)
        assertEquals(1.0, FxRates.usdRate("usd", null)!!, 0.0)
    }

    @Test
    fun currencies() {
        assertEquals(14, Currencies.all.size)
        assertEquals(listOf("usd", "eur", "jpy", "gbp", "chf"), Currencies.all.take(5).map { it.code })
        assertEquals("pln", Currencies.forCountry("PL"))
        assertEquals("eur", Currencies.forCountry("DE"))
        assertEquals("eur", Currencies.forCountry("BG"))
        assertEquals("jpy", Currencies.forCountry("jp"))
        assertEquals("usd", Currencies.forCountry("US"))
        assertEquals("usd", Currencies.forCountry(""))
        assertEquals(0, Currencies.of("jpy")!!.fractionDigits)
        assertEquals(2, Currencies.of("pln")!!.fractionDigits)
        assertEquals("BTC/USDT", Currencies.of("usd")!!.pair)
        assertEquals("BTC/JPY", Currencies.of("jpy")!!.pair)
        assertNull(Currencies.of("gbp")!!.pair) // only at the ECB rate
        assertEquals("jpy", Currencies.bySymbol("BTCJPY")!!.code)
        assertTrue(Currencies.needsFx("pln"))
        assertTrue(Currencies.needsFx("eur"))
        assertFalse(Currencies.needsFx("ars"))
        assertFalse(Currencies.needsFx("usd"))
    }

    @Test
    fun removedLongIntervalsBecomeWeekly() {
        // "Every 2 weeks" (20,160 min) and "every month" (43,200 min) removed in 1.1.7 – saved
        // earlier, they are now "every week", not real time.
        assertEquals(CheckInterval.WEEK_1, CheckInterval.fromMinutes(14 * 1440))
        assertEquals(CheckInterval.WEEK_1, CheckInterval.fromMinutes(30 * 1440))
        assertEquals(CheckInterval.WEEK_1, CheckInterval.fromMinutes(CheckInterval.WEEK_1.minutes))
        assertEquals(CheckInterval.LIVE, CheckInterval.fromMinutes(0)) // real time chosen deliberately
        assertEquals(CheckInterval.MIN_5, CheckInterval.fromMinutes(15)) // unknown value – the default
        assertEquals(CheckInterval.MIN_5, CheckInterval.DEFAULT) // new installation (since 1.1.8)
        assertEquals(CheckInterval.WEEK_1, CheckInterval.entries.last()) // the longest interval
        assertEquals(3 * 24 * 60 * 60_000L, CheckInterval.DAY_3.nextDelayMs())
    }

    @Test
    fun storedSourcesFromOlderVersions() {
        assertEquals(PriceSource.BINANCE_WS, PriceSource.fromStored("BINANCE_WS"))
        assertEquals(PriceSource.BINANCE_WS, PriceSource.fromStored("Binance WebSocket"))
        assertEquals(PriceSource.BINANCE_REST, PriceSource.fromStored("Binance REST"))
        assertEquals(PriceSource.COINGECKO, PriceSource.fromStored("CoinGecko"))
        assertNull(PriceSource.fromStored(null))
        assertEquals("BTC/USD", PriceSource.COINGECKO.usdPair)
        assertEquals("Binance REST", PriceSource.BINANCE_REST.label)
    }
}
