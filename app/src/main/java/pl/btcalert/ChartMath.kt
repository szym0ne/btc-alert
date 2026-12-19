package pl.btcalert

import java.io.InputStream
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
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
    fun thresholdLines(alerts: AlertSettings, chartCurrency: String, axis: PriceAxis): List<ThresholdLine> {
        if (!alerts.monitoring || chartCurrency != alerts.currency) return emptyList()
        return listOf(AlertSide.LOW to alerts.min, AlertSide.HIGH to alerts.max).mapNotNull { (side, price) ->
            price?.let {
                val place = if (it > axis.top) LinePlace.ABOVE else if (it < axis.bottom) LinePlace.BELOW else LinePlace.ON_CHART
                ThresholdLine(side, it, place)
            }
        }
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
