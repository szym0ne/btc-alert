package pl.btcalert

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The real ECB through the app's own HTTP code – the one thing a fake server cannot check:
 * that [FxRates] really hands `Accept: text/csv` to `Http.get`. It needs the internet, so it runs
 * only on request, before every test build: set `BTC_ALERT_LIVE=1` (or the system property `btcalert.live=1`).
 */
class EcbLiveTest {

    @Test
    fun realEcbAnswerThroughHttpGet() {
        assumeTrue(
            "Set BTC_ALERT_LIVE=1 to ask the real ECB",
            System.getenv("BTC_ALERT_LIVE") == "1" || System.getProperty("btcalert.live") == "1",
        )
        val rates = runBlocking { FxRates.fetchLatest() }
        assertEquals(RatesFixtures.ECB_PER_EUR.keys, rates.perEur.keys)
        // Around holidays (Easter, Christmas) the ECB publishes nothing for up to 4–5 days.
        val age = ChronoUnit.DAYS.between(LocalDate.parse(rates.date), LocalDate.now())
        assertTrue("rates from ${rates.date}", age in 0L..6L)
        val usdPln = FxRates.usdRate("pln", rates)!!
        assertTrue("1 USD = $usdPln PLN", usdPln in 3.0..6.0)
    }
}
