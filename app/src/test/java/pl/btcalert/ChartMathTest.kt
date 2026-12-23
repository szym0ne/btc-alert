package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.btcalert.ChartFixtures.NOW
import pl.btcalert.ChartFixtures.WARSAW
import pl.btcalert.ChartFixtures.at
import pl.btcalert.ChartFixtures.ecbRates
import pl.btcalert.ChartFixtures.text
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.random.Random

/** Calculations behind the chart: exchange rates over time, both axes, threshold lines, periods. */
class ChartMathTest {

    private val day = 86_400_000L
    private val rates = ChartMath.usdRates(ecbRates(), "pln", at("2025-12-20T00:00:00Z"), NOW)
    private val year = ChartMath.parseKlines(text(ChartFixtures.YEAR_USD), NOW)

    // --- ECB rate at a given moment ---

    @Test
    fun rateOfTheDayBelongsToTenPastTwoInFrankfurt() {
        // PLN per EUR ÷ USD per EUR, e.g. 17.12.2026: 4.4565 ÷ 1.0711.
        assertEquals(4.4565 / 1.0711, rates.at(at("2026-12-17T13:10:00Z")), 1e-12) // winter time: UTC+1
        assertEquals(4.2538 / 1.1706, rates.at(at("2026-04-08T12:10:00Z")), 1e-12) // summer time: UTC+2
        // Halfway between two working days.
        val halfway = (4.4565 / 1.0711 + 4.4383 / 1.0704) / 2
        assertEquals(halfway, rates.at(at("2026-12-18T01:10:00Z")), 1e-12)
    }

    @Test
    fun weekendsAndHolidaysAreBridged() {
        // Friday 6.03.2026 → Monday 9.03: Sunday 2:10 is halfway.
        assertEquals((4.2875 / 1.1561 + 4.2785 / 1.1555) / 2, rates.at(at("2026-03-08T01:10:00Z")), 1e-12)
        // Easter: Thursday 2.04.2026 → Tuesday 7.04.
        assertEquals((4.2855 / 1.1525 + 4.2753 / 1.1557) / 2, rates.at(at("2026-04-05T00:10:00Z")), 1e-12)
    }

    @Test
    fun constantBeforeTheFirstAndAfterTheLastRate() {
        assertEquals(4.4383 / 1.0704, rates.at(NOW), 1e-12) // Saturday: Friday's rate, the same as on the price card
        assertEquals(4.4383 / 1.0704, rates.at(NOW + 3 * day), 1e-12)
        val first = ecbRates().filter { it.day == ecbRates().minOf { r -> r.day } }.associate { it.code to it.perEur }
        assertEquals(first.getValue("PLN") / first.getValue("USD"), rates.at(at("2024-12-30T00:00:00Z")), 1e-12)
    }

    @Test
    fun euroIsTheInverseOfTheDollarRate() {
        val eur = ChartMath.usdRates(ecbRates().filter { it.code == "USD" }, "eur", NOW - day, NOW)
        assertEquals(1 / 1.0704, eur.at(NOW), 1e-15)
    }

    @Test
    fun noJumpAtMidnight() {
        // A rate held for the whole day would jump by up to 0.6% at midnight – a move BTC never made.
        val start = at("2025-12-31T00:00:00Z")
        for (i in 0 until 350 * 288L) {
            val t = start + i * 300_000
            val change = abs(rates.at(t + 300_000) / rates.at(t) - 1)
            assertTrue("${Instant.ofEpochMilli(t)}: $change", change < 0.0001)
        }
    }

    @Test
    fun aHoleInTheRatesIsAnError() {
        val from = at("2026-01-10T00:00:00Z")
        fun without(first: String, last: String) = ecbRates().filter { it.day !in first..last }
        // The longest normal breaks – Easter and Christmas – are fine.
        ChartMath.usdRates(ecbRates(), "pln", at("2025-01-05T00:00:00Z"), NOW)
        for (broken in listOf(
            without("2026-05-01", "2026-05-31"), // a month is missing in the middle
            without("2026-12-01", "2026-12-31"), // …or at the end
            without("2025-01-01", "2026-02-01"), // …or at the beginning
            ecbRates().filter { it.code == "USD" || it.day < "2026-06" }, // one currency stops
            emptyList(),
        )) {
            assertThrows(IllegalArgumentException::class.java) { ChartMath.usdRates(broken, "pln", from, NOW) }
        }
        // A hole outside the period does not matter.
        ChartMath.usdRates(without("2025-03-01", "2025-06-30"), "pln", from, NOW)
    }

