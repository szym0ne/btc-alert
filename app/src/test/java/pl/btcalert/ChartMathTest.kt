package pl.btcalert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
