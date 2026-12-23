package pl.btcalert

import java.io.InputStream
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Candle lengths of Binance used by the chart, from the shortest; [code] – as in the request. */
enum class ChartInterval(val code: String, minutes: Long) {
    M5("5m", 5), M15("15m", 15), M30("30m", 30),
    H1("1h", 60), H2("2h", 120), H4("4h", 240), H6("6h", 360), H12("12h", 720),
    D1("1d", 1_440), D3("3d", 4_320), W1("1w", 10_080);

    val millis: Long = minutes * 60_000L
}

/** Period buttons, in the order on screen: the newest [limit] candles. [days] – how long it is; null – everything. */
enum class ChartPeriod(val interval: ChartInterval, val limit: Int, val days: Int?) {
    DAY(ChartInterval.M5, 288, 1),
    WEEK(ChartInterval.M30, 336, 7),
    MONTH(ChartInterval.H2, 360, 30),
    QUARTER(ChartInterval.H6, 360, 90),
    YEAR(ChartInterval.D1, 365, 365),
    FIVE_YEARS(ChartInterval.D3, 609, 1_826),
    ALL(ChartInterval.W1, 1_000, null),
}

/** What the chart covers: a period up to now (a button) or whole days picked in the calendar. */
sealed interface ChartRange {
    data class Last(val period: ChartPeriod) : ChartRange
    data class Days(val first: LocalDate, val last: LocalDate) : ChartRange

    /** Text for the saved state of the screen, e.g. "WEEK" or "2025-03-03/2025-05-17". */
    fun encode(): String = when (this) {
        is Last -> period.name
        is Days -> "$first/$last"
    }

    companion object {
        fun decode(text: String): ChartRange? {
            ChartPeriod.entries.firstOrNull { it.name == text }?.let { return Last(it) }
            val days = text.split('/').takeIf { it.size == 2 } ?: return null
            return try {
                Days(LocalDate.parse(days[0]), LocalDate.parse(days[1])).takeIf { it.first <= it.last }
            } catch (_: DateTimeException) {
                null
            }
        }
    }
}

/**
 * The days last picked in the calendar. [shown] – they were on screen when the chart was left, at [leftAt]; otherwise a
 * period from a button was, and only the calendar still has them.
 */
data class PickedDays(val days: ChartRange.Days, val shown: Boolean, val leftAt: Long) {
    /**
     * They stay for an hour after the chart was left (since 1.2.10). Not for good, like the last button: the price above
     * the chart is the one at the end of these days, so on another day it could pass for the current one. A time still
     * to come means that the phone's clock has been set back.
     */
    fun keptAt(now: Long): Boolean = now - leftAt in 0 until KEPT_MS

    /** The days on which to open a chart with prices since [first]; null – the last button instead. */
    fun toOpen(first: LocalDate): ChartRange.Days? = days.takeIf { shown && it.first >= first }

    private companion object {
        const val KEPT_MS = 60 * 60_000L
    }
}

/**
 * One point of the line: the [price] at the moment [time]. Since [since] (the candle's opening) the price
 * moved between [low] and [high]. CoinGecko has no candles: there all the prices and both times are the same.
 */
data class PricePoint(val time: Long, val price: Double, val low: Double, val high: Double, val since: Long)

/** Exchange rate in time: straight between two known rates, constant before the first and after the last one. */
class RateSeries(private val times: LongArray, private val rates: DoubleArray) {
    fun at(time: Long): Double {
        val found = times.binarySearch(time)
        if (found >= 0) return rates[found]
        val next = -found - 1
        if (next == 0) return rates.first()
        if (next == times.size) return rates.last()
        val part = (time - times[next - 1]).toDouble() / (times[next] - times[next - 1])
        return rates[next - 1] + (rates[next] - rates[next - 1]) * part
    }
}

/** Price axis: from [bottom] to [top], with grid [lines] at round amounts. */
data class PriceAxis(val bottom: Double, val top: Double, val lines: List<Double>)

/** Where a threshold line is: on the chart or beyond its top or bottom edge. */
enum class LinePlace { ON_CHART, ABOVE, BELOW }

