package pl.btcalert

import android.icu.text.CompactDecimalFormat
import android.icu.text.DateIntervalFormat
import android.icu.text.MeasureFormat
import android.icu.util.DateInterval
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.TimeZone
import android.text.format.DateFormat
import android.util.Log
import java.text.FieldPosition
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Amounts, dates and times on the chart in the app language, in the phone's time zone. The patterns come from
 * Android ("18 gru", "Dec 18", "12月18日"), like in [formatTime] – fixed ones would be wrong in some language.
 */
class ChartFormat(val locale: Locale, private val now: Long = System.currentTimeMillis()) {

    // --- Amounts ---

    /**
     * Labels of the price axis: short ones ("196K", "82,5 mln", "19.6万") when they leave clearly more room for
     * the chart, otherwise full numbers – "45 000" is easier to read than "45 tys.", which is no shorter.
     * [width] – how wide a label is on screen.
     */
    fun axisAmounts(prices: List<Double>, width: (String) -> Int): List<String> {
        val full = prices.map(::amount)
        val short = safely({ full }) {
            val format = CompactDecimalFormat.getInstance(locale, CompactDecimalFormat.CompactStyle.SHORT)
            format.maximumSignificantDigits = 6 // all that the amount has: "47.5K", not "48K"
            prices.map { format.format(it) }
        }
        return if (short.maxOf(width) < full.maxOf(width) * 0.8) short else full
    }

    /** Without the currency and unneeded zeros: "80 000", "47 256,5". */
    fun amount(price: Double): String =
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }.format(price)

    /** Change of the price in whole units and in percent, with the sign: "+2 883 USD" and "+6,5%". */
    fun change(from: Double, to: Double, currency: String): Pair<String, String> {
        val amount = (to - from).roundToLong()
        val percent = (to / from - 1) * 100
        val digits = if (abs(percent) < 100) 1 else 0
        // Rounded first, so that a tiny fall does not become "-0,0%".
        val rounded = (percent * 10).roundToLong() / 1_000.0
        val format = NumberFormat.getPercentInstance(locale).apply {
            minimumFractionDigits = digits
            maximumFractionDigits = digits
        }
        fun signed(value: Number, text: String) = if (value.toDouble() > 0) "+$text" else text
        return signed(amount, formatPrice(amount.toDouble(), currency, locale, wholeUnits = true)) to signed(rounded, format.format(rounded))
    }

    // --- Dates ---

    fun tick(time: Long, unit: TickUnit): String = when (unit) {
        TickUnit.HOUR -> date("jm", time)
        TickUnit.DAY -> date("MMMd", time)
        // "Dec", "Jan 2026", "Feb"…
        TickUnit.MONTH -> date(if (Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).monthValue == 1) "yMMM" else "MMM", time)
        TickUnit.YEAR -> date("y", time)
    }

    /** When the price under the finger was; candles of a few days need no hour. */
    fun moment(time: Long, interval: ChartInterval): String = when {
        interval >= ChartInterval.D3 -> date("yMMMd", time)
        showYear(time, now) -> date("yMMMdjm", time)
        else -> date("MMMdjm", time)
    }

    /**
     * When the lowest or highest price was. All that is known is the candle: for the shortest ones the time it
     * began ("18 gru, 14:35"), for others its day or days ("14 lut", "14–16 lut").
     */
    fun candle(candle: PricePoint, interval: ChartInterval): String {
        if (interval < ChartInterval.H1) return moment(candle.since, interval)
        return days("MMMd", candle.since, max(candle.since, candle.time - 1), zoneOf(interval))
    }

    /** Days picked in the calendar, e.g. "3.03–17.05.2025". */
    fun range(days: ChartRange.Days): String {
        val zone = ZoneId.systemDefault()
        return days("yMd", days.first.atStartOfDay(zone).toInstant().toEpochMilli(), days.last.atStartOfDay(zone).toInstant().toEpochMilli(), zone)
    }

    /** Day when a candle began, with the year: "19 cze 2023". */
    fun day(time: Long, interval: ChartInterval): String = days("yMMMd", time, time, zoneOf(interval))

    /** Candles of a day or longer are whole days in UTC. */
    private fun zoneOf(interval: ChartInterval): ZoneId = if (interval >= ChartInterval.D1) ZoneOffset.UTC else ZoneId.systemDefault()

    private fun date(skeleton: String, time: Long): String =
        SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(time))

    /** One date or an interval; the year is added to [skeleton] unless it is the current one. */
    private fun days(skeleton: String, from: Long, to: Long, zone: ZoneId): String = safely({ date("yMMMd", from) }) {
        val year = if ('y' !in skeleton && (showYear(from, now) || showYear(to, now))) "y" else ""
        val format = DateIntervalFormat.getInstance(year + skeleton, locale)
        format.timeZone = TimeZone.getTimeZone(if (zone == ZoneOffset.UTC) "UTC" else zone.id)
        format.format(DateInterval(from, to), StringBuffer(), FieldPosition(0)).toString()
    }

    /** Length of a candle: "30 min", "2 godz.", "1 dzień", "1 wk". */
    fun interval(interval: ChartInterval): String = safely({ interval.code }) {
        val minutes = interval.millis / 60_000
        val measure = when {
            interval == ChartInterval.W1 -> Measure(1, MeasureUnit.WEEK)
            minutes >= 1_440 -> Measure(minutes / 1_440, MeasureUnit.DAY)
            minutes >= 60 -> Measure(minutes / 60, MeasureUnit.HOUR)
            else -> Measure(minutes, MeasureUnit.MINUTE)
        }
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).formatMeasures(measure)
    }

    /**
     * The app uses these ICU formats only here. If one of them failed on some phone, the app would close together
     * with the price monitoring – for the sake of a label. Then better a plainer text.
     */
    private inline fun <T> safely(otherwise: () -> T, format: () -> T): T = try {
        format()
    } catch (e: RuntimeException) {
        Log.w("Chart", "A label could not be formatted", e)
        otherwise()
    }
}
