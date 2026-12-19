package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.btcalert.ChartFixtures.text
import pl.btcalert.ChartFixtures.zip
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate

/** Reading the ECB history file – a zipped table with a row for every day, the newest first. */
class EcbHistoryTest {

    private val csv = text(ChartFixtures.ECB_HISTORY)

    private fun read(zip: InputStream, currency: String, since: String) = ChartMath.readEcbHistory(zip, currency, LocalDate.parse(since))
    private fun read(currency: String, since: String, csv: String = this.csv) = read(zip(csv).inputStream(), currency, since)

    /** Counts the bytes taken from the server. */
    private class Counting(source: InputStream) : FilterInputStream(source) {
        var count = 0
        override fun read(): Int = super.read().also { if (it >= 0) count++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
    }

    @Test
    fun ratesOfTheDollarAndOfTheCurrency() {
        assertEquals(
            listOf(
                FxRates.DayRate("USD", "2026-12-18", 1.0704), FxRates.DayRate("PLN", "2026-12-18", 4.4383),
                FxRates.DayRate("USD", "2026-12-17", 1.0711), FxRates.DayRate("PLN", "2026-12-17", 4.4565),
            ),
            read("pln", "2026-12-17"),
        )
    }

    @Test
    fun theSameRatesAsInTheDailyFile() {
        // The price card converts at the rates of the daily file, the chart at these.
        val daily = FxRates.parseLatest(RatesFixtures.text(RatesFixtures.ECB_XML), fetchedAt = 0)
        for ((code, rate) in daily.perEur) {
            val last = read(code.lowercase(), daily.date).filter { it.code == code }
            assertEquals(listOf(FxRates.DayRate(code, daily.date, rate)), last)
        }
    }

    @Test
    fun goesBackToTheGivenDay() {
        val days = read("pln", "2026-12-12").map { it.day }.distinct()
        assertEquals(listOf("2026-12-18", "2026-12-17", "2026-12-16", "2026-12-15", "2026-12-14"), days) // the 12th was a Saturday
        // A day before the beginning of the file: all of it.
        assertEquals("2024-12-20", read("pln", "1990-01-01").last().day)
        assertEquals(emptyList<FxRates.DayRate>(), read("pln", "2026-12-19"))
    }

    @Test
    fun theRestOfTheFileIsNotDownloaded() {
        val file = zip()
        fun taken(since: String) = Counting(file.inputStream()).also { read(it, "pln", since) }.count
        assertTrue("${taken("2026-12-11")} of ${file.size}", taken("2026-12-11") < file.size / 4)
        assertEquals(file.size.toDouble(), taken("2024-01-01").toDouble(), 200.0) // the list of files at the end is not needed
    }

    @Test
    fun euroNeedsOnlyTheDollar() {
        assertEquals(listOf(FxRates.DayRate("USD", "2026-12-18", 1.0704)), read("eur", "2026-12-18"))
    }

    @Test
    fun daysWithoutARateAreLeftOut() {
        // "N/A": the lev was replaced by the euro on 1.01.2026.
        val lev = read("bgn", "2025-12-01").filter { it.code == "BGN" }
        assertEquals("2025-12-31", lev.first().day)
        assertTrue(lev.all { it.perEur == 1.9558 })
        // A rate of 0 is not a rate: the price would be 0 or infinite.
        val zero = csv.replaceFirst("2026-12-18,1.0704,", "2026-12-18,0,")
        assertTrue(zero != csv)
        assertEquals(listOf("PLN"), read("pln", "2026-12-18", zero).map { it.code })
    }

    @Test
    fun lineEndingsDoNotMatter() {
        for (same in listOf(csv.replace("\n", "\r\n"), csv.trimEnd(), "$csv\n\n")) {
            assertTrue(same != csv)
            assertEquals(read("try", "2026-01-01"), read("try", "2026-01-01", same))
            assertEquals(read("try", "2020-01-01"), read("try", "2020-01-01", same))
        }
    }

    @Test
    fun anythingElseIsAnError() {
        val rows = csv.trimEnd().lines()
        val notTheFile = listOf(
            "<html><body>Not found</body></html>".byteInputStream(), "".byteInputStream(), csv.byteInputStream(), // not a zip
            zip("").inputStream(), zip("<html></html>").inputStream(), zip(text(ChartFixtures.YEAR_USD)).inputStream(),
            zip(csv.replaceFirst("USD", "XXX")).inputStream(), zip(csv.replaceFirst("PLN", "XXX")).inputStream(), // no such column
            zip(csv.replaceFirst("2026-12-17", "17 December 2026")).inputStream(),
            zip((rows.take(2) + rows[3] + rows[2] + rows.drop(4)).joinToString("\n")).inputStream(), // in another order
        )
        notTheFile.forEachIndexed { i, file ->
            assertThrows("$i", IllegalArgumentException::class.java) { read(file, "pln", "2025-06-01") }
        }
    }

    @Test
    fun aDownloadCutInTheMiddleIsAnError() {
        val file = zip()
        assertThrows(IOException::class.java) { read(file.copyOf(file.size / 2).inputStream(), "pln", "2024-12-20") }
        // What was needed had already come.
        assertEquals(read("pln", "2026-12-01"), read(file.copyOf(file.size / 2).inputStream(), "pln", "2026-12-01"))
    }
}