data class ThresholdLine(val side: AlertSide, val price: Double, val place: LinePlace)

/**
 * A mark from the line at point [index] to [price]: within that candle the price got past the [side] threshold, which the
 * line does not show. [price] is the candle's lowest price (minimum) or its highest (maximum) – the finger shows it too.
 */
data class Touch(val index: Int, val price: Double, val side: AlertSide)

/** Where a threshold label goes: the left edge and top of its box (the text with its background), in pixels of the plot. */
data class LabelBox(val left: Float, val top: Float)

/** What the chart draws in each pixel column: from [top] to [bottom] (y grows down); top > bottom where nothing is. */
class Drawn(val top: FloatArray, val bottom: FloatArray) {
    /** How much of column [c] lies between [y0] and [y1]. */
    fun inBand(c: Int, y0: Float, y1: Float): Float {
        if (c < 0 || c >= top.size) return 0f
        val from = max(top[c], y0)
        val to = min(bottom[c], y1)
        return if (to > from) to - from else 0f
    }
}

/** Alerts as saved on the main screen – never the amounts typed in there without "Save". */
data class AlertSettings(val monitoring: Boolean, val currency: String, val min: Double?, val max: Double?)

/** What the labels of the time axis say: 14:00 · Dec 18 · Dec · 2026. */
enum class TickUnit { HOUR, DAY, MONTH, YEAR }

data class TimeTicks(val unit: TickUnit, val times: List<Long>)

/** Calculations behind the chart, without Android – covered by ChartMathTest, KlinesParseTest and EcbHistoryTest. */
object ChartMath {

    /** Most candles in one Binance answer. */
    const val MAX_CANDLES = 1_000
    private const val DAY_MS = 86_400_000L

    // --- Reading the answers ---

    /**
     * Candles from Binance: `[[opened, "open", "high", "low", "close", "volume", closed, …], …]`.
     * A point is the end of its candle, because the closing price belongs to that moment; the last candle is
     * usually still open, so its point is [now] with the current price.
     * @throws IllegalArgumentException when it is not a list of candles (e.g. an error message or a cut-off answer).
     */
    fun parseKlines(body: String, now: Long): List<PricePoint> {
        val rows = numberRows(body)
        return rows.mapIndexed { i, row ->
            require(row.size > 6) { "Not a candle: $row" }
            val opened = row[0].toLong()
            val end = row[6].toLong() + 1
            PricePoint(
                // The phone's clock may be behind: the line must not go back, so not before the candle opened.
                time = if (i < rows.lastIndex) end else end.coerceAtMost(max(now, opened)),
                price = price(row[4]), low = price(row[3]), high = price(row[2]), since = opened,
            )
        }
    }

    /** Points from CoinGecko: `{"prices":[[time, price], …],"market_caps":…}`. Errors as in [parseKlines]. */
    fun parseCoinGecko(body: String): List<PricePoint> {
        val start = Regex("\"prices\"\\s*:\\s*\\[").find(body)?.range?.last
        requireNotNull(start) { "Not a price history: ${body.take(60)}" }
        val end = if (body.substring(start + 1).trimStart().startsWith("]")) body.indexOf(']', start) + 1 else body.indexOf("]]", start) + 2
        require(end > start + 1) { "The price history is cut off" }
        return numberRows(body.substring(start, end)).map { row ->
            require(row.size == 2) { "Not a point: $row" }
            val price = price(row[1])
            val time = row[0].toDouble().toLong()
            PricePoint(time, price, price, price, time)
        }
    }

