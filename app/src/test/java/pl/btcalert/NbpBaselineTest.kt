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
    fun ecbFileEndsLinesWithCrLfAndHoldsTheseRates() {
        val file = RatesFixtures.text(RatesFixtures.ECB_CSV)
        val lines = file.split("\n").dropLast(1) // the answer ends with a line break
        assertEquals(13, lines.size) // header + 12 currencies
        assertTrue("every line ends with CR LF", lines.all { it.endsWith("\r") })
        val rows = lines.drop(1).map { it.removeSuffix("\r").split(",") }
        assertTrue(rows.all { it[6] == DATE })
        assertEquals(RatesFixtures.ECB_PER_EUR, rows.associate { it[2] to it[7].toDouble() })
    }

    @Test
    fun theOldAcceptHeaderGetsJsonFromTheEcb() {
        val file = RatesFixtures.text(RatesFixtures.ECB_JSON)
        assertTrue(file.startsWith("{") && file.contains("\"dataSets\""))
    }

    @Test
    fun pricesOfVersion1114() {
        assertEquals(12, PRICES_1_1_14.size)
        for ((currency, expected) in PRICES_1_1_14) {
            assertEquals(currency, expected, price1114(BTC_USD, currency, RatesFixtures.NBP_MIDS)!!, expected * 1e-9)
        }
    }
}
