package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Która cena jest pokazywana dla USD / EUR / PLN i skąd pochodzi. */
class PriceDisplayTest {

    private val fx = NbpRates.Rates(usdPln = 4.0, eurPln = 4.4, date = "2026-11-25", fetchedAt = 0L)
    private val now = 1_800_000_000_000L

    private fun snapshot(eurAt: Long? = now, eur: Double? = 55_000.0) = PriceState.Snapshot(
        priceUsd = 60_000.0, updatedAt = now, source = PriceSource.BINANCE_WS,
        priceEur = eur, eurUpdatedAt = if (eur == null) null else eurAt,
        eurSource = if (eur == null) null else PriceSource.BINANCE_WS,
    )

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
    fun eurFallsBackToNbpWhenPairMissing() {
        val p = snapshot(eur = null).priceIn("eur", fx)!!
        assertEquals(60_000.0 * 4.0 / 4.4, p.value, 1e-6)
        assertFalse(p.direct)
    }

    @Test
    fun eurFallsBackToNbpWhenPairIsStale() {
        val p = snapshot(eurAt = now - 10 * 60_000L).priceIn("eur", fx)!!
        assertFalse(p.direct)
    }

    @Test
    fun plnIsAlwaysConvertedViaNbp() {
        val p = snapshot().priceIn("pln", fx)!!
        assertEquals(240_000.0, p.value, 1e-6)
        assertFalse(p.direct)
        assertNull(snapshot().priceIn("pln", null)) // bez kursu NBP nie zgadujemy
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