    /**
     * Rates of the dollar and of [currency] since the day [since] from the ECB history file: a zipped table
     * `Date,USD,JPY,…` with a row for every day since 1999, the newest first. Thanks to that order only its beginning
     * is needed: of 630 KB, 3 KB for a week, 24 KB for a year and 220 KB since 2017.
     * @throws IllegalArgumentException when it is not that file.
     */
    fun readEcbHistory(zip: InputStream, currency: String, since: LocalDate): List<FxRates.DayRate> = ZipInputStream(zip).use { file ->
        requireNotNull(file.nextEntry) { "Not a zip file" }
        val lines = file.bufferedReader().lineSequence().filter { it.isNotBlank() }.map { it.split(',') }.iterator()
        require(lines.hasNext()) { "An empty file" }
        val header = lines.next()
        val columns = setOf("USD", currency.uppercase(Locale.ROOT)).minus("EUR").associateWith { header.indexOf(it) }
        require(columns.values.all { it > 0 }) { "Not the ECB history: ${header.take(5)}" }
        val rates = mutableListOf<FxRates.DayRate>()
        var previous: String? = null
        for (row in lines) {
            val day = row[0]
            // In another order the reading would end too early, without any error.
            require(DAY.matches(day) && (previous == null || day < previous)) { "Not the ECB history: $day after $previous" }
            if (day < since.toString()) break
            for ((code, column) in columns) {
                // "N/A" – the ECB did not quote that currency then.
                row.getOrNull(column)?.toDoubleOrNull()?.takeIf { it > 0 }?.let { rates += FxRates.DayRate(code, day, it) }
            }
            previous = day
        }
        rates
    }

    private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

    /** `[[1,"2.5"],[3,"4"]]` as texts. Android's org.json does not work in unit tests, and nothing more is needed here. */
    private fun numberRows(text: String): List<List<String>> {
        fun inside(s: String): String {
            require(s.length >= 2 && s.first() == '[' && s.last() == ']') { "Not a price history: ${text.trim().take(60)}" }
            return s.substring(1, s.length - 1).trim()
        }
        val rows = inside(text.trim())
        if (rows.isEmpty()) return emptyList()
        return inside(rows).split(ROW_END).map { row -> row.split(',').map { it.trim().removeSurrounding("\"") } }
    }

    private val ROW_END = Regex("]\\s*,\\s*\\[")

    /** @throws IllegalArgumentException also for a text that is not a number ([NumberFormatException]). */
    private fun price(text: String): Double =
        text.toDouble().also { require(it.isFinite() && it > 0) { "Not a price: $text" } }

    // --- Exchange rates ---

    /** ECB rates are set around 14:10 Frankfurt time (and published around 16:00). */
    private val RATE_TIME = LocalTime.of(14, 10)
    internal val FRANKFURT: ZoneId = ZoneId.of("Europe/Berlin")

    /** The longest break of the ECB, at Easter or Christmas, is 5 days. A longer hole – the answer is incomplete. */
    private const val MAX_HOLE_MS = 7 * DAY_MS

    /**
     * How much 1 USD was worth in [currency] at any moment between [from] and [to]: the rates of working days
     * from [history], each at the time it was set, and straight lines between them. A rate held for a whole day
     * would make the chart jump at midnight by up to 0.6% – a move that BTC never made.
     * @throws IllegalArgumentException when rates are missing: the chart would show wrong prices there.
     */
    fun usdRates(history: List<FxRates.DayRate>, currency: String, from: Long, to: Long): RateSeries {
        val code = currency.uppercase(Locale.ROOT)
        val perEur = history.filter { it.code == code }.associate { it.day to it.perEur }
        val days = history.filter { it.code == "USD" && (code == "EUR" || it.day in perEur) }.sortedBy { it.day }.distinctBy { it.day }
        require(days.isNotEmpty()) { "No ECB rates for $code" }
        val times = LongArray(days.size) {
            LocalDate.parse(days[it].day).atTime(RATE_TIME).atZone(FRANKFURT).toInstant().toEpochMilli()
        }
        require(times.first() - from <= MAX_HOLE_MS && to - times.last() <= MAX_HOLE_MS) { "ECB rates do not cover the period" }
        for (i in 1 until times.size) {
            val inPeriod = times[i] > from && times[i - 1] < to
            require(!inPeriod || times[i] - times[i - 1] <= MAX_HOLE_MS) { "No ECB rates between ${days[i - 1].day} and ${days[i].day}" }
        }
        return RateSeries(times, DoubleArray(days.size) { (perEur[days[it].day] ?: 1.0) / days[it].perEur })
    }

