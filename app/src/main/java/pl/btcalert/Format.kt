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
 * Locale for numbers and dates: the one the app shows its texts in (including the choice
 * made in the app), and if it has no region – with the phone's region (see [formatLocale]).
 */
fun Context.appLocale(): Locale {
    val app = resources.configuration.locales.get(0)
    if (app.country.isNotEmpty()) return app // "System", pt-BR, zh-CN – already have a region
    val system = AppLanguage.systemLocales(this)
    return formatLocale(app, List(system.size()) { system.get(it) })
}

/**
 * A language chosen in the app without a region (e.g. "es") gets the region from the phone settings
 * if the same language is there: Español in Mexico is 1,234,567.89, not the Spanish 1.234.567,89.
 * If the phone does not have that language, its standard format stays (e.g. English → 1,234,567.89).
 */
fun formatLocale(app: Locale, system: List<Locale>): Locale {
    if (app.country.isNotEmpty()) return app
    val region = system.firstOrNull { it.language == app.language && it.country.isNotEmpty() }?.country ?: return app
    return runCatching { Locale.Builder().setLanguage(app.language).setRegion(region).build() }.getOrDefault(app)
}

/**
 * Price with the currency code, e.g. "385 412,35 PLN", "9 649 799 JPY" (the yen has no decimals).
 * [wholeUnits] – in notifications: without decimals, rounded half up
 * (.50 goes up), e.g. "385 412 PLN".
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
 * Today: just the time. Another day: date and time, with the year only if it differs from
 * the current one ([showYear]), e.g. "2.12, 12:14", but "2.01.2027, 12:14" at the end of 2026.
 * Order and separators follow the language (e.g. "12/2, 12:14 PM" in English).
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

/** Whether to show the year: [millis] is in a different calendar year than [now] (phone time zone). */
fun showYear(millis: Long, now: Long): Boolean {
    val c = Calendar.getInstance()
    c.timeInMillis = now
    val thisYear = c.get(Calendar.YEAR)
    c.timeInMillis = millis
    return c.get(Calendar.YEAR) != thisYear
}

/**
 * Parses a price entered by the user, accepting Polish and English notation:
 * "96412", "96 412,50", "96,412.50", "100,000", "96.412,5".
 */
fun parsePrice(input: String): Double? {
    var s = input.trim().filterNot { it == ' ' || it == ' ' || it == ' ' }
    if (s.isEmpty()) return null
    val lastComma = s.lastIndexOf(',')
    val lastDot = s.lastIndexOf('.')
    s = when {
        // Both separators: the last one is decimal, the other is the thousands separator.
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

/** "100,000" or "1.234.567" – a thousands separator, not a decimal one. */
private fun isGrouping(s: String, sep: Char): Boolean {
    if (s.count { it == sep } > 1) return true
    val before = s.substringBefore(sep)
    val after = s.substringAfter(sep)
    return after.length == 3 && after.all { it.isDigit() } && before.length in 1..3
}
