package pl.btcalert

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

/**
 * Which servers a price check asks and for what, and which error is shown after all of them failed
 * ([PriceSources.failure], since 1.1.14). Answers are not read here: org.json is only a stub in unit tests.
 */
class PriceSourcesTest {

    // --- What is asked ---

    /** Every request of a check in which each server fails, in order. */
    private fun asked(vararg currencies: String): List<String> {
        val urls = mutableListOf<String>()
        val e = assertThrows(IOException::class.java) {
            runBlocking {
                PriceSources.fetchRest(currencies.asList()) { url ->
                    urls += url
                    throw IOException("HTTP 503")
                }
            }
        }
        assertEquals("HTTP 503", e.message)
        return urls
    }

    @Test
    fun onlyTheDollarPrice() {
        val expected = listOf(
            "https://api.binance.com/api/v3/ticker/price?symbol=BTCUSDT",
            "https://data-api.binance.vision/api/v3/ticker/price?symbol=BTCUSDT",
            "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd",
        )
        for (currency in listOf("usd", "pln", "gbp", "chf", "cny", "cad", "aud", "czk")) {
            assertEquals(currency, expected, asked(currency))
        }
    }

    @Test
    fun alsoThePriceStraightFromThePair() {
        for (currency in listOf("eur", "jpy", "mxn", "brl", "try")) {
            val pairs = "%5B%22BTCUSDT%22%2C%22BTC${currency.uppercase()}%22%5D" // ["BTCUSDT","BTCEUR"]
            val expected = listOf(
                "https://api.binance.com/api/v3/ticker/price?symbols=$pairs",
                "https://data-api.binance.vision/api/v3/ticker/price?symbols=$pairs",
                "https://api.binance.com/api/v3/ticker/price?symbol=BTCUSDT",
                "https://data-api.binance.vision/api/v3/ticker/price?symbol=BTCUSDT",
                "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd,$currency",
            )
            assertEquals(currency, expected, asked(currency))
        }
    }

    @Test
    fun noPesosFromCoinGecko() {
        // On 19.12.2026 BTC/ARS was 81,801,396 on Binance and 75,916,957 at CoinGecko: with Binance down, a minimum
        // of 80,000,000 would have sent a false alert. The dollar price is fine, the peso one has to come from Binance.
        val urls = asked("ars")
        assertEquals(5, urls.size)
        assertTrue(urls[0], "BTCARS" in urls[0])
        assertTrue(urls[1], "BTCARS" in urls[1])
        assertEquals("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd", urls.last())
    }

    @Test
    fun severalCurrenciesInOneRequest() {
        // The saved currency and the ones picked on screen.
        val urls = asked("ars", "pln", "eur", "usd", "eur")
        assertEquals(5, urls.size)
        assertEquals(
            "https://api.binance.com/api/v3/ticker/price?symbols=%5B%22BTCUSDT%22%2C%22BTCARS%22%2C%22BTCEUR%22%5D",
            urls.first(),
        )
        assertEquals("https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd,eur", urls.last())
    }

    // --- Which error is shown ---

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