    /** Points in another currency, each at the rate of its moment. */
    fun convert(points: List<PricePoint>, rates: RateSeries): List<PricePoint> = points.map {
        val rate = rates.at(it.time)
        it.copy(price = it.price * rate, low = it.low * rate, high = it.high * rate)
    }

    // --- Price axis ---

    /** A calmer period than this share of the price does not fill the chart – a quiet day must not look like a crash. */
    private const val MIN_SPAN = 0.02
    private const val MARGIN = 0.05
    private const val MAX_LINES = 5

    fun priceAxis(prices: List<Double>): PriceAxis {
        val low = prices.min()
        val high = prices.max()
        val span = max(high - low, prices.average() * MIN_SPAN)
        val margin = (span - (high - low)) / 2 + span * MARGIN
        val bottom = (low - margin).coerceAtLeast(0.0)
        val top = high + margin
        return PriceAxis(bottom, top, roundLines(bottom, top))
    }

    /**
     * Prices the axis has to cover: those of the line and the ends of the [touches] – but these at most a quarter of
     * the line's span beyond it, so that a single wrong trade (BTC/ARS at 299 299 299 on 7.07.2025, twice the price)
     * does not flatten the line. A mark that goes further ends at the edge of the chart.
     */
    fun axisPrices(points: List<PricePoint>, touches: List<Touch>): List<Double> {
        val prices = points.map { it.price }
        if (touches.isEmpty()) return prices
        val lowest = prices.min()
        val highest = prices.max()
        val more = (highest - lowest) / 4
        return prices + touches.map { it.price.coerceIn(lowest - more, highest + more) }
    }

    /** 3–5 lines at multiples of 1, 2, 2.5 or 5 × 10ⁿ: the smallest step with no more than 5 of them. */
    private fun roundLines(bottom: Double, top: Double): List<Double> {
        var unit = 10.0.pow(floor(log10(top - bottom)) - 1)
        while (true) {
            for (m in doubleArrayOf(1.0, 2.0, 2.5, 5.0)) {
                val step = m * unit
                val first = ceil(bottom / step).toLong()
                val last = floor(top / step).toLong()
                if (last - first < MAX_LINES) return (first..last).map { it * step }
            }
            unit *= 10
        }
    }

    // --- Alert thresholds ---

    /**
     * Lines of the saved alert thresholds – only on a chart in the saved currency: a threshold in PLN is not
     * a level line in EUR, because the exchange rate changes. None while monitoring is off: a line must not
     * show an alert that does not work (the price card follows the same rule, [AlertLogic.cardZone]).
     */
    fun thresholdLines(alerts: AlertSettings, chartCurrency: String, axis: PriceAxis): List<ThresholdLine> =
        thresholds(alerts, chartCurrency).map { (side, price) ->
            val place = if (price > axis.top) LinePlace.ABOVE else if (price < axis.bottom) LinePlace.BELOW else LinePlace.ON_CHART
            ThresholdLine(side, price, place)
        }

    /** The thresholds that have lines on a chart in [chartCurrency] – see [thresholdLines]. */
    private fun thresholds(alerts: AlertSettings, chartCurrency: String): List<Pair<AlertSide, Double>> {
        if (!alerts.monitoring || chartCurrency != alerts.currency) return emptyList()
        return listOf(AlertSide.LOW to alerts.min, AlertSide.HIGH to alerts.max).mapNotNull { (side, price) -> price?.let { side to it } }
    }

    /** At most one mark within this share of the chart's width, and none that close to where the line crosses the threshold. */
    private const val TOUCH_SPACING = 0.02