    @Test
    fun pricesInPlnMatchTheOnesWorkedOutByHand() {
        val pln = ChartMath.convert(year, rates)
        fun price(time: String) = pln.single { it.time == at(time) }.price
        // Closing price × rate interpolated between the two nearest ECB days; worked out with awk, not with this code.
        assertEquals(252_546.831375, price("2026-03-07T00:00:00Z"), 1e-5) // Friday
        assertEquals(249_610.787701, price("2026-04-05T00:00:00Z"), 1e-5) // Easter
        assertEquals(247_476.652126, price("2026-03-29T00:00:00Z"), 1e-5) // the clocks change that weekend
        assertEquals(315_345.925872, price("2025-12-28T00:00:00Z"), 1e-5) // Christmas
        assertEquals(195_942.569284, pln.last().price, 1e-5) // now
        // The same as the price card works it out: USD price ÷ USD per EUR × PLN per EUR.
        val card = FxRates.convert(47_256.14, "pln", FxRates.Rates(mapOf("USD" to 1.0704, "PLN" to 4.4383), "2026-12-18", 0))!!
        assertEquals(card, pln.last().price, 1e-9)
        // Lowest and highest come from the candles' lows and highs, at the rate of the same moment.
        val lowest = pln.minBy { it.low }
        val highest = pln.maxBy { it.high }
        assertEquals(167_368.392068, lowest.low, 1e-5)
        assertEquals(at("2026-12-05T00:00:00Z"), lowest.since)
        assertEquals(354_555.932340, highest.high, 1e-5)
        assertEquals(at("2026-01-14T00:00:00Z"), highest.since)
    }

    // --- Price axis ---

    @Test
    fun axisHasFivePercentOfMargin() {
        val axis = ChartMath.priceAxis(listOf(40_000.0, 60_000.0, 50_000.0))
        assertEquals(39_000.0, axis.bottom, 1e-9)
        assertEquals(61_000.0, axis.top, 1e-9)
        assertEquals(listOf(40_000.0, 45_000.0, 50_000.0, 55_000.0, 60_000.0), axis.lines)
    }

    @Test
    fun quietDayDoesNotLookLikeACrash() {
        // A move of 0.2%: the axis covers 2% of the price (+ margins), so the line takes a tenth of the height.
        val axis = ChartMath.priceAxis(listOf(99_900.0, 100_100.0))
        assertEquals(98_900.0, axis.bottom, 1e-6)
        assertEquals(101_100.0, axis.top, 1e-6)
        val flat = ChartMath.priceAxis(listOf(100_000.0, 100_000.0)) // no move at all
        assertTrue(flat.bottom < 99_000 && flat.top > 101_000)
    }

    @Test
    fun axisDoesNotGoBelowZero() {
        val axis = ChartMath.priceAxis(listOf(3_228.67, 123_482.0)) // the whole history in USD
        assertEquals(0.0, axis.bottom, 0.0)
        assertEquals(listOf(0.0, 50_000.0, 100_000.0), axis.lines)
    }

    @Test
    fun threeToFiveLinesAtRoundAmounts() {
        val random = Random(2026)
        repeat(20_000) {
            val low = 10.0.pow(random.nextDouble(0.0, 9.0)) // from 1 to a billion: every currency and then some
            val prices = listOf(low, low * (1 + random.nextDouble().pow(3) * 40))
            val axis = ChartMath.priceAxis(prices)
            val what = "$prices → $axis"
            assertTrue(what, axis.lines.size in 3..5)
            assertTrue(what, axis.lines.all { it in axis.bottom..axis.top })
            assertTrue(what, axis.bottom <= prices.min() && axis.top >= prices.max() && axis.bottom >= 0)
            val step = axis.lines[1] - axis.lines[0]
            val mantissa = step / 10.0.pow(floor(log10(step) + 1e-9))
            assertTrue(what, listOf(1.0, 2.0, 2.5, 5.0).any { abs(it - mantissa) < 1e-6 })
            assertTrue(what, axis.lines.zipWithNext().all { (a, b) -> abs(b - a - step) < step * 1e-6 })
            assertTrue(what, axis.lines.all { abs(it / step - Math.round(it / step)) < 1e-6 })
        }
    }

    // --- Alert thresholds ---

    private val axis = PriceAxis(bottom = 180_000.0, top = 220_000.0, lines = emptyList())

    private fun lines(chart: String = "pln", saved: String = "pln", monitoring: Boolean = true, min: Double? = 190_000.0, max: Double? = 210_000.0) =
        ChartMath.thresholdLines(AlertSettings(monitoring, saved, min, max), chart, axis)

    @Test
    fun thresholdsOnlyInTheSavedCurrency() {
        assertEquals(
            listOf(
                ThresholdLine(AlertSide.LOW, 190_000.0, LinePlace.ON_CHART),
                ThresholdLine(AlertSide.HIGH, 210_000.0, LinePlace.ON_CHART),
            ),
            lines(),
        )
        assertEquals(emptyList<ThresholdLine>(), lines(chart = "eur"))
        // A line must not show an alert that does not work.
        assertEquals(emptyList<ThresholdLine>(), lines(monitoring = false))
        assertEquals(emptyList<ThresholdLine>(), lines(min = null, max = null))
        assertEquals(listOf(AlertSide.HIGH), lines(min = null).map { it.side })
    }

    @Test
    fun noteAboutAlertsInAnotherCurrency() {
        fun note(chart: String, monitoring: Boolean = true, min: Double? = 1.0, max: Double? = null) =
            ChartMath.alertsInOtherCurrency(AlertSettings(monitoring, "pln", min, max), chart)
        assertTrue(note("eur"))
        assertFalse(note("pln"))
        assertFalse(note("eur", monitoring = false))
        assertFalse(note("eur", min = null))
    }

