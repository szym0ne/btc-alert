package pl.btcalert

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.btcalert.RatesFixtures.BTC_USD
import pl.btcalert.RatesFixtures.DATE
import pl.btcalert.RatesFixtures.ECB_PER_EUR
import pl.btcalert.RatesFixtures.PRICES_1_1_14
import java.time.LocalDate
import java.time.ZoneId

/**
 * ECB rates instead of NBP (version 1.2, docs/pl/spec-wykres.md, part 1), written before the new code
 * against the real ECB file. Each group guards against one mistake:
 *  1. what the ECB is asked for – its daily file, which comes at once. The ECB data API gives the same rates, but
 *     on 19.12.2026 it needed from 3 to over 50 s, and a check waits for them 10 s at most
 *     (the real `Http.get` call is checked by EcbLiveTest),
 *  2. reading the file – a wrong answer must not pass for new rates,
 *  3. direction of the formula – ECB rates are units per 1 EUR, NBP rates were PLN per 1 unit,
 *  4. moving the rates saved by 1.1.14 (and 1.0) to the new form.
 * The 5th mistake – an older version reading ECB rates as NBP ones – is prevented in Prefs:
 * the new rates get a new key, and the old NBP record is read-only (no setter).
 */
class EcbRatesTest {

    private val now = 1_800_000_000_000L
    private val snapshot = PriceState.Snapshot(priceUsd = BTC_USD, updatedAt = now, source = PriceSource.BINANCE_REST)
    private val xml = RatesFixtures.text(RatesFixtures.ECB_XML)

    private fun ecb() = FxRates.parseLatest(xml, fetchedAt = now)

    private fun assertClose(message: String, expected: Double, actual: Double, relative: Double) =
        assertEquals(message, expected, actual, expected * relative)

    // --- 1. What the ECB is asked for ---

    @Test
    fun asksForTheDailyFile() {
        val asked = mutableListOf<String>()
        val rates = runBlocking { FxRates.fetchLatest(get = { url, _ -> asked += url; xml }, now = now) }
        assertEquals(listOf(RatesFixtures.ECB_DAILY_URL), asked)
        assertEquals(ECB_PER_EUR, rates.perEur)
        assertEquals(DATE, rates.date)
        assertEquals(now, rates.fetchedAt)
    }

    @Test
    fun everyAppCurrencyExceptEurAndArsHasARate() {
        // EUR is the base and ARS has no ECB rate. The other currencies of the file are not needed.
        val converted = Currencies.all.filter { it.needsFx && it.code != "eur" }.map { it.upper }
        assertEquals((converted + "USD").toSet(), ecb().perEur.keys)
    }

    // --- 2. Reading the file ---

    @Test
    fun quotesAndLineBreaksDoNotMatter() {
        // The ECB itself writes its 90-day file with double quotes and in one line.
        val same = listOf(
            xml.replace('\'', '"'), xml.replace(Regex("[\n\t]"), ""), xml.replace("\n", "\r\n"), "\uFEFF$xml",
            xml.replace('\'', '"').replace(Regex("[\n\t]"), ""),
        )
        for (text in same) {
            assertTrue(text != xml)
            val rates = FxRates.parseLatest(text, fetchedAt = now)
            assertEquals(ECB_PER_EUR, rates.perEur)
            assertEquals(DATE, rates.date)
        }
    }

    @Test
    fun ofSeveralDaysTheNewestCounts() {
        // The koruna has no rate on the last day, so the one from the day before stays.
        val day = "<Cube time='$DATE'>" + xml.substringAfter("<Cube time='$DATE'>").substringBefore("</Cube>").replace("'CZK'", "'XXX'") + "</Cube>"
        val dayBefore = "<Cube time='2026-12-17'><Cube currency='USD' rate='1.0711'/><Cube currency='CZK' rate='24.495'/></Cube>"
        for (days in listOf(day + dayBefore, dayBefore + day)) {
            val rates = FxRates.parseLatest("<Envelope><Cube>$days</Cube></Envelope>", fetchedAt = now)
            assertEquals(ECB_PER_EUR + ("CZK" to 24.495), rates.perEur)
            assertEquals(DATE, rates.date)
        }
    }

    @Test
    fun wrongAnswersAreErrorsNotNewRates() {
        val wrong = listOf(
            "",
            "<html><body>Service unavailable</body></html>",
            "{\"header\":{\"id\":\"1835f403\"},\"dataSets\":[]}",
            xml.replace("time='$DATE'", ""), // rates of an unknown day
            xml.lines().filterNot { "'USD'" in it }.joinToString("\n"),
            xml.replace("rate='1.0704'", "rate='N/A'"),
            xml.replace("rate='1.0704'", "rate='0'"),
            xml.replace("rate='1.0704'", "rate='1,0704'"),
        )
        for (answer in wrong) {
            assertTrue(answer != xml)
            assertThrows(answer, IllegalArgumentException::class.java) { FxRates.parseLatest(answer, fetchedAt = now) }
        }
    }

    @Test
    fun currencyMissingFromTheAnswerKeepsItsOldRate() {
        val old = FxRates.Rates(mapOf("USD" to 1.05, "PLN" to 4.30, "CZK" to 25.0), "2026-12-17", 1L)
        val fresh = FxRates.Rates(mapOf("USD" to 1.0704, "PLN" to 4.4383), DATE, 2L)
        val merged = FxRates.merge(old, fresh)
        assertEquals(mapOf("USD" to 1.0704, "PLN" to 4.4383, "CZK" to 25.0), merged.perEur)
        assertEquals(DATE, merged.date)
        assertEquals(2L, merged.fetchedAt)
        assertEquals(fresh, FxRates.merge(null, fresh))
    }