    /**
     * Where the price got to a threshold line although the line does not show it: the candle's lowest price reached
     * the minimum (or its highest the maximum), but the line across that candle stays on the other side at both ends.
     * On a long period a drop of a few days hides inside a week. The deepest first, and at most one mark within 2%
     * of the chart's width – also from where the line itself crosses the threshold, so that a price going back and
     * forth around it does not smudge the line. Only candles crossed by the line: not the first point, nor the first
     * after a gap in [parts]. CoinGecko has no candles, so it never gets a mark. Left to right.
     */
    fun touches(points: List<PricePoint>, parts: List<IntRange>, alerts: AlertSettings, chartCurrency: String): List<Touch> {
        if (points.size < 2) return emptyList()
        val near = (points.last().time - points.first().time) * TOUCH_SPACING
        val crossed = parts.flatMap { it.drop(1) } // points with the line coming from the one before
        return thresholds(alerts, chartCurrency).flatMap { (side, threshold) ->
            val low = side == AlertSide.LOW
            // As for an alert: exactly at the threshold counts.
            fun reached(price: Double) = if (low) price <= threshold else price >= threshold
            fun extreme(i: Int) = if (low) points[i].low else points[i].high
            val taken = crossed.filter { reached(points[it - 1].price) != reached(points[it].price) }.map { points[it].time }.toMutableList()
            crossed.filter { !reached(points[it - 1].price) && !reached(points[it].price) && reached(extreme(it)) }
                .sortedBy { if (low) extreme(it) else -extreme(it) }
                .filter { i -> taken.none { abs(it - points[i].time) < near }.also { free -> if (free) taken += points[i].time } }
                .map { Touch(it, extreme(it), side) }
        }.sortedBy { it.index }
    }

    /**
     * Positions in [touches] of the marks of the point [index] – what the finger shows besides the closing price
     * (since 1.2.5). The maximum's first: in the box under the finger it is above the minimum's, as on the chart.
     */
    fun touchesAt(touches: List<Touch>, index: Int): List<Int> =
        touches.indices.filter { touches[it].index == index }.sortedBy { touches[it].side != AlertSide.HIGH }

    // --- Threshold labels ---

    /**
     * What the chart draws, column by column of a plot [width] pixels wide: the parts of the line – [lines], each
     * x0, y0, x1, y1, … with x growing – with their stroke, [half] above and below; lone points ([dots]: x, y, …)
     * of [radius]; the marks ([rects]: left, top, right, bottom each).
     */
    fun drawn(width: Int, lines: List<FloatArray>, dots: FloatArray, radius: Float, rects: List<FloatArray>, half: Float): Drawn {
        val n = max(width, 0)
        val top = FloatArray(n) { Float.POSITIVE_INFINITY }
        val bottom = FloatArray(n) { Float.NEGATIVE_INFINITY }
        fun add(c: Int, from: Float, to: Float) {
            if (c < 0 || c >= n) return
            top[c] = min(top[c], from)
            bottom[c] = max(bottom[c], to)
        }
        for (xy in lines) for (k in 0 until xy.size / 2 - 1) {
            val x1 = xy[2 * k]
            val y1 = xy[2 * k + 1]
            val x2 = xy[2 * k + 2]
            val y2 = xy[2 * k + 3]
            if (x2 <= x1) {
                add(floor(x1).toInt(), min(y1, y2) - half, max(y1, y2) + half)
                continue
            }
            // The part of the segment within each column it crosses.
            for (c in max(floor(x1).toInt(), 0)..min(floor(x2).toInt(), n - 1)) {
                val ya = y1 + (y2 - y1) * (max(c.toFloat(), x1) - x1) / (x2 - x1)
                val yb = y1 + (y2 - y1) * (min(c + 1f, x2) - x1) / (x2 - x1)
                add(c, min(ya, yb) - half, max(ya, yb) + half)
            }
        }
        for (k in 0 until dots.size / 2) {
            val x = dots[2 * k]
            val y = dots[2 * k + 1]
            for (c in floor(x - radius).toInt()..floor(x + radius).toInt()) add(c, y - radius, y + radius)
        }
        for (r in rects) for (c in floor(r[0]).toInt() until ceil(r[2]).toInt()) add(c, r[1], r[3])
        return Drawn(top, bottom)
    }

