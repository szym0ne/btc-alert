package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** What lint does not check in the texts of the 12 languages: what they say and which values they take. */
class TranslationsTest {

    /** Texts by language ("" – English) and name. */
    private val texts: Map<String, Map<String, String>> = File("src/main/res").listFiles()!!
        .filter { File(it, "strings.xml").exists() }
        .associate { folder ->
            val all = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(folder, "strings.xml")).getElementsByTagName("string")
            folder.name.removePrefix("values").removePrefix("-") to
                (0 until all.length).map { all.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
        }

    private fun values(text: String): List<String> = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.toSet().sorted()

    @Test
    fun everyLanguageTakesTheSameValues() {
        assertEquals(setOf("", "cs", "de", "es", "fr", "it", "ja", "pl", "pt", "tr", "uk", "zh"), texts.keys)
        val english = texts.getValue("")
        for ((language, translated) in texts) {
            for ((name, text) in translated) assertEquals("$language $name", values(english.getValue(name)), values(text))
        }
    }

    @Test
    fun rateLineNamesItsSource() {
        // Version 1.2 showed the last NBP rate from before the update as one of the ECB.
        val ecb = mapOf("pl" to "EBC", "de" to "EZB", "es" to "BCE", "fr" to "BCE", "it" to "BCE", "pt" to "BCE", "uk" to "ЄЦБ", "zh" to "欧洲央行")
        for ((language, text) in texts) {
            val bank = ecb[language] ?: "ECB"
            val fromEcb = text.getValue("main_fx_converted")
            assertTrue(fromEcb, bank in fromEcb)
            assertFalse(fromEcb, "NBP" in fromEcb)
            val fromNbp = text.getValue("main_fx_converted_nbp")
            assertTrue(fromNbp, "NBP" in fromNbp)
            assertFalse(fromNbp, bank in fromNbp)
            // The date and the whole "1 USD = 4,1464 PLN" from the code, which keeps it in one line.
            for (line in listOf(fromEcb, fromNbp)) {
                assertEquals(line, listOf("%1\$s", "%2\$s"), values(line))
                assertFalse(line, "USD" in line)
            }
        }
    }

    @Test
    fun calendarLabelsFitSideBySide() {
        // "Data początkowa" took two lines of its field and "Data końcowa" one, so the fields differed in size.
        for ((language, text) in texts) {
            for (name in listOf("chart_from", "chart_to")) assertTrue("$language ${text[name]}", text.getValue(name).length in 1..8)
        }
    }
}
