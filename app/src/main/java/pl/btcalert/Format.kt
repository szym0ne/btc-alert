package pl.btcalert

import android.content.Context
import android.text.format.DateUtils
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

/** Język, w którym aplikacja aktualnie wyświetla teksty (uwzględnia wybór w aplikacji). */
fun Context.appLocale(): Locale = resources.configuration.locales.get(0)

fun formatPrice(value: Double, currency: String, locale: Locale): String {
    val nf = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return "${nf.format(value)} ${currency.uppercase(Locale.ROOT)}"
}

fun formatRate(value: Double, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 4
        maximumFractionDigits = 4
    }.format(value)

/** Dziś: sama godzina; inny dzień: data i godzina. */
fun formatTime(millis: Long, locale: Locale, withSeconds: Boolean = true): String {
    val format = if (DateUtils.isToday(millis)) {
        DateFormat.getTimeInstance(if (withSeconds) DateFormat.MEDIUM else DateFormat.SHORT, locale)
    } else {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
    }
    return format.format(Date(millis))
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