    /**
     * Where the labels of [lines] go on a plot [width] × [height] pixels; [ys] – y of each line, [widths] and [heights] –
     * of each label's box. As always: at the left edge, "max" above its line and "min" below its own (on the other side
     * when there is no room), at the edge for a threshold beyond the axis, the second one next to the first where they
     * would meet. But a label that hides something [drawn] there – counting also [clear] around it, so that it does not
     * touch the line – goes along its line to where it hides the least (ties: the leftmost), or to the other side of its
     * line ([pad] from it) when that hides less and does not reach the other threshold. Never over the other label: at
     * least [gap] apart. Without any room (a plot narrower than the label) – as always.
     */
    fun labelBoxes(
        lines: List<ThresholdLine>, ys: List<Float>, widths: List<Float>, heights: List<Float>,
        width: Float, height: Float, drawn: Drawn, pad: Float, gap: Float, clear: Float,
    ): List<LabelBox> {
        val taken = mutableListOf<FloatArray>() // left, top, right, bottom of the boxes placed
        return lines.indices.map { i ->
            val line = lines[i]
            val w = widths[i]
            val h = heights[i]
            val above = ys[i] - pad - h
            val below = ys[i] + pad
            val usual = when (line.place) {
                LinePlace.ABOVE -> 0f
                LinePlace.BELOW -> height - h
                LinePlace.ON_CHART ->
                    if (line.side == AlertSide.HIGH) (if (above >= 0) above else below)
                    else (if (below + h <= height) below else above)
            }
            val other = lines.indices.firstOrNull { lines[it].side != line.side && lines[it].place == LinePlace.ON_CHART }?.let { ys[it] }
            val otherSide = when {
                line.place != LinePlace.ON_CHART -> null
                line.side == AlertSide.HIGH && usual == above -> below.takeIf { it + h <= height && (other == null || it + h <= other - pad) }
                line.side == AlertSide.LOW && usual == below -> above.takeIf { it >= 0 && (other == null || it >= other + pad) }
                else -> null
            }
            var box: LabelBox? = null
            var least = Float.MAX_VALUE
            for (top in listOfNotNull(usual, otherSide)) {
                val (left, hidden) = leastHidden(drawn, w, top, h, width - w, taken, gap, clear) ?: continue
                if (hidden < least - 1e-3f) {
                    least = hidden
                    box = LabelBox(left, top)
                }
            }
            val placed = box ?: LabelBox(taken.lastOrNull()?.takeIf { it[1] < usual + h && usual < it[3] }?.let { it[2] + gap } ?: 0f, usual)
            taken += floatArrayOf(placed.left, placed.top, placed.left + w, placed.top + h)
            placed
        }
    }

    /**
     * The left edge, in whole pixels from 0 to [maxLeft], of a box [w] wide from [top] to [top] + [h] that hides the least
     * of [drawn], with [clear] around it; ties – the leftmost. Not within [gap] of the boxes [taken]. With what it hides;
     * null when there is no such place.
     */
    private fun leastHidden(drawn: Drawn, w: Float, top: Float, h: Float, maxLeft: Float, taken: List<FloatArray>, gap: Float, clear: Float): Pair<Float, Float>? {
        val n = drawn.top.size
        val sum = DoubleArray(n + 1) // what the box would hide, summed column by column
        for (c in 0 until n) sum[c + 1] = sum[c] + drawn.inBand(c, top - clear, top + h + clear)
        var best = -1
        var least = Double.MAX_VALUE
        for (left in 0..floor(maxLeft).toInt()) {
            val right = left + w
            if (taken.any { it[1] < top + h && top < it[3] && left < it[2] + gap && it[0] < right + gap }) continue
            val from = min(max(floor(left - clear).toInt(), 0), n)
            val to = min(ceil(right + clear).toInt(), n)
            val hidden = if (to > from) sum[to] - sum[from] else 0.0
            if (hidden < least - 1e-3) {
                least = hidden
                best = left
            }
        }
        return if (best < 0) null else best.toFloat() to least.toFloat()
    }

    /** Whether to explain under the chart why there are no threshold lines: the alerts are in another currency. */
    fun alertsInOtherCurrency(alerts: AlertSettings, chartCurrency: String): Boolean =
        alerts.monitoring && chartCurrency != alerts.currency && (alerts.min != null || alerts.max != null)

    // --- Time axis ---

    private const val MAX_TICKS = 5

