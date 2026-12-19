package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.btcalert.RatesFixtures.BTC_USD
import pl.btcalert.RatesFixtures.DATE
import pl.btcalert.RatesFixtures.PRICES_1_1_14
import java.util.Locale

/**
 * The reference data of the rate tests: the numbers in [RatesFixtures] against the saved server answers,
 * and [PRICES_1_1_14] – the prices of version 1.1.14, the app that works, which the ECB code is compared with.
 *
 * On 18.12.2026 this test computed [PRICES_1_1_14] with the app code of 1.1.14 (NbpRates, tag v1.1.14).
 * NbpRates is gone since 1.2, so the test now uses an unchanged copy of its formula.
 */
class NbpBaselineTest {

    /** NbpRates.convert of version 1.1.14, copied unchanged: USD → PLN at the NBP rate → currency. */
    private fun price1114(usd: Double, currency: String, mids: Map<String, Double>): Double? {
        if (currency == "usd") return usd
        val usdPln = mids["USD"] ?: return null
        if (currency == "pln") return usd * usdPln
        val target = mids[currency.uppercase(Locale.ROOT)] ?: return null
        return usd * usdPln / target
    }

    @Test
    fun nbpNumbersComeFromTheNbpFile() {
        val file = RatesFixtures.text(RatesFixtures.NBP_TABLE)
        assertTrue(file.contains("\"no\":\"246/A/NBP/2026\",\"effectiveDate\":\"$DATE\""))
        val mids = Regex("\"code\":\"([A-Z]{3})\",\"mid\":([0-9.]+)").findAll(file)
            .associate { it.groupValues[1] to it.groupValues[2].toDouble() }
        for ((code, mid) in RatesFixtures.NBP_MIDS) assertEquals(code, mids.getValue(code), mid, 0.0)
    }

    @Test
    fun ecbNumbersComeFromTheEcbFile() {
        // Read without the app's code: every rate has a line of its own.
        val lines = RatesFixtures.text(RatesFixtures.ECB_XML).lines().map { it.trim() }
        assertEquals(listOf("<Cube time='$DATE'>"), lines.filter { "time=" in it })
        val rates = lines.filter { it.startsWith("<Cube currency='") }.map { it.split('\'') }.associate { it[1] to it[3].toDouble() }
        assertEquals(29, rates.size)
        for ((code, rate) in RatesFixtures.ECB_PER_EUR) assertEquals(code, rate, rates.getValue(code), 0.0)
    }

    @Test
    fun pricesOfVersion1114() {
        assertEquals(12, PRICES_1_1_14.size)
        for ((currency, expected) in PRICES_1_1_14) {
            assertEquals(currency, expected, price1114(BTC_USD, currency, RatesFixtures.NBP_MIDS)!!, expected * 1e-9)
        }
    }
}
