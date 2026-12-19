package pl.btcalert

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The real ECB through the app's own HTTP code – the one thing a fake server cannot check. It needs the
 * internet, so it runs only on request, before every test build:
 * `BTC_ALERT_LIVE=1 ./gradlew testDebugUnitTest --tests pl.btcalert.EcbLiveTest --rerun`
 */
class EcbLiveTest {

    @Test
    fun realEcbAnswerThroughHttpGet() {
        assumeTrue("Set BTC_ALERT_LIVE=1 to ask the real ECB", System.getenv("BTC_ALERT_LIVE") == "1")
        val started = System.nanoTime()
        val rates = runBlocking { FxRates.fetchLatest() }
        val took = (System.nanoTime() - started) / 1_000_000
        assertEquals(RatesFixtures.ECB_PER_EUR.keys, rates.perEur.keys)
        // Around holidays (Easter, Christmas) the ECB publishes nothing for up to 4–5 days.
        val age = ChronoUnit.DAYS.between(LocalDate.parse(rates.date), LocalDate.now())
        assertTrue("rates from ${rates.date}", age in 0L..6L)
        val usdPln = FxRates.usdRate("pln", rates)!!
        assertTrue("1 USD = $usdPln PLN", usdPln in 3.0..6.0)
        // A price check waits for the rates first, so a slow source would delay alerts. Normally it takes below 0.5 s.
        assertTrue("$took ms", took < 3_000)
    }
}