    @Test
    fun thresholdBeyondTheAxisGetsAnArrow() {
        assertEquals(
            listOf(LinePlace.BELOW, LinePlace.ABOVE),
            lines(min = 150_000.0, max = 250_000.0).map { it.place },
        )
        // The price fell far below both thresholds.
        assertEquals(listOf(LinePlace.ABOVE, LinePlace.ABOVE), lines(min = 230_000.0, max = 250_000.0).map { it.place })
        assertEquals(listOf(LinePlace.ON_CHART, LinePlace.ON_CHART), lines(min = 180_000.0, max = 220_000.0).map { it.place })
    }

    // --- Marks where the line hides a threshold ---

    private val hour = 3_600_000L

    /** A line of [closes] an hour apart. Each candle moves between two closes, unless [lows] or [highs] say it went further. */
    private fun line(closes: List<Double>, lows: Map<Int, Double> = emptyMap(), highs: Map<Int, Double> = emptyMap()) =
        closes.mapIndexed { i, close ->
            val open = closes.getOrElse(i - 1) { close }
            PricePoint((i + 1) * hour, close, lows[i] ?: minOf(open, close), highs[i] ?: maxOf(open, close), i * hour)
        }

    /** 201 points at 150 (min 100, max 200): the chart is 200 hours long, so 2% of its width is 4 hours. */
    private fun flat(closes: Map<Int, Double> = emptyMap(), lows: Map<Int, Double> = emptyMap(), highs: Map<Int, Double> = emptyMap()) =
        line(List(201) { closes[it] ?: 150.0 }, lows, highs)

    private fun touches(
        points: List<PricePoint>,
        min: Double? = 100.0,
        max: Double? = 200.0,
        monitoring: Boolean = true,
        chart: String = "usd",
        parts: List<IntRange> = listOf(points.indices),
    ) = ChartMath.touches(points, parts, AlertSettings(monitoring, "usd", min, max), chart)

    private val none = emptyList<Touch>()

    @Test
    fun markWhereACandleGotPastTheThresholdUnseen() {
        // The line stays at 150, but within one hour the price fell to 90, and within another it rose to 210.
        assertEquals(listOf(Touch(50, 90.0, AlertSide.LOW), Touch(120, 210.0, AlertSide.HIGH)), touches(flat(lows = mapOf(50 to 90.0), highs = mapOf(120 to 210.0))))
        // Exactly at the threshold counts, as for an alert; a cent short does not.
        assertEquals(listOf(Touch(50, 100.0, AlertSide.LOW)), touches(flat(lows = mapOf(50 to 100.0, 120 to 100.01))))
        assertEquals(listOf(Touch(120, 200.0, AlertSide.HIGH)), touches(flat(highs = mapOf(50 to 199.99, 120 to 200.0))))
    }

    @Test
    fun noMarkWhereTheLineShowsIt() {
        // The line itself gets to the threshold at the same point or at the one before.
        assertEquals(none, touches(flat(closes = mapOf(50 to 95.0), lows = mapOf(50 to 90.0))))
        assertEquals(none, touches(flat(closes = mapOf(49 to 100.0), lows = mapOf(50 to 90.0))))
        assertEquals(none, touches(flat(closes = mapOf(50 to 205.0), highs = mapOf(50 to 210.0))))
    }

    @Test
    fun oneMarkForOnePlace() {
        // Two hours apart, closer than 2% of the width: only the deeper one.
        assertEquals(listOf(Touch(52, 80.0, AlertSide.LOW)), touches(flat(lows = mapOf(50 to 90.0, 52 to 80.0))))
        assertEquals(listOf(Touch(50, 220.0, AlertSide.HIGH)), touches(flat(highs = mapOf(50 to 220.0, 52 to 210.0))))
        // Twenty hours apart: both.
        assertEquals(listOf(Touch(50, 90.0, AlertSide.LOW), Touch(70, 80.0, AlertSide.LOW)), touches(flat(lows = mapOf(50 to 90.0, 70 to 80.0))))
        // A mark at the minimum does not take the place of one at the maximum.
        assertEquals(listOf(Touch(50, 90.0, AlertSide.LOW), Touch(51, 210.0, AlertSide.HIGH)), touches(flat(lows = mapOf(50 to 90.0), highs = mapOf(51 to 210.0))))
    }

    @Test
    fun noMarkNextToWhereTheLineCrossesTheThreshold() {
        // The line is below the minimum from point 100 to 110: the price going back and forth around it must not smudge the line.
        val below = (100..110).associateWith { 95.0 }
        assertEquals(none, touches(flat(closes = below, lows = mapOf(98 to 90.0, 113 to 80.0))))
        assertEquals(listOf(Touch(80, 90.0, AlertSide.LOW)), touches(flat(closes = below, lows = mapOf(80 to 90.0))))
    }

    @Test
    fun noMarkWhereNoLineCrossesTheCandle() {
        // The first point's candle is before the chart; after a gap in the data the line starts anew.
        val points = flat(lows = mapOf(0 to 90.0, 100 to 80.0, 150 to 85.0))
        assertEquals(listOf(Touch(150, 85.0, AlertSide.LOW)), touches(points, parts = listOf(0..99, 100..200)))
        assertEquals(listOf(Touch(100, 80.0, AlertSide.LOW), Touch(150, 85.0, AlertSide.LOW)), touches(points))
    }

