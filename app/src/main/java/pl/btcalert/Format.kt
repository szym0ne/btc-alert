package pl.btcalert

import android.content.Context
import android.text.format.DateUtils
import java.math.RoundingMode
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Język do formatowania liczb i dat: ten, w którym aplikacja wyświetla teksty (uwzględnia wybór
 * w aplikacji), a jeśli wybrano go bez regionu – z regionem telefonu (patrz [formatLocale]).
 */
fun Context.appLocale(): Locale {
    val app = resources.configuration.locales.get(0)
    if (app.country.isNotEmpty()) return app // „Systemowy”, pt-BR, zh-CN – region już jest
    val system = AppLanguage.systemLocales(this)
    return formatLocale(app, List(system.size()) { system.get(it) })
}

/**
 * Język wybrany w aplikacji bez regionu (np. „es”) dostaje region z ustawień telefonu,
 * jeśli jest tam ten sam język: Español w Meksyku to 1,234,567.89, a nie hiszpańskie 1.234.567,89.
 * Gdy telefon nie ma tego języka, zostaje wzorcowy zapis języka (np. English → 1,234,567.89).
 */
fun formatLocale(app: Locale, system: List<Locale>): Locale {
    if (app.country.isNotEmpty()) return app
    val region = system.firstOrNull { it.language == app.language && it.country.isNotEmpty() }?.country ?: return app
    return runCatching { Locale.Builder().setLanguage(app.language).setRegion(region).build() }.getOrDefault(app)
}

/**
 * Cena z kodem waluty, np. „385 412,35 PLN”, „9 649 799 JPY” (jen nie ma części dziesiętnej).
 * [wholeUnits] – w powiadomieniach: bez części dziesiętnej, zaokrąglone matematycznie
 * (,50 w górę), np. „385 412 PLN”.
 */
fun formatPrice(value: Double, currency: String, locale: Locale, wholeUnits: Boolean = false): String {
    val digits = if (wholeUnits) 0 else Currencies.of(currency)?.fractionDigits ?: 2
    val nf = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
        if (wholeUnits) roundingMode = RoundingMode.HALF_UP
    }
    return "${nf.format(value)} ${currency.uppercase(Locale.ROOT)}"
}

fun formatRate(value: Double, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 4
        maximumFractionDigits = 4
    }.format(value)

/**
 * Dziś: sama godzina. Inny dzień: data i godzina, a rok tylko wtedy, gdy data jest w innym roku
 * niż dzisiejsza ([showYear]), np. „2.12, 12:14”, ale pod koniec 2026 „2.01.2027, 12:14”.
 * Kolejność i separatory według języka (np. po angielsku „12/2, 12:14 PM”).
 */
fun formatTime(millis: Long, locale: Locale, withSeconds: Boolean = true): String {
    val format = if (DateUtils.isToday(millis)) {
        DateFormat.getTimeInstance(if (withSeconds) DateFormat.MEDIUM else DateFormat.SHORT, locale)
    } else {
        val skeleton = if (showYear(millis, System.currentTimeMillis())) "yMdjm" else "Mdjm"
        SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }
    return format.format(Date(millis))
}

/** Czy pokazać rok: [millis] wypada w innym roku kalendarzowym niż [now] (strefa czasowa telefonu). */
fun showYear(millis: Long, now: Long): Boolean {
    val c = Calendar.getInstance()
    c.timeInMillis = now
    val thisYear = c.get(Calendar.YEAR)
    c.timeInMillis = millis
    return c.get(Calendar.YEAR) != thisYear
}

/**
 * Parsuje cenę wpisaną przez użytkownika, akceptując zapis polski i angielski:
 * "96412", "96 412,50", "96,412.50", "100,000", "96.412,5".
 */
fun parsePrice(input: String): Double? {
    var s = input.trim().filterNot { it == ' ' || it == ' ' || it == ' ' }
    if (s.isEmpty()) return null
    val lastComma = s.lastIndexOf(',')
    val lastDot = s.lastIndexOf('.')
    s = when {
        // Oba separatory: ostatni z nich jest dziesiętny, drugi to separator tysięcy.
        lastComma >= 0 && lastDot >= 0 ->
            if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
        lastComma >= 0 ->
            if (isGrouping(s, ',')) s.replace(",", "") else s.replace(',', '.')
        lastDot >= 0 ->
            if (isGrouping(s, '.')) s.replace(".", "") else s
        else -> s
    }
    return s.toDoubleOrNull()?.takeIf { it > 0 && !it.isInfinite() }
}

/** "100,000" albo "1.234.567" – separator tysięcy, a nie dziesiętny. */
private fun isGrouping(s: String, sep: Char): Boolean {
    if (s.count { it == sep } > 1) return true
    val before = s.substringBefore(sep)
    val after = s.substringAfter(sep)
    return after.length == 3 && after.all { it.isDigit() } && before.length in 1..3
}
