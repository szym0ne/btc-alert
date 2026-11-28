package pl.btcalert

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AmountInputTest {

    private val pl = AmountInput.symbols(Locale.forLanguageTag("pl-PL"))
    private val en = AmountInput.symbols(Locale.US)

    private fun sanitizePl(s: String) = AmountInput.sanitize(s, pl.first, pl.second)
    private fun sanitizeEn(s: String) = AmountInput.sanitize(s, en.first, en.second)

    @Test
    fun symbols() {
        assertTrue("PL grouping should be a space", pl.first in setOf(' ', ' ', ' '))
        assertEquals(',', pl.second)
        assertEquals(',', en.first)
        assertEquals('.', en.second)
    }

    @Test
    fun sanitizePolish() {
        assertEquals("", sanitizePl(""))
        assertEquals("", sanitizePl("abc"))
        assertEquals("1000000", sanitizePl("1000000"))
        assertEquals("96412,5", sanitizePl("96 412,5"))
        assertEquals("96412,5", sanitizePl("96412.5")) // kropka też jako część dziesiętna
        assertEquals("96412,55", sanitizePl("96412,555")) // najwyżej 2 miejsca po przecinku
        assertEquals("5", sanitizePl("0005"))
        assertEquals("0", sanitizePl("0"))
        assertEquals("0,5", sanitizePl(",5"))
        assertEquals("96412,5", sanitizePl("96,412.50")) // wklejony zapis angielski
        assertEquals("1000000", sanitizePl("1.000.000")) // wklejony zapis z kropkami
    }

    @Test
    fun sanitizeEnglish() {
        assertEquals("100000", sanitizeEn("100,000")) // przecinek = separator tysięcy
        assertEquals("96412.50", sanitizeEn("96,412.50"))
        assertEquals("1000000", sanitizeEn("1.000.000"))
        assertEquals("0.5", sanitizeEn(".5"))
    }

    @Test
    fun parseAndToRaw() {
        assertEquals(96412.5, AmountInput.parse("96412,5")!!, 0.0)
        assertEquals(96412.5, AmountInput.parse("96412.50")!!, 0.0)
        assertEquals(96412.0, AmountInput.parse("96412,")!!, 0.0)
        assertNull(AmountInput.parse("0"))
        assertNull(AmountInput.parse(""))
        assertEquals("100000", AmountInput.toRaw(100000.0, ','))
        assertEquals("96412,5", AmountInput.toRaw(96412.5, ','))
        assertEquals("0.3", AmountInput.toRaw(0.1 + 0.2, '.'))
    }

    @Test
    fun thousandsSeparatorsPolish() {
        val t = ThousandsSeparatorTransformation(pl.first, pl.second)
        val g = pl.first
        assertEquals("1${g}000${g}000", t.filter(AnnotatedString("1000000")).text.text)
        assertEquals("96${g}412,5", t.filter(AnnotatedString("96412,5")).text.text)
        assertEquals("999", t.filter(AnnotatedString("999")).text.text)
        assertEquals("", t.filter(AnnotatedString("")).text.text)
    }

    @Test
    fun thousandsSeparatorsEnglish() {
        val t = ThousandsSeparatorTransformation(en.first, en.second)
        assertEquals("1,000,000", t.filter(AnnotatedString("1000000")).text.text)
        assertEquals("96,412.5", t.filter(AnnotatedString("96412.5")).text.text)
    }

    /** Kursor: mapowanie mieści się w granicach, rośnie i wraca do tej samej pozycji. */
    @Test
    fun cursorMapping() {
        val t = ThousandsSeparatorTransformation(pl.first, pl.second)
        for (raw in listOf("", "1", "1000", "1000000", "96412,5", "1234567890,12", "0,5")) {
            val result = t.filter(AnnotatedString(raw))
            val out = result.text.text
            val map = result.offsetMapping
            var previous = -1
            for (o in 0..raw.length) {
                val tr = map.originalToTransformed(o)
                assertTrue("in bounds for '$raw' at $o", tr in 0..out.length)
                assertTrue("monotonic for '$raw' at $o", tr > previous)
                assertEquals("round trip for '$raw' at $o", o, map.transformedToOriginal(tr))
                previous = tr
            }
            assertEquals(out.length, map.originalToTransformed(raw.length))
            for (tOffset in 0..out.length) {
                assertTrue(map.transformedToOriginal(tOffset) in 0..raw.length)
            }
        }
    }

    @Test
    fun nbpConversion() {
        val rates = NbpRates.Rates(mids = mapOf("USD" to 4.0, "EUR" to 4.25), date = "2026-11-25", fetchedAt = 0L)
        assertEquals(100.0, NbpRates.convert(100.0, "usd", null)!!, 0.0)
        assertEquals(400.0, NbpRates.convert(100.0, "pln", rates)!!, 1e-9)
        assertEquals(100.0 * 4.0 / 4.25, NbpRates.convert(100.0, "eur", rates)!!, 1e-9)
        assertNull(NbpRates.convert(100.0, "pln", null)) // bez kursu NBP nie zgadujemy ceny
    }

    /** Przeliczanie progów min/max przy zmianie waluty – zaokrąglenie do pełnych jednostek. */
    @Test
    fun thresholdConversion() {
        assertEquals("408350", AmountInput.convert("100000", 4.0835, ','))
        assertEquals("91234", AmountInput.convert("100000", 0.912341, ','))
        assertEquals("", AmountInput.convert("", 4.0, ','))
        assertEquals("1500", AmountInput.convert("1500,4", 1.0, ','))
    }

    /** Waluty bez części dziesiętnej (JPY). */
    @Test
    fun noFractionCurrency() {
        assertEquals("123", AmountInput.sanitize("123,45", pl.first, pl.second, fractionDigits = 0))
        assertEquals("9649799", AmountInput.toRaw(9_649_799.4, ',', fractionDigits = 0))
    }
}