    // --- 3. Direction of the formula ---

    @Test
    fun pricesMatchVersion1114WithinOnePercent() {
        // On 18.12.2026 ECB and NBP prices differed by at most 0.29% (MXN). A reversed formula gives a price
        // 17 times too low, a formula without dividing by the USD rate one 7% too high – both fail here.
        val rates = ecb()
        for ((currency, old) in PRICES_1_1_14) {
            val shown = snapshot.priceIn(currency, rates)!!
            assertFalse(currency, shown.direct)
            assertClose(currency, old, shown.value, 0.01)
        }
        assertEquals(BTC_USD, snapshot.priceIn("usd", rates)!!.value, 0.0)
        assertNull(snapshot.priceIn("ars", rates)) // no ECB rate for ARS – only the BTC/ARS pair
    }

    @Test
    fun formulaGoesThroughEur() {
        // price = USD price ÷ (USD per 1 EUR) × (currency per 1 EUR)
        val rates = ecb()
        assertClose("pln", 189032.6038976084, snapshot.priceIn("pln", rates)!!.value, 1e-9)
        assertClose("eur", 42591.2182361734, snapshot.priceIn("eur", rates)!!.value, 1e-9)
        assertClose("jpy", 7362743.8964872947, snapshot.priceIn("jpy", rates)!!.value, 1e-9)
        // Source line: "1 USD = 4.1464 PLN".
        assertEquals(4.4383 / 1.0704, FxRates.usdRate("pln", rates)!!, 1e-12)
        assertEquals(1 / 1.0704, FxRates.usdRate("eur", rates)!!, 1e-12)
        assertEquals(1.0, FxRates.usdRate("usd", null)!!, 0.0)
        assertNull(FxRates.usdRate("pln", null)) // without a rate we do not guess
    }

    // --- 4. Moving the saved NBP rates ---

    @Test
    fun movedNbpRatesGiveExactlyThePricesOfVersion1114() {
        val moved = FxRates.fromNbp(RatesFixtures.NBP_MIDS, DATE)!!
        assertEquals(DATE, moved.date)
        assertEquals(0L, moved.fetchedAt) // the first check after the update fetches ECB rates at once
        for ((currency, old) in PRICES_1_1_14) {
            assertClose(currency, old, snapshot.priceIn(currency, moved)!!.value, 1e-9)
        }
    }

    @Test
    fun movedRatesOfVersion10() {
        // Version 1.0 kept only USD and EUR (in PLN); Prefs reads them into the same NBP form.
        val moved = FxRates.fromNbp(mapOf("USD" to 4.1458, "EUR" to 4.4470), DATE)!!
        for (currency in listOf("pln", "eur")) {
            assertClose(currency, PRICES_1_1_14.getValue(currency), snapshot.priceIn(currency, moved)!!.value, 1e-9)
        }
        assertNull(snapshot.priceIn("gbp", moved))
    }

    @Test
    fun nothingToMoveWithoutUsdAndEur() {
        assertNull(FxRates.fromNbp(mapOf("USD" to 4.1458, "GBP" to 5.3045), DATE))
        assertNull(FxRates.fromNbp(mapOf("EUR" to 4.4470), DATE))
    }

    // --- An outdated rate is marked on the price card ---

    /** Noon of that day in this computer's time zone, like System.currentTimeMillis(). */
    private fun noon(day: String): Long =
        LocalDate.parse(day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun rateOlderThanAWeekIsOutdated() {
        // Last attempt to refresh on the day [tried]; the newest rate the app has is still that of [date].
        fun stale(date: String, tried: String) =
            FxRates.isStale(FxRates.Rates(ECB_PER_EUR, date, fetchedAt = noon(DATE), triedAt = noon(tried)))
        // The longest normal breaks of the ECB, 5 days: Easter 2027 (Thursday's rate until Tuesday 16:00)
        // and Christmas on a Monday (2028: Friday's rate until Wednesday 16:00).
        assertFalse(stale("2027-03-25", "2027-03-30"))
        assertFalse(stale("2028-12-22", "2028-12-27"))
        assertFalse(stale(DATE, "2026-12-25")) // 7 days – not yet
        assertTrue(stale(DATE, "2026-12-26")) // 8 days
        assertTrue(stale(DATE, "2027-02-01"))
        assertFalse(stale(DATE, "2026-12-01")) // the phone's clock set back
        assertFalse(stale("not a date", "2027-02-01"))
    }

    @Test
    fun oldRateIsOutdatedOnlyAfterAnAttemptToRefreshIt() {
        // The app was not used for a month. Until the ECB answers it shows the rate from then – without
        // "couldn't fetch a newer one", because it has not tried yet.
        val saved = FxRates.Rates(ECB_PER_EUR, DATE, fetchedAt = noon(DATE))
        assertFalse(FxRates.isStale(saved))
        assertFalse(FxRates.isStale(FxRates.fromNbp(RatesFixtures.NBP_MIDS, DATE)!!)) // the same after the update from 1.1.14

        val failed = saved.copy(triedAt = noon("2027-01-18"))
        assertTrue(FxRates.isStale(failed))
        // The ECB answers, but still with the old rates.
        assertTrue(FxRates.isStale(FxRates.Rates(ECB_PER_EUR, DATE, fetchedAt = noon("2027-01-18"))))
        // New rates after a failed attempt.
        val fresh = FxRates.Rates(ECB_PER_EUR, "2027-01-18", fetchedAt = noon("2027-01-18"))
        assertFalse(FxRates.isStale(FxRates.merge(failed, fresh)))
    }
}
