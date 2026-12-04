package pl.btcalert

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

/** Number format in every app language and the phone's region with a language picked from the list. */
class LocaleFormatTest {

    private fun tag(t: String): Locale = Locale.forLanguageTag(t)

    /** Non-breaking (pl, cs) and narrow (fr) spaces as ordinary ones – easier to compare. */
    private fun price(value: Double, currency: String, locale: Locale, wholeUnits: Boolean = false) =
        formatPrice(value, currency, locale, wholeUnits).replace(' ', ' ').replace(' ', ' ')

    @Test
    fun separatorsForEveryAppLanguage() {
        val expected = mapOf(
            "pl" to "1 234 567,89", "cs" to "1 234 567,89", "fr" to "1 234 567,89", "uk" to "1 234 567,89",
            "de" to "1.234.567,89", "es" to "1.234.567,89", "it" to "1.234.567,89", "pt-BR" to "1.234.567,89",
            "tr" to "1.234.567,89",
            "en" to "1,234,567.89", "ja" to "1,234,567.89", "zh-CN" to "1,234,567.89",
        )
        assertEquals(AppLanguage.tags.toSet(), expected.keys) // new language = add its format here
        expected.forEach { (t, number) -> assertEquals(t, "$number EUR", price(1_234_567.89, "eur", tag(t))) }
        assertEquals("9,649,799 JPY", price(9_649_799.4, "jpy", tag("ja"))) // yen without a decimal part
    }

    @Test
    fun notificationsShowWholeUnits() {
        assertEquals("385 412 PLN", price(385_412.35, "pln", tag("pl"), wholeUnits = true))
        assertEquals("385 413 PLN", price(385_412.5, "pln", tag("pl"), wholeUnits = true)) // .50 goes up
        assertEquals("385 412 PLN", price(385_412.49, "pln", tag("pl"), wholeUnits = true))
        assertEquals("1,234,568 USD", price(1_234_567.89, "usd", tag("en"), wholeUnits = true))
        assertEquals("1.234.568 EUR", price(1_234_567.89, "eur", tag("de"), wholeUnits = true))
        assertEquals("9,649,800 JPY", price(9_649_799.5, "jpy", tag("ja"), wholeUnits = true))
        assertEquals("385 412,35 PLN", price(385_412.35, "pln", tag("pl"))) // main screen unchanged
    }

    @Test
    fun inputFieldsUseTheSameSeparators() {
        val (grouping, decimal) = AmountInput.symbols(tag("de"))
        assertEquals('.' to ',', grouping to decimal)
        val raw = AmountInput.sanitize("95.000,5", grouping, decimal) // in German a dot separates thousands
        assertEquals("95000,5", raw)
        assertEquals("95.000,5", ThousandsSeparatorTransformation(grouping, decimal).filter(AnnotatedString(raw)).text.text)
        assertEquals(95_000.5, AmountInput.parse(raw)!!, 0.0)
    }

    @Test
    fun chosenLanguageTakesPhoneRegion() {
        assertEquals(tag("es-MX"), formatLocale(tag("es"), listOf(tag("es-MX"), tag("en-US"))))
        assertEquals(tag("es-MX"), formatLocale(tag("es"), listOf(tag("pl-PL"), tag("es-MX")))) // second phone language
        assertEquals(tag("pl-PL"), formatLocale(tag("pl"), listOf(tag("pl-PL"))))
        assertEquals("1,234,567.89 MXN", price(1_234_567.89, "mxn", formatLocale(tag("es"), listOf(tag("es-MX")))))
        assertEquals("1.234.567,89 MXN", price(1_234_567.89, "mxn", tag("es"))) // no region: the format used in Spain
        // Italiano on a phone set to Switzerland: Swiss format with an apostrophe.
        assertEquals(tag("it-CH"), formatLocale(tag("it"), listOf(tag("it-CH"))))
        assertEquals("1’234’567.89 CHF", price(1_234_567.89, "chf", formatLocale(tag("it"), listOf(tag("it-CH")))))
    }

    @Test
    fun otherwiseLanguageKeepsItsOwnFormat() {
        assertEquals(tag("en"), formatLocale(tag("en"), listOf(tag("pl-PL")))) // English on a Polish phone
        assertEquals(tag("tr"), formatLocale(tag("tr"), emptyList()))
        assertEquals(tag("es"), formatLocale(tag("es"), listOf(tag("es")))) // phone without a region
        assertEquals(tag("pt-BR"), formatLocale(tag("pt-BR"), listOf(tag("pt-PT")))) // region chosen together with the language
        assertEquals(tag("zh-CN"), formatLocale(tag("zh-CN"), listOf(tag("zh-TW"))))
    }

    /** Date and time in the phone's time zone (the same way [showYear] counts). */
    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, 0) }.timeInMillis

    @Test
    fun yearOnlyWhenTheDateIsInAnotherYear() {
        val endOf2026 = at(2026, 12, 30)
        assertFalse(showYear(at(2026, 12, 2), endOf2026)) // "next 2.12, 12:14"
        assertTrue(showYear(at(2027, 1, 2), endOf2026)) // next check already in 2027
        val newYear = at(2027, 1, 1)
        assertTrue(showYear(at(2026, 12, 30), newYear)) // last check still in 2026
        assertFalse(showYear(at(2027, 1, 2), newYear))
    }
}