    @Test
    fun marksOnlyWithThresholdLines() {
        val points = flat(lows = mapOf(50 to 90.0), highs = mapOf(120 to 210.0))
        assertEquals(none, touches(points, chart = "eur"))
        assertEquals(none, touches(points, monitoring = false))
        assertEquals(none, touches(points, min = null, max = null))
        assertEquals(listOf(Touch(120, 210.0, AlertSide.HIGH)), touches(points, min = null))
    }

    @Test
    fun yearLineAndTheDropOfDecember() {
        // Expected marks worked out with a separate script, not with this code.
        val parts = ChartMath.segments(year, ChartInterval.D1.millis)
        fun marks(min: Double) = ChartMath.touches(year, parts, AlertSettings(true, "usd", min, null), "usd")
        // Min 45 000: the line itself goes below it on 5.12 and 15.12; on 4.12 the price fell to 42 000 within the day, right next to that.
        assertEquals(none, marks(45_000.0))
        // Min 42 000: the line never gets there. A mark at the lowest price of the year (5.12); 4.12, exactly at 42 000, is too close to it.
        assertEquals(listOf(Touch(350, 40_832.87, AlertSide.LOW)), marks(42_000.0))
    }

    @Test
    fun weeklyLineHidesTheDropOfDecember() {
        // BTC/ARS in weekly candles, like "All": the closes stay above 80 million, but in two weeks of December the price fell below.
        val ars = ChartMath.parseKlines(text(ChartFixtures.ALL_ARS), NOW)
        val parts = ChartMath.segments(ars, ChartInterval.W1.millis)
        val alerts = AlertSettings(true, "ars", 80_000_000.0, null)
        // The two drops are two weeks apart, less than 2% of three and a half years: one mark, at the deeper (week from 30.11).
        assertEquals(listOf(Touch(180, 72_960_939.0, AlertSide.LOW)), ChartMath.touches(ars, parts, alerts, "ars"))
    }

    @Test
    fun aWrongTradeDoesNotFlattenTheLine() {
        // On 7.07.2025 someone bought BTC for 299 299 299 ARS, twice the price at the time.
        val ars = ChartMath.parseKlines(text(ChartFixtures.ALL_ARS), NOW)
        val alerts = AlertSettings(true, "ars", null, 200_000_000.0)
        val touches = ChartMath.touches(ars, ChartMath.segments(ars, ChartInterval.W1.millis), alerts, "ars")
        assertEquals(listOf(Touch(107, 299_299_299.0, AlertSide.HIGH)), touches)
        // The axis grows by at most a quarter of the line's span: the mark ends at the top edge, past the threshold line.
        val axis = ChartMath.priceAxis(ChartMath.axisPrices(ars, touches))
        val closes = ars.map { it.price }
        assertTrue(axis.top < 299_299_299.0)
        assertTrue((closes.max() - closes.min()) / (axis.top - axis.bottom) > 0.7)
        assertEquals(LinePlace.ON_CHART, ChartMath.thresholdLines(alerts, "ars", axis).single().place)
    }

    @Test
    fun axisMakesRoomForMarks() {
        val ramp = List(201) { 120.0 + 0.25 * it } // from 120 to 170
        assertEquals(ramp, ChartMath.axisPrices(line(ramp), none))
        // A mark 10 below the line: the axis reaches it.
        val near = line(ramp, lows = mapOf(20 to 110.0))
        val nearMarks = touches(near, min = 115.0, max = null)
        assertEquals(listOf(Touch(20, 110.0, AlertSide.LOW)), nearMarks)
        assertEquals(ramp + 110.0, ChartMath.axisPrices(near, nearMarks))
        // Marks further away than a quarter of the line's span (50): the axis stops there.
        val far = line(ramp, lows = mapOf(20 to 60.0), highs = mapOf(150 to 240.0))
        val farMarks = touches(far, min = 115.0, max = 175.0)
        assertEquals(listOf(Touch(20, 60.0, AlertSide.LOW), Touch(150, 240.0, AlertSide.HIGH)), farMarks)
        assertEquals(ramp + listOf(107.5, 182.5), ChartMath.axisPrices(far, farMarks))
    }

    @Test
    fun fingerOnAMarkShowsHowFarThePriceGot() {
        // Since 1.2.5 the box under the finger shows the lowest or highest price of a candle with a mark, besides its close.
        val marks = listOf(Touch(5, 90.0, AlertSide.LOW), Touch(7, 80.0, AlertSide.LOW), Touch(7, 220.0, AlertSide.HIGH), Touch(9, 210.0, AlertSide.HIGH))
        assertEquals(listOf(0), ChartMath.touchesAt(marks, 5))
        assertEquals(listOf(3), ChartMath.touchesAt(marks, 9))
        assertEquals(listOf(2, 1), ChartMath.touchesAt(marks, 7)) // the maximum above the minimum, as on the chart
        assertEquals(emptyList<Int>(), ChartMath.touchesAt(marks, 6))
        assertEquals(emptyList<Int>(), ChartMath.touchesAt(none, 0))
        // One candle past both thresholds: the marks come minimum first, the box shows the maximum first.
        val both = touches(flat(lows = mapOf(50 to 90.0), highs = mapOf(50 to 210.0)))
        assertEquals(listOf(Touch(50, 90.0, AlertSide.LOW), Touch(50, 210.0, AlertSide.HIGH)), both)
        assertEquals(listOf(1, 0), ChartMath.touchesAt(both, 50))
        assertEquals(listOf(0), ChartMath.touchesAt(touches(flat(lows = mapOf(50 to 90.0)), max = null), 50))
    }

