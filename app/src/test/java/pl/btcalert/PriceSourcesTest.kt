package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

/** Which error is shown after every price source failed ([PriceSources.failure], since 1.1.14). */
class PriceSourcesTest {

    private fun unresolved(host: String) =
        UnknownHostException("Unable to resolve host \"$host\": No address associated with hostname")

    @Test
    fun noSourceResolvedMeansNoInternet() {
        // Airplane mode: both Binance servers and CoinGecko fail the same way.
        val last = unresolved("api.coingecko.com")
        val e = PriceSources.failure(listOf(unresolved("api.binance.com"), unresolved("data-api.binance.vision"), last))
        assertTrue(e is NoInternetException)
        assertSame(last, e.cause)
    }

    @Test
    fun alsoWithTheRequestForManyPairs() {
        // A currency with its own Binance pair (e.g. EUR): two more requests before the BTC/USDT ones.
        val errors = List(4) { unresolved("api.binance.com") } + unresolved("api.coingecko.com")
        assertTrue(PriceSources.failure(errors) is NoInternetException)
    }

    @Test
    fun aServerThatAnsweredKeepsTheRealError() {
        // Binance answered but refused (e.g. a blocked country), only CoinGecko was not resolved – there is internet.
        val last = unresolved("api.coingecko.com")
        assertSame(last, PriceSources.failure(listOf(IOException("HTTP 451"), IOException("HTTP 451"), last)))
    }

    @Test
    fun otherErrorsStayAsTheyAre() {
        val last = IOException("HTTP 429")
        assertSame(last, PriceSources.failure(listOf(unresolved("api.binance.com"), unresolved("data-api.binance.vision"), last)))
    }

    @Test
    fun noAttemptAtAll() {
        assertEquals("No price source available", PriceSources.failure(emptyList()).message)
    }
}