    /** Up to 5 moments for the labels under the chart: full hours, days, months or years in the phone's time zone. */
    fun timeTicks(from: Long, to: Long, zone: ZoneId): TimeTicks {
        val first = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
        val last = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
        fun dates(start: LocalDate, next: (LocalDate) -> LocalDate) = generateSequence(start, next).takeWhile { it <= last }
        fun Sequence<LocalDate>.midnights() = map { it.atStartOfDay(zone) }
        fun hours(step: Int) = dates(first) { it.plusDays(1) }.flatMap { date ->
            // An hour skipped when the clocks go forward would come back as another one – leave it out.
            (0 until 24 step step).asSequence().map { date.atTime(it, 0) to date.atTime(it, 0).atZone(zone) }
                .filter { (wanted, time) -> time.toLocalDateTime() == wanted }.map { (_, time) -> time }
        }
        fun days(step: Int) = dates(first) { it.plusDays(1) }.filter { it.toEpochDay() % step == 0L }.midnights()
        fun months(step: Int) = dates(first.withDayOfMonth(1)) { it.plusMonths(1) }.filter { (it.monthValue - 1) % step == 0 }.midnights()
        fun years(step: Int) = dates(first.withDayOfYear(1)) { it.plusYears(1) }.filter { it.year % step == 0 }.midnights()

        val length = to - from
        val (unit, candidates) = when {
            length <= 2 * DAY_MS -> TickUnit.HOUR to listOf(1, 2, 3, 4, 6, 8, 12).map { hours(it) }
            length <= 70 * DAY_MS -> TickUnit.DAY to listOf(1, 2, 3, 5, 7, 10, 14).map { days(it) }
            length <= 183 * DAY_MS -> TickUnit.DAY to listOf(1, 2, 3).map { months(it) }
            length <= 731 * DAY_MS -> TickUnit.MONTH to listOf(1, 2, 3, 6).map { months(it) }
            else -> TickUnit.YEAR to listOf(1, 2, 5, 10).map { years(it) }
        }
        val fitting = candidates.map { ticks ->
            ticks.map { it.toInstant().toEpochMilli() }.filter { it in from..to }.take(MAX_TICKS + 1).toList()
        }
        return TimeTicks(unit, fitting.firstOrNull { it.size <= MAX_TICKS } ?: fitting.last().take(MAX_TICKS))
    }

    // --- Periods ---

    /** The shortest candles that cover the period with at most [MAX_CANDLES] of them. */
    fun pickInterval(from: Long, to: Long): ChartInterval =
        ChartInterval.entries.firstOrNull { (to - from) / it.millis < MAX_CANDLES } ?: ChartInterval.W1

    /**
     * Distance between points from CoinGecko, which chooses it itself: every hour up to 90 days, every day beyond.
     * Read from the points, not assumed – with a wrong one [segments] would cut the line into single points.
     */
    fun stepOf(points: List<PricePoint>): ChartInterval {
        val step = if (points.size < 2) 0 else (points.last().time - points.first().time) / (points.size - 1)
        return ChartInterval.entries.lastOrNull { it.millis <= step * 3 / 2 } ?: ChartInterval.M5
    }

    // --- Line ---

    /**
     * Parts of the line drawn without a break. Where candles are missing for more than 3 intervals
     * (Binance was down, e.g. for 34 hours in February 2018), there is a gap, not a made-up straight line.
     */
    fun segments(points: List<PricePoint>, interval: Long): List<IntRange> {
        val parts = mutableListOf<IntRange>()
        var start = 0
        for (i in 1..points.size) {
            if (i < points.size && points[i].time - points[i - 1].time <= 3 * interval) continue
            if (start < i) parts += start until i
            start = i
        }
        return parts
    }

    /** Index of the point nearest to [time]. */
    fun nearest(points: List<PricePoint>, time: Long): Int {
        val found = points.binarySearch { it.time.compareTo(time) }
        if (found >= 0) return found
        val next = -found - 1
        if (next == 0) return 0
        if (next == points.size) return points.lastIndex
        return if (time - points[next - 1].time <= points[next].time - time) next - 1 else next
    }
}