    // --- Time axis ---

    private fun ticks(from: String, to: String, zone: ZoneId = WARSAW) = ChartMath.timeTicks(at(from), at(to), zone)

    private fun local(ticks: TimeTicks, zone: ZoneId = WARSAW) =
        ticks.times.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().toString() }

    @Test
    fun hoursWithinADay() {
        val t = ticks("2026-12-18T12:00:00Z", "2026-12-19T11:54:58Z")
        assertEquals(TickUnit.HOUR, t.unit)
        assertEquals(listOf("2026-12-18T18:00", "2026-12-19T00:00", "2026-12-19T06:00", "2026-12-19T12:00"), local(t))
    }

    @Test
    fun daysWeeksMonthsAndYears() {
        val week = ticks("2026-12-12T12:30:00Z", "2026-12-19T11:54:58Z")
        assertEquals(TickUnit.DAY, week.unit)
        assertTrue(local(week).all { it.endsWith("T00:00") } && week.times.size in 3..5)

        val quarter = ticks("2026-09-20T18:00:00Z", "2026-12-19T11:54:58Z")
        assertEquals(TickUnit.DAY, quarter.unit)
        assertEquals(listOf("2026-10-01T00:00", "2026-11-01T00:00", "2026-12-01T00:00"), local(quarter))

        val year = ticks("2025-12-21T00:00:00Z", "2026-12-19T11:54:58Z")
        assertEquals(TickUnit.MONTH, year.unit)
        assertEquals(listOf("2026-01-01T00:00", "2026-04-01T00:00", "2026-07-01T00:00", "2026-10-01T00:00"), local(year))

        val fiveYears = ticks("2021-12-24T00:00:00Z", "2026-12-19T11:54:58Z")
        assertEquals(TickUnit.YEAR, fiveYears.unit)
        assertEquals((2022..2026).map { "$it-01-01T00:00" }, local(fiveYears))

        val all = ticks("2017-08-21T00:00:00Z", "2026-12-19T11:54:58Z")
        assertEquals(listOf(2018, 2020, 2022, 2024, 2026).map { "$it-01-01T00:00" }, local(all))
    }

    @Test
    fun ticksStayOnFullHoursWhenTheClocksChange() {
        // Europe, night of 28/29.03.2026: 2:00 does not exist; 24/25.10.2026: 2:00 happens twice.
        for ((from, to) in listOf(
            "2026-03-28T20:00:00Z" to "2026-03-29T20:00:00Z", "2026-10-24T20:00:00Z" to "2026-10-25T20:00:00Z",
            "2026-03-28T23:10:00Z" to "2026-03-29T05:00:00Z", "2026-10-24T22:10:00Z" to "2026-10-25T04:00:00Z",
        )) {
            val t = ticks(from, to)
            assertTrue(local(t).toString(), local(t).all { it.endsWith(":00") } && t.times.size in 2..5)
            assertEquals(t.times.distinct().sorted(), t.times)
        }
        // The chart of "today", opened at 5:00 that night: the missing hour is left out, not shown as the next one.
        val morning = local(ticks("2026-03-28T23:00:00Z", "2026-03-29T03:00:00Z")).map { it.substringAfter('T') }
        assertEquals(listOf("00:00", "01:00", "03:00", "04:00", "05:00"), morning)
    }

    @Test
    fun everyPeriodHasAFewLabels() {
        val random = Random(1219)
        val zones = listOf("Europe/Warsaw", "America/Sao_Paulo", "Asia/Kolkata", "Asia/Tokyo", "Pacific/Auckland", "America/St_Johns").map(ZoneId::of)
        repeat(5_000) {
            val to = at("2017-09-30T00:00:00Z") + (random.nextDouble() * 4_000 * day).toLong()
            val length = (10.0.pow(random.nextDouble(log10(0.3), log10(3_400.0))) * day).toLong()
            val zone = zones.random(random)
            val t = ChartMath.timeTicks(to - length, to, zone)
            val what = "${Instant.ofEpochMilli(to)} − ${length / 3_600_000} h, $zone: ${local(t, zone)}"
            assertTrue(what, t.times.size in 2..5)
            assertTrue(what, t.times.all { it in to - length..to })
            val starts = t.times.map { Instant.ofEpochMilli(it).atZone(zone) }
            when (t.unit) {
                TickUnit.HOUR -> assertTrue(what, starts.all { it.minute == 0 })
                TickUnit.DAY -> assertTrue(what, starts.all { it.toLocalDate().atStartOfDay(zone) == it })
                TickUnit.MONTH -> assertTrue(what, starts.all { it.dayOfMonth == 1 })
                TickUnit.YEAR -> assertTrue(what, starts.all { it.dayOfYear == 1 })
            }
        }
    }

    // --- Periods and candles ---

    @Test
    fun buttonsCoverTheWholePeriod() {
        for (p in ChartPeriod.entries) {
            val days = p.days ?: continue
            val covered = p.limit * p.interval.millis
            assertTrue(p.name, covered >= days * day && covered < days * day + p.interval.millis)
            assertTrue(p.name, p.limit <= 1_000)
        }
        assertEquals(1_000, ChartPeriod.ALL.limit) // Binance gives at most 1000; weekly candles reach that in 2036
    }

    @Test
    fun ownRangeNeverNeedsMoreThanAThousandCandles() {
        val random = Random(7)
        repeat(20_000) {
            val from = at("2017-08-17T00:00:00Z") + random.nextLong(3_400) * day
            val to = from + (1 + random.nextLong(3_410)) * day - 1
            val i = ChartMath.pickInterval(from, to)
            assertTrue((to - from) / i.millis + 1 <= 1_000)
            // …and the finest one that fits.
            ChartInterval.entries.getOrNull(i.ordinal - 1)?.let { finer -> assertTrue((to - from) / finer.millis + 1 > 1_000) }
        }
        assertEquals(ChartInterval.M5, ChartMath.pickInterval(0, day - 1))
        assertEquals(ChartInterval.H2, ChartMath.pickInterval(at("2025-03-02T23:00:00Z"), at("2025-05-17T21:59:59Z")))
    }

    @Test
    fun intervalCodesAreTheOnesOfBinance() {
        assertEquals(
            listOf("5m", "15m", "30m", "1h", "2h", "4h", "6h", "12h", "1d", "3d", "1w"),
            ChartInterval.entries.map { it.code },
        )
        val seconds = ChartInterval.entries.map { it.millis / 1_000 }
        assertEquals(listOf(300L, 900L, 1_800L, 3_600L, 7_200L, 14_400L, 21_600L, 43_200L, 86_400L, 259_200L, 604_800L), seconds)
    }

    @Test
    fun rangeSurvivesSavingAndRestoring() {
        val own = ChartRange.Days(LocalDate.of(2025, 3, 3), LocalDate.of(2025, 5, 17))
        val all = ChartPeriod.entries.map { ChartRange.Last(it) } + own
        for (r in all) assertEquals(r, ChartRange.decode(r.encode()))
        for (bad in listOf("", "x", "2025-03-03", "2025-05-17/2025-03-03", "2025-03-03/abc")) assertEquals(bad, null, ChartRange.decode(bad))
    }

    @Test
    fun pickedDaysStayForAnHourAfterTheChartWasLeft() {
        val left = 1_800_000_000_000L
        val days = ChartRange.Days(LocalDate.of(2023, 6, 21), LocalDate.of(2023, 7, 5))
        val picked = PickedDays(days, shown = true, leftAt = left)
        for (ms in listOf(0L, 1L, 1_800_000L, 3_599_999L)) assertTrue("$ms", picked.keptAt(left + ms))
        // Later the price at the end of these days could pass for the current one; "ahead" – the clock set back since.
        for (ms in listOf(3_600_000L, 86_400_000L, -1L, -86_400_000L)) assertFalse("$ms", picked.keptAt(left + ms))
        // The chart opens on them only if they were on screen and the currency had prices then (ARS since 21.06.2023).
        assertEquals(days, picked.toOpen(LocalDate.of(2017, 8, 17)))
        assertEquals(days, picked.toOpen(days.first))
        assertNull(picked.toOpen(days.first.plusDays(1)))
        assertNull(picked.copy(shown = false).toOpen(LocalDate.of(2017, 8, 17)))
    }

    // --- Line ---

    @Test
    fun missingCandlesAreNotBridged() {
        val points = ChartMath.parseKlines(text(ChartFixtures.GAP_2018), NOW)
        assertEquals(listOf(0..48, 49..124), ChartMath.segments(points, ChartInterval.M30.millis))
        assertEquals(listOf(0..364), ChartMath.segments(year, ChartInterval.D1.millis))
        // Up to 3 missing intervals the line goes on.
        fun at(vararg minutes: Int) = minutes.map { PricePoint(it * 60_000L, 1.0, 1.0, 1.0, it * 60_000L) }
        assertEquals(listOf(0..2), ChartMath.segments(at(0, 5, 20), ChartInterval.M5.millis))
        assertEquals(listOf(0..1, 2..2, 3..4), ChartMath.segments(at(0, 5, 21, 40, 45), ChartInterval.M5.millis))
        assertEquals(emptyList<IntRange>(), ChartMath.segments(emptyList(), ChartInterval.M5.millis))
    }

    @Test
    fun distanceBetweenCoinGeckoPointsIsReadFromThem() {
        assertEquals(ChartInterval.H1, ChartMath.stepOf(ChartMath.parseCoinGecko(text(ChartFixtures.COINGECKO_24H))))
        fun every(minutes: Int) = List(50) { PricePoint(it * minutes * 60_000L + it % 3 * 1_000L, 1.0, 1.0, 1.0, 0) }
        assertEquals(ChartInterval.M5, ChartMath.stepOf(every(5)))
        assertEquals(ChartInterval.H1, ChartMath.stepOf(every(60)))
        assertEquals(ChartInterval.D1, ChartMath.stepOf(every(1_440)))
        assertEquals(ChartInterval.M5, ChartMath.stepOf(emptyList()))
        // With any of them the line stays in one piece.
        for (minutes in listOf(5, 60, 1_440)) {
            assertEquals(listOf(0..49), ChartMath.segments(every(minutes), ChartMath.stepOf(every(minutes)).millis))
        }
    }

    @Test
    fun touchFindsTheNearestPoint() {
        assertEquals(0, ChartMath.nearest(year, year[0].time - day))
        assertEquals(0, ChartMath.nearest(year, year[0].time + day / 2 - 1))
        assertEquals(1, ChartMath.nearest(year, year[0].time + day / 2 + 1))
        assertEquals(200, ChartMath.nearest(year, year[200].time))
        assertEquals(364, ChartMath.nearest(year, NOW + day))
    }

    // --- Threshold labels where they hide the least ---

    // A plot 300 × 100 px, labels 60 × 10 px; "max" at y = 40, "min" at y = 70. Usually "max" above its line, "min" below.
    private val high = ThresholdLine(AlertSide.HIGH, 0.0, LinePlace.ON_CHART)
    private val low = ThresholdLine(AlertSide.LOW, 0.0, LinePlace.ON_CHART)
    private val nothing = ChartMath.drawn(300, emptyList(), FloatArray(0), 0f, emptyList(), 0f)
    private fun drawnLine(vararg xy: Float) = ChartMath.drawn(300, listOf(xy), FloatArray(0), 0f, emptyList(), 1f)
    private fun boxes(lines: List<ThresholdLine>, ys: List<Float>, drawn: Drawn = nothing, width: Float = 300f, height: Float = 100f) =
        ChartMath.labelBoxes(lines, ys, lines.map { 60f }, lines.map { 10f }, width, height, drawn, pad = 3f, gap = 6f, clear = 2f)

    @Test
    fun labelsStayWhereTheyWereWhenTheyHideNothing() {
        assertEquals(listOf(LabelBox(0f, 73f), LabelBox(0f, 27f)), boxes(listOf(low, high), listOf(70f, 40f)))
        // A line far from both changes nothing.
        assertEquals(listOf(LabelBox(0f, 73f), LabelBox(0f, 27f)), boxes(listOf(low, high), listOf(70f, 40f), drawnLine(0f, 5f, 300f, 5f)))
        // Right at the edges, as before.
        assertEquals(listOf(LabelBox(0f, 0f)), boxes(listOf(high), listOf(13f)))
        assertEquals(listOf(LabelBox(0f, 90f)), boxes(listOf(low), listOf(87f)))
    }

    @Test
    fun labelMovesAlongItsLineAwayFromThePrice() {
        // The price ran right where "max" stands, up to x = 100: the label goes just past it, 2 px clear of the line.
        assertEquals(listOf(LabelBox(0f, 73f), LabelBox(103f, 27f)), boxes(listOf(low, high), listOf(70f, 40f), drawnLine(0f, 32f, 100f, 32f)))
        // Of two free places the leftmost.
        val twice = ChartMath.drawn(300, listOf(floatArrayOf(0f, 32f, 50f, 32f), floatArrayOf(150f, 32f, 200f, 32f)), FloatArray(0), 0f, emptyList(), 1f)
        assertEquals(listOf(LabelBox(53f, 27f)), boxes(listOf(high), listOf(40f), twice))
        // 2 px clear of the line above and below the label too.
        assertEquals(listOf(LabelBox(103f, 27f)), boxes(listOf(high), listOf(40f), drawnLine(0f, 25f, 100f, 25f)))
        assertEquals(listOf(LabelBox(103f, 27f)), boxes(listOf(high), listOf(40f), drawnLine(0f, 39f, 100f, 39f)))
        // Up to the right edge when only there is room.
        assertEquals(listOf(LabelBox(240f, 27f)), boxes(listOf(high), listOf(40f), drawnLine(0f, 32f, 237f, 32f)))
        // A gap one pixel too narrow for the label with 2 px on both sides: where it hides the least.
        val narrowGap = ChartMath.drawn(300, listOf(floatArrayOf(0f, 32f, 10f, 32f), floatArrayOf(74f, 32f, 300f, 32f)), FloatArray(0), 0f, emptyList(), 1f)
        assertEquals(listOf(LabelBox(0f, 53f), LabelBox(12f, 27f)), boxes(listOf(low, high), listOf(50f, 40f), narrowGap))
    }

    @Test
    fun labelGoesToTheOtherSideOfItsLineOnlyWhenThatHidesLess() {
        // The price all along just above "max": below its line nothing is hidden.
        assertEquals(LabelBox(0f, 43f), boxes(listOf(low, high), listOf(70f, 40f), drawnLine(0f, 32f, 300f, 32f))[1])
        // The same with "min" close below: there the label would reach the other line, so it stays, at the left.
        assertEquals(listOf(LabelBox(0f, 53f), LabelBox(0f, 27f)), boxes(listOf(low, high), listOf(50f, 40f), drawnLine(0f, 32f, 300f, 32f)))
        // "min" the same way: above its own line.
        assertEquals(LabelBox(0f, 57f), boxes(listOf(low, high), listOf(70f, 40f), drawnLine(0f, 78f, 300f, 78f))[0])
        // At least 3 px from the other threshold's line: "max" below its own with "min" at 56, but not at 55…
        assertEquals(listOf(LabelBox(0f, 59f), LabelBox(0f, 43f)), boxes(listOf(low, high), listOf(56f, 40f), drawnLine(0f, 32f, 300f, 32f)))
        assertEquals(listOf(LabelBox(0f, 58f), LabelBox(0f, 27f)), boxes(listOf(low, high), listOf(55f, 40f), drawnLine(0f, 32f, 300f, 32f)))
        // … and "min" above its own with "max" at 54, but not at 55.
        assertEquals(LabelBox(0f, 57f), boxes(listOf(low, high), listOf(70f, 54f), drawnLine(0f, 78f, 300f, 78f))[0])
        assertEquals(LabelBox(0f, 73f), boxes(listOf(low, high), listOf(70f, 55f), drawnLine(0f, 78f, 300f, 78f))[0])
        // Never beyond the plot.
        assertEquals(listOf(LabelBox(0f, 79f)), boxes(listOf(high), listOf(92f), drawnLine(0f, 84f, 300f, 84f)))
        assertEquals(listOf(LabelBox(0f, 11f)), boxes(listOf(low), listOf(8f), drawnLine(0f, 16f, 300f, 16f)))
        // A threshold beyond the axis has no line on the chart, so it does not keep "max" above its own.
        val beyond = ThresholdLine(AlertSide.LOW, 0.0, LinePlace.BELOW)
        assertEquals(LabelBox(66f, 88f), boxes(listOf(beyond, high), listOf(100.5f, 85f), drawnLine(0f, 77f, 300f, 77f))[1])
    }

    @Test
    fun labelsDoNotMeet() {
        // No room under "min" at the bottom edge, so it is above its line, where "max" would be: "max" goes next to it, as before.
        assertEquals(listOf(LabelBox(0f, 82f), LabelBox(66f, 77f)), boxes(listOf(low, high), listOf(95f, 90f)))
    }

    @Test
    fun marksAndLonePointsAreNotHiddenEither() {
        val mark = ChartMath.drawn(300, emptyList(), FloatArray(0), 0f, listOf(floatArrayOf(10f, 20f, 14f, 45f)), 1f)
        assertEquals(listOf(LabelBox(16f, 27f)), boxes(listOf(high), listOf(40f), mark))
        val dot = ChartMath.drawn(300, emptyList(), floatArrayOf(30f, 32f), 2f, emptyList(), 1f)
        assertEquals(listOf(LabelBox(35f, 27f)), boxes(listOf(high), listOf(40f), dot))
    }

    @Test
    fun labelOfAThresholdBeyondTheAxisMovesAlongTheEdge() {
        val above = ThresholdLine(AlertSide.HIGH, 0.0, LinePlace.ABOVE)
        val below = ThresholdLine(AlertSide.LOW, 0.0, LinePlace.BELOW)
        assertEquals(listOf(LabelBox(0f, 90f), LabelBox(43f, 0f)), boxes(listOf(below, above), listOf(0f, 0f), drawnLine(0f, 5f, 40f, 5f)))
    }

    @Test
    fun withoutRoomLabelsStayAsBeforeAndNothingFails() {
        // A plot narrower than the label.
        val narrow = ChartMath.drawn(40, listOf(floatArrayOf(0f, 32f, 40f, 32f)), FloatArray(0), 0f, emptyList(), 1f)
        assertEquals(listOf(LabelBox(0f, 73f), LabelBox(0f, 27f)), boxes(listOf(low, high), listOf(70f, 40f), narrow, width = 40f))
        assertEquals(listOf(LabelBox(0f, 82f), LabelBox(66f, 77f)), boxes(listOf(low, high), listOf(95f, 90f), narrow, width = 40f))
        // A window so low that the plot has no height, or no width at all.
        boxes(listOf(low, high), listOf(-8f, -8f), drawnLine(0f, -8f, 300f, -8f), height = -8f)
        boxes(listOf(low, high), listOf(70f, 40f), ChartMath.drawn(-5, listOf(floatArrayOf(0f, 32f, 9f, 32f)), floatArrayOf(1f, 1f), 2f, listOf(floatArrayOf(0f, 0f, 3f, 9f)), 1f), width = -5f)
    }

    @Test
    fun drawnFollowsTheLineColumnByColumn() {
        val d = ChartMath.drawn(4, listOf(floatArrayOf(0.5f, 10f, 2.5f, 30f)), FloatArray(0), 0f, emptyList(), 1f)
        assertEquals(listOf(9f, 14f, 24f), d.top.take(3))
        assertEquals(listOf(16f, 26f, 31f), d.bottom.take(3))
        assertTrue(d.top[3] > d.bottom[3]) // nothing in the last column
        assertEquals(6f, d.inBand(1, 20f, 30f)) // column 1 holds y 14–26
        assertEquals(6f, d.inBand(1, 10f, 20f))
        assertEquals(0f, d.inBand(3, 0f, 100f))
        assertEquals(0f, d.inBand(-1, 0f, 100f))
        assertEquals(0f, d.inBand(4, 0f, 100f))
        // A vertical piece of the line: its column from end to end.
        val vertical = ChartMath.drawn(4, listOf(floatArrayOf(1.5f, 10f, 1.5f, 30f)), FloatArray(0), 0f, emptyList(), 1f)
        assertEquals(9f, vertical.top[1])
        assertEquals(31f, vertical.bottom[1])
    }
}
